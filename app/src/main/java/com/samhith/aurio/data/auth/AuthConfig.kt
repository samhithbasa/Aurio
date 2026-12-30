package com.samhith.aurio.data.auth

import com.samhith.aurio.BuildConfig

object AuthConfig {
    /** Public by design: Google expects this id inside the app. */
    val googleWebClientId: String = BuildConfig.GOOGLE_WEB_CLIENT_ID
}
