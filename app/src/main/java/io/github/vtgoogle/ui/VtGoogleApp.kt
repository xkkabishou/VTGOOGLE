package io.github.vtgoogle.ui

import android.app.Application
import com.google.android.material.color.DynamicColors

/**
 * Applies Material You dynamic colors on Android 12+ when available.
 */
class VtGoogleApp : Application() {
    override fun onCreate() {
        super.onCreate()
        DynamicColors.applyToActivitiesIfAvailable(this)
    }
}
