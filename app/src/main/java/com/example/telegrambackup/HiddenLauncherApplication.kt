package com.example.telegrambackup

import android.app.Application

class HiddenLauncherApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        IconToggleHelper.hideIcon(this)
    }
}
