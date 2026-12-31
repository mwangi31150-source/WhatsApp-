package com.example.data

/**
 * Official WhatsApp package targets supported as separate configurable options.
 */
enum class WhatsAppTarget(
    val packageName: String,
    val displayName: String
) {
    WHATSAPP(
        packageName = "com.whatsapp",
        displayName = "WhatsApp"
    ),
    WHATSAPP_BUSINESS(
        packageName = "com.whatsapp.w4b",
        displayName = "WhatsApp Business"
    );

    companion object {
        const val PACKAGE_WHATSAPP = "com.whatsapp"
        const val PACKAGE_WHATSAPP_BUSINESS = "com.whatsapp.w4b"

        fun fromPackageName(pkg: String?): WhatsAppTarget? =
            entries.firstOrNull { it.packageName == pkg }

        fun displayNameForPackage(pkg: String?): String =
            fromPackageName(pkg)?.displayName ?: "WhatsApp"
    }
}
