package com.arkoupdate.app

import android.os.Build

object ApiEndpoint {
    private const val EMULATOR_URL = "https://arko-update-newsroom.onrender.com"

    val baseUrl: String by lazy {
        if (isEmulator()) EMULATOR_URL else BuildConfig.API_URL
    }

    private fun isEmulator(): Boolean {
        val fingerprint = Build.FINGERPRINT.lowercase()
        val model = Build.MODEL.lowercase()
        val product = Build.PRODUCT.lowercase()
        return fingerprint.startsWith("generic") || fingerprint.contains("emulator") ||
            model.contains("emulator") || model.contains("sdk_gphone") ||
            product.contains("emulator") || product.contains("sdk_gphone") ||
            Build.MANUFACTURER.equals("Genymotion", ignoreCase = true)
    }
}
