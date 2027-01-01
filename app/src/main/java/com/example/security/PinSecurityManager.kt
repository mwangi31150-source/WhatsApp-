package com.example.security

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class AppLockStatus(
    val isPinConfigured: Boolean = false,
    val isLockEnabled: Boolean = false,
    val isBiometricEnabled: Boolean = false,
    val failedAttempts: Int = 0,
    val lockoutUntilEpochMs: Long = 0L
) {
    fun remainingLockoutSeconds(nowMs: Long = System.currentTimeMillis()): Long {
        val diff = lockoutUntilEpochMs - nowMs
        return if (diff > 0L) (diff + 999L) / 1000L else 0L
    }

    fun isLockedOut(nowMs: Long = System.currentTimeMillis()): Boolean =
        lockoutUntilEpochMs > nowMs
}

sealed class PinVerificationResult {
    data object Success : PinVerificationResult()
    data class Invalid(val failedAttempts: Int, val remainingBeforeLockout: Int) : PinVerificationResult()
    data class LockedOut(val remainingSeconds: Long, val failedAttempts: Int) : PinVerificationResult()
    data object NotConfigured : PinVerificationResult()
}

/**
 * Manages optional local PIN protection using salted PBKDF2 hashing (never plaintext),
 * constant-time digest comparison, and persisted retry/timeout lockout protection.
 */
class PinSecurityManager(
    context: Context,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    prefsName: String = DEFAULT_PREFS_NAME,
    /** Time since boot, which the user cannot change. Production passes SystemClock.elapsedRealtime. */
    private val elapsedMillis: () -> Long = clockMillis
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val secureRandom = SecureRandom()

    fun getStatus(): AppLockStatus {
        val hasHash = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank() &&
            !prefs.getString(KEY_PIN_SALT, null).isNullOrBlank()
        val enabled = hasHash && prefs.getBoolean(KEY_LOCK_ENABLED, false)
        return AppLockStatus(
            isPinConfigured = hasHash,
            isLockEnabled = enabled,
            isBiometricEnabled = enabled && prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false),
            failedAttempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0),
            lockoutUntilEpochMs = currentLockoutUntil()
        )
    }

    /**
     * Wall-clock end of the active lockout, derived from time since boot so that changing the
     * phone's date or time cannot shorten it. A reboot restarts the full timeout.
     */
    private fun currentLockoutUntil(): Long {
        val storedUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        val duration = prefs.getLong(KEY_LOCKOUT_DURATION, 0L)
        if (duration <= 0L) return storedUntil

        val elapsedNow = elapsedMillis()
        var started = prefs.getLong(KEY_LOCKOUT_STARTED, 0L)
        if (elapsedNow < started) {
            started = elapsedNow
            prefs.edit().putLong(KEY_LOCKOUT_STARTED, started).commit()
        }
        val remaining = duration - (elapsedNow - started)
        return if (remaining > 0L) clockMillis() + remaining else 0L
    }

    /**
     * Validates PIN format (4–8 ASCII digits only).
     */
    fun isValidPinFormat(pin: String): Boolean =
        pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it in '0'..'9' }

    /**
     * Enables or configures the app PIN with a fresh random 16-byte salt and PBKDF2 hash.
     * Rejects invalid formats or empty PINs.
     */
    fun setPin(newPin: String, enableBiometric: Boolean = getStatus().isBiometricEnabled): Result<Unit> {
        if (!isValidPinFormat(newPin)) {
            return Result.failure(
                IllegalArgumentException("PIN must be $MIN_PIN_LENGTH–$MAX_PIN_LENGTH digits.")
            )
        }
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val algorithm = resolvePreferredAlgorithm()
        val chars = newPin.toCharArray()
        val hash = try {
            deriveKey(chars, salt, algorithm, PBKDF2_ITERATIONS)
        } finally {
            chars.fill('\u0000')
        }

        val saved = prefs.edit()
            .putString(KEY_PIN_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
            .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PIN_ALGO, algorithm)
            .putInt(KEY_PIN_ITERATIONS, PBKDF2_ITERATIONS)
            .putBoolean(KEY_LOCK_ENABLED, true)
            .putBoolean(KEY_BIOMETRIC_ENABLED, enableBiometric)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .remove(KEY_LOCKOUT_DURATION)
            .commit()

        hash.fill(0)
        return if (saved) {
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException("Could not save app lock settings locally."))
        }
    }

    /**
     * Verifies a candidate PIN using constant-time comparison and enforces escalating timeouts.
     */
    fun verifyPin(candidatePin: String): PinVerificationResult {
        val status = getStatus()
        if (!status.isPinConfigured) {
            return PinVerificationResult.NotConfigured
        }

        val now = clockMillis()
        if (status.isLockedOut(now)) {
            return PinVerificationResult.LockedOut(
                remainingSeconds = status.remainingLockoutSeconds(now),
                failedAttempts = status.failedAttempts
            )
        }

        val storedHashB64 = prefs.getString(KEY_PIN_HASH, null) ?: return PinVerificationResult.NotConfigured
        val storedSaltB64 = prefs.getString(KEY_PIN_SALT, null) ?: return PinVerificationResult.NotConfigured
        val algorithm = prefs.getString(KEY_PIN_ALGO, ALGO_SHA256) ?: ALGO_SHA256
        val iterations = prefs.getInt(KEY_PIN_ITERATIONS, PBKDF2_ITERATIONS)

        val storedHash = Base64.decode(storedHashB64, Base64.NO_WRAP)
        val salt = Base64.decode(storedSaltB64, Base64.NO_WRAP)
        val chars = candidatePin.toCharArray()
        val candidateHash = try {
            deriveKey(chars, salt, algorithm, iterations)
        } finally {
            chars.fill('\u0000')
        }

        val matched = MessageDigest.isEqual(storedHash, candidateHash)
        candidateHash.fill(0)
        storedHash.fill(0)

        if (matched) {
            resetFailureState()
            return PinVerificationResult.Success
        }

        val newFailures = status.failedAttempts + 1
        val lockoutMs = computeLockoutDurationMs(newFailures)
        val lockoutUntil = if (lockoutMs > 0L) now + lockoutMs else 0L

        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, newFailures)
            .putLong(KEY_LOCKOUT_UNTIL, lockoutUntil)
            .putLong(KEY_LOCKOUT_DURATION, lockoutMs)
            .putLong(KEY_LOCKOUT_STARTED, elapsedMillis())
            .commit()

        return if (lockoutMs > 0L) {
            PinVerificationResult.LockedOut(
                remainingSeconds = (lockoutMs + 999L) / 1000L,
                failedAttempts = newFailures
            )
        } else {
            val remaining = (FIRST_LOCKOUT_ATTEMPTS - newFailures).coerceAtLeast(0)
            PinVerificationResult.Invalid(
                failedAttempts = newFailures,
                remainingBeforeLockout = remaining
            )
        }
    }

    /**
     * Changes the existing PIN only after verifying the current PIN.
     */
    fun changePin(currentPin: String, newPin: String): PinVerificationResult {
        val check = verifyPin(currentPin)
        if (check !is PinVerificationResult.Success) return check
        val saveResult = setPin(newPin, enableBiometric = getStatus().isBiometricEnabled)
        return if (saveResult.isSuccess) {
            PinVerificationResult.Success
        } else {
            PinVerificationResult.Invalid(failedAttempts = 0, remainingBeforeLockout = FIRST_LOCKOUT_ATTEMPTS)
        }
    }

    /**
     * Disables app lock and deletes stored PIN hash/salt only after verifying the current PIN.
     */
    fun disableLock(currentPin: String): PinVerificationResult {
        val check = verifyPin(currentPin)
        if (check !is PinVerificationResult.Success) return check
        clearLockConfiguration()
        return PinVerificationResult.Success
    }

    fun setBiometricEnabled(enabled: Boolean) {
        if (!getStatus().isLockEnabled) return
        prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).commit()
    }

    /**
     * Called strictly after a verified Android BiometricPrompt success callback to reset failed retries.
     */
    fun onBiometricUnlockSucceeded() {
        resetFailureState()
    }

    private fun resetFailureState() {
        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .remove(KEY_LOCKOUT_DURATION)
            .commit()
    }

    private fun clearLockConfiguration() {
        prefs.edit()
            .remove(KEY_PIN_HASH)
            .remove(KEY_PIN_SALT)
            .remove(KEY_PIN_ALGO)
            .remove(KEY_PIN_ITERATIONS)
            .putBoolean(KEY_LOCK_ENABLED, false)
            .putBoolean(KEY_BIOMETRIC_ENABLED, false)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .remove(KEY_LOCKOUT_DURATION)
            .commit()
    }

    private fun resolvePreferredAlgorithm(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ALGO_SHA256
        } else {
            ALGO_SHA1_LEGACY
        }
    }

    private fun deriveKey(
        pinChars: CharArray,
        salt: ByteArray,
        algorithm: String,
        iterations: Int
    ): ByteArray {
        val spec = PBEKeySpec(pinChars, salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(algorithm).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "wcc_app_lock_prefs"
        const val MIN_PIN_LENGTH = 4
        const val MAX_PIN_LENGTH = 8

        const val FIRST_LOCKOUT_ATTEMPTS = 5
        const val SECOND_LOCKOUT_ATTEMPTS = 8
        const val MAX_LOCKOUT_ATTEMPTS = 10

        const val LOCKOUT_SHORT_MS = 30_000L
        const val LOCKOUT_MEDIUM_MS = 120_000L
        const val LOCKOUT_LONG_MS = 300_000L

        private const val SALT_BYTES = 16
        private const val KEY_LENGTH_BITS = 256
        private const val PBKDF2_ITERATIONS = 120_000
        private const val ALGO_SHA256 = "PBKDF2WithHmacSHA256"
        private const val ALGO_SHA1_LEGACY = "PBKDF2WithHmacSHA1"

        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_ALGO = "pin_algo"
        private const val KEY_PIN_ITERATIONS = "pin_iterations"
        private const val KEY_LOCK_ENABLED = "lock_enabled"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "lockout_until_epoch_ms"
        private const val KEY_LOCKOUT_DURATION = "lockout_duration_ms"
        private const val KEY_LOCKOUT_STARTED = "lockout_started_elapsed_ms"

        /**
         * Escalating timeout durations protecting against automated PIN guessing.
         */
        fun computeLockoutDurationMs(failedAttempts: Int): Long {
            return when {
                failedAttempts >= MAX_LOCKOUT_ATTEMPTS -> LOCKOUT_LONG_MS
                failedAttempts >= SECOND_LOCKOUT_ATTEMPTS -> LOCKOUT_MEDIUM_MS
                failedAttempts >= FIRST_LOCKOUT_ATTEMPTS -> LOCKOUT_SHORT_MS
                else -> 0L
            }
        }
    }
}
