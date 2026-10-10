package com.samhith.aurio.data.ai.os.controllers

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import com.samhith.aurio.data.ai.os.OsActionResult

/**
 * Discovers and opens any application installed on the Android device.
 * Gracefully handles system aliases (e.g. "camera", "gallery", "browser", "settings").
 */
class AppLauncherController(private val context: Context) {

    private val TAG = "AppLauncherController"
    private val packageManager: PackageManager = context.packageManager

    private val commonAliases = mapOf(
        "whatsapp" to "com.whatsapp",
        "youtube" to "com.google.android.youtube",
        "yt" to "com.google.android.youtube",
        "instagram" to "com.instagram.android",
        "insta" to "com.instagram.android",
        "chrome" to "com.android.chrome",
        "browser" to "com.android.chrome",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "gmail" to "com.google.android.gm",
        "email" to "com.google.android.gm",
        "spotify" to "com.spotify.music",
        "telegram" to "org.telegram.messenger",
        "twitter" to "com.twitter.android",
        "x" to "com.twitter.android",
        "snapchat" to "com.snapchat.android",
        "netflix" to "com.netflix.mediaclient",
        "settings" to "com.android.settings",
        "calculator" to "com.google.android.calculator",
        "camera" to "com.google.android.GoogleCamera",
        "photos" to "com.google.android.apps.photos",
        "gallery" to "com.google.android.apps.photos",
        "clock" to "com.google.android.deskclock",
        "play store" to "com.android.vending"
    )

    fun launchApp(rawQuery: String): OsActionResult {
        val cleanQuery = rawQuery.trim().lowercase()
        if (cleanQuery.isBlank()) {
            return OsActionResult(false, "Please specify an app to open.")
        }

        try {
            // 1. Direct alias check
            val directPackage = commonAliases[cleanQuery]
            if (directPackage != null) {
                val launchIntent = packageManager.getLaunchIntentForPackage(directPackage)
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launchIntent)
                    return OsActionResult(
                        success = true,
                        spokenFeedback = "Opening ${cleanQuery.replaceFirstChar { it.uppercase() }}...",
                        bannerFeedback = "📱 Opening ${cleanQuery.replaceFirstChar { it.uppercase() }}"
                    )
                }
            }

            // 2. Scan installed applications
            val installedApps = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
            var matchedPackage: String? = null
            var matchedLabel: String? = null

            for (app in installedApps) {
                if (packageManager.getLaunchIntentForPackage(app.packageName) == null) continue
                val label = packageManager.getApplicationLabel(app).toString().lowercase()

                if (label == cleanQuery || label.startsWith(cleanQuery) || cleanQuery.contains(label)) {
                    matchedPackage = app.packageName
                    matchedLabel = packageManager.getApplicationLabel(app).toString()
                    break
                }
            }

            if (matchedPackage != null) {
                val intent = packageManager.getLaunchIntentForPackage(matchedPackage)
                if (intent != null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    val label = matchedLabel ?: cleanQuery
                    return OsActionResult(
                        success = true,
                        spokenFeedback = "Opening $label...",
                        bannerFeedback = "📱 Opening $label"
                    )
                }
            }

            // 3. Fallback: Offer to open Google Play Store
            val playStoreIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=$cleanQuery")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (playStoreIntent.resolveActivity(packageManager) != null) {
                context.startActivity(playStoreIntent)
                return OsActionResult(
                    success = true,
                    spokenFeedback = "$cleanQuery is not installed. Searching the Play Store...",
                    bannerFeedback = "🛒 Play Store Search"
                )
            }

            return OsActionResult(
                success = false,
                spokenFeedback = "Couldn't find any app named $cleanQuery.",
                bannerFeedback = "App not found"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error launching app: ${e.message}", e)
            return OsActionResult(
                success = false,
                spokenFeedback = "Failed to open $cleanQuery: ${e.message}",
                bannerFeedback = "Launch error"
            )
        }
    }
}
