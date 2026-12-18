package com.example.simulation

import com.example.BuildConfig

object AppReleaseInfo {
    /**
     * Current version's release title — authored directly in app code (NOT from BuildConfig).
     */
    const val CURRENT_RELEASE_TITLE: String = "Electricity & Highperform"

    /**
     * App version string populated from BuildConfig at APK compile time.
     */
    val appVersionName: String
        get() = BuildConfig.VERSION_NAME
}
