package com.example.telegrambackup

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

object IconToggleHelper {

    private const val ALIAS_CLASS = "com.example.telegrambackup.LauncherAlias"

    fun hideIcon(context: Context) {
        val componentName = ComponentName(context.packageName, ALIAS_CLASS)
        context.packageManager.setComponentEnabledSetting(
            componentName,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }

    fun showIcon(context: Context) {
        val componentName = ComponentName(context.packageName, ALIAS_CLASS)
        context.packageManager.setComponentEnabledSetting(
            componentName,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )
    }

    fun isIconVisible(context: Context): Boolean {
        val componentName = ComponentName(context.packageName, ALIAS_CLASS)
        val state = context.packageManager.getComponentEnabledSetting(componentName)
        return state != PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }
}
