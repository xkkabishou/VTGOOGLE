package io.github.xkkabishou.vtgoogle.ui

import android.app.Application
import com.google.android.material.color.DynamicColors

/** 在支持动态配色的 Android 12 及以上系统应用 Material You 颜色。 */
class VtGoogleApp : Application() {
    override fun onCreate() {
        super.onCreate()
        DynamicColors.applyToActivitiesIfAvailable(this)
    }
}
