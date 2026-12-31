# Stage 6 Privacy, Security & Data Protection Report

**App:** WhatsApp Contact Collector (`com.aistudio.wacontactassistant.kvrqzm`)  
**Date:** 2026-12-23  
**Room Schema:** v4 (encrypted on Android devices via SQLCipher AES-256 + Android Keystore)  
**SDK Targets:** `minSdk = 24`, `compileSdk = 37`, `targetSdk = 37`

---

## 1. Automated Security & Regression Test Results (Executed)

Command: `./gradlew :app:testDebugUnitTest --no-daemon`  
Outcome: **BUILD SUCCESSFUL — 68 passed, 0 failed, 0 skipped, 0 errors (14 test suites)**

| Test Suite | Passed | Failed | Notes |
|---|---:|---:|---|
| `Stage6SecurityTest` | 11 | 0 | Salted PBKDF2 PIN storage, escalating retry lockouts across restart, current-PIN gate on change/disable, AES-256-GCM key wrapping & tamper rejection, SQLite plaintext vs encrypted header detection, VCF path-traversal confinement & cleanup, complete data deletion, manifest `allowBackup=false` & forbidden permissions audit, App Lock / Privacy Center / Privacy Policy Compose UI tests |
| `VcfExportAndShareTest` | 7 | 0 | vCard 3.0 escaping, UTF-8 folding, FileProvider URI & temporary read-only share permission, interrupted export safety |
| `RecoveryAndSafetyTest` | 5 | 0 | `START_NOT_STICKY`, null-intent refusal, live overlay revocation stop, `onTrimMemory`/rotation, migration v3→v4, manifest safety |
| `Stage5UiScreensTest` | 6 | 0 | All major Stage 1–5 screens & pagination footer |
| `LargeDatasetBenchmarkTest` | 6 | 0 | 100 / 1,000 / 5,000 / 10,000 contacts, dedup, streaming CSV |
| `ContactPersistenceTest` | 5 | 0 | Room CRUD & migrations |
| `GroupPersistenceTest` | 4 | 0 | Group selection & processed records |
| `DeviceContactsSaverTest` | 4 | 0 | Contacts Provider duplicate protection & approval checks |
| `OverlayServiceAndBubbleTest` | 4 | 0 | Drag vs tap, Start/Pause/Resume/Stop |
| `ForegroundDetectionTest` | 8 | 0 | WhatsApp & WhatsApp Business detection rules |
| `CsvAndDuplicateMergeTest` | 3 | 0 | CSV parsing & duplicate merge |
| `KenyanPhoneNormalizerTest` | 3 | 0 | `+254` / `07` / `01` normalization & invalid detection |
| `ExampleRobolectricTest` | 1 | 0 | Robolectric sanity check |
| `ExampleUnitTest` | 1 | 0 | JUnit sanity check |
| **Total** | **68** | **0** | **All executed tests green** |

---

## 2. Security Safeguards Implemented

- **Zero Network & Backup Exclusion:**
  - Confirmed zero `INTERNET` permission in the merged manifest and zero HTTP/analytics/ad SDKs in `releaseRuntimeClasspath` (`ZERO_NETWORK_OR_AD_DEPS`).
  - Set `android:allowBackup="false"`, added explicit `<exclude>` rules in `backup_rules.xml` and `data_extraction_rules.xml` (covering databases, shared preferences, files, and root), and added `network_security_config.xml` forbidding cleartext traffic.
- **Database Encryption & Safe Migration (`DatabaseKeyManager`, `DatabaseEncryptionMigrator`, `AppDatabase`):**
  - Integrated `net.zetetic:sqlcipher-android:4.6.1` + `androidx.sqlite:sqlite-ktx:2.5.0` (both verified `allowed: true`).
  - Generates a random 256-bit passphrase via `SecureRandom` wrapped with an **Android Keystore AES-256-GCM** master key (zero hardcoded keys).
  - Detects legacy unencrypted Stage 1–5 SQLite files via the 16-byte `"SQLite format 3\u0000"` header, migrates atomically using `sqlcipher_export`, verifies readability & schema version before swapping, and removes unencrypted backup/WAL/SHM/journal sidecar files only after verification succeeds.
  - Fails closed if an existing encrypted database cannot open (never silently wipes or downgrades user records).
- **Optional App Lock (`PinSecurityManager`, `BiometricHelper`, `AppLockScreen`):**
  - Optional 4–8 digit PIN hashed with unique 16-byte random salt + PBKDF2 (`120,000` iterations; `PBKDF2WithHmacSHA256` on API 26+, `PBKDF2WithHmacSHA1` on API 24–25) and constant-time verification (`MessageDigest.isEqual`).
  - Escalating retry timeouts persisted across restarts: 5–7 failures → `30s`, 8–9 failures → `120s`, 10+ failures → `300s`.
  - Optional `androidx.biometric:biometric:1.1.0` (`BiometricPrompt`) unlock where available, with PIN fallback.
  - Enabling/changing/disabling lock verifies the current PIN; `FLAG_SECURE` hides app contents from screenshots and Recents thumbnails while app lock is enabled.
- **Export Security (`ContactReviewScreen`, `VcfShareHelper`):**
  - Explicit confirmation dialogs required before **Export VCF** (SAF) and **Share VCF** (temporary `FileProvider` URI, never auto-shared).
  - `FileProvider` restricted to private `cache/exports/`; raw filesystem paths are never exposed in UI or share intents.
  - Added listing and deletion of individual or all generated temporary VCF files with strict canonical path boundary checks rejecting path traversal.
- **Privacy & Data Management Center + In-App Privacy Policy:**
  - New `PrivacyManagementScreen` (accessible from Home Privacy card and Settings) offering encryption status, App Lock controls, View Stored Contacts, Delete Selected Contacts, Delete All Contacts, Clear Import History, Clear Export History, Delete Saved Groups, Delete Temporary VCF Files, Permission Review, and Privacy Policy access.
  - New `PrivacyPolicyScreen` documenting stored data, storage locations, encryption, permissions (used and unused), export mechanics, deletion controls, and zero-server guarantees.
- **Background Privacy:**
  - `autoStartOnOpen` defaults to `false`; assistant starts only when activated, displays a visible foreground notification indicator, stops cleanly on **STOP**, and never accesses WhatsApp private databases or files.

---

## 3. Dependency & Merged Manifest Audit (Executed)

New dependencies validated with `restricted_check`:
- `net.zetetic:sqlcipher-android:4.6.1` → `allowed: true`
- `androidx.sqlite:sqlite-ktx:2.5.0` → `allowed: true`
- `androidx.biometric:biometric:1.1.0` → `allowed: true`
- `androidx.fragment:fragment-ktx:1.8.6` → `allowed: true`

Merged debug manifest permissions (`processDebugManifest`):
- `SYSTEM_ALERT_WINDOW`
- `FOREGROUND_SERVICE`
- `FOREGROUND_SERVICE_SPECIAL_USE`
- `POST_NOTIFICATIONS`
- `PACKAGE_USAGE_STATS`
- `READ_CONTACTS` & `WRITE_CONTACTS` (requested only at runtime when saving to Android Contacts)
- `USE_BIOMETRIC` & `USE_FINGERPRINT` (merged by `androidx.biometric`)
- `com.aistudio.wacontactassistant.kvrqzm.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`

**Confirmed absent:** `INTERNET`, `BIND_ACCESSIBILITY_SERVICE`, `READ_SMS`, `SEND_SMS`, `READ_CALL_LOG`, `WRITE_CALL_LOG`, `RECORD_AUDIO`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `QUERY_ALL_PACKAGES`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`.

---

## 4. Build Status

- `compile_applet`: **Succeeded**
- `./gradlew :app:assembleDebug --no-daemon`: **Succeeded** (`app/build/outputs/apk/debug/app-debug.apk`, **43 MB**)
  - *Size note:* APK increased from 21 MB to 43 MB because `sqlcipher-android` bundles native `.so` libraries for multiple CPU ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`). Use Android App Bundle (`.aab`) or ABI splits when distributing to keep user download size small.
- Signed release APK (`:app:packageRelease`): Not runnable in this environment because `/app/applet/my-upload-key.jks` and signing env vars are not present (carried over from Stage 5; `signingConfigs` intentionally unchanged).

---

## 5. Checks NOT Executed in This Environment (Physical Device Verification Required)

Because no Android emulator or ADB is available here, the following **were not executed** and must be tested on a real Android smartphone before shipping:
1. Live native `libsqlcipher.so` database opening, file-content ciphertext inspection, and in-place Stage 5 → Stage 6 upgrade migration preserving existing device records.
2. Hardware-backed `AndroidKeyStore` TEE/StrongBox AES-256-GCM key generation and unwrap across device lock/reboot.
3. Interactive `BiometricPrompt` fingerprint/face prompt and cancellation/fallback flows on a real sensor.
4. `FLAG_SECURE` screenshot blocking and Recents thumbnail masking.
5. Runtime permission revocation from Android Settings while the overlay or Contacts save flow is active.
6. Live Android share sheet delivery of a temporary `FileProvider` VCF URI to another app (e.g., Files / Contacts / Email).
