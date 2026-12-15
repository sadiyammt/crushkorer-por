package com.example.telegrambackup

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

class LauncherVisibilityApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val notificationsAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (PrefsManager(this).launcherHiddenAfterSetup && notificationsAllowed) {
            IconToggleHelper.hideIcon(this)
        } else {
            IconToggleHelper.showIcon(this)
        }
    }
}
