package com.example.telegrambackup

import android.app.Application

class LauncherVisibilityApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        IconToggleHelper.showIcon(this)
    }
}
