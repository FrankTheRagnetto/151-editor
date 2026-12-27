package com.the151universe.art

import android.app.Activity
import android.app.Application
import android.content.pm.ActivityInfo
import android.os.Bundle

/** L'app intera: su uno schermo grande segue l'apparecchio (#5ym5). */
class ArtApp : Application() {
    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            // Schermo grande (tablet): niente verticale forzato, segue l'apparecchio come le altre app (#5ym5)
            override fun onActivityCreated(a: Activity, b: Bundle?) {
                if (a.resources.configuration.smallestScreenWidthDp >= 600 &&
                    a.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                ) a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER
            }
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }
}
