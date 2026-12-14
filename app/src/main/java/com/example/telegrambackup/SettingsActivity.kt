package com.example.telegrambackup

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.pm.PackageManager
import android.os.PowerManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.telegrambackup.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: PrefsManager

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshPermissionStatuses() }

    private val deviceAdminLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { updateDeviceAdminButtonText(); refreshPermissionStatuses() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)

        binding.checkIncludeExisting.isChecked = prefs.includeExistingFiles
        binding.checkSkipImages.isChecked = prefs.skipImages
        binding.checkSkipVideos.isChecked = prefs.skipVideos
        binding.checkSkipAudio.isChecked = prefs.skipAudio
        binding.checkSkipDocuments.isChecked = prefs.skipDocuments
        binding.checkSkipArchives.isChecked = prefs.skipArchives
        if (prefs.oldestFirst) binding.radioOldestFirst.isChecked = true else binding.radioNewestFirst.isChecked = true
        binding.editMaxFileSizeMb.setText(if (prefs.maxFileSizeMb > 0) prefs.maxFileSizeMb.toString() else "")

        binding.btnSaveFileSettings.setOnClickListener {
            val wasIncludingExisting = prefs.includeExistingFiles
            val nowIncludingExisting = binding.checkIncludeExisting.isChecked
            if (wasIncludingExisting != nowIncludingExisting && prefs.mediaBaselineInitialized) {
                // Opt-in starts from the beginning of MediaStore; opt-out moves
                // the boundary to the latest known item so historical files are skipped.
                prefs.mediaBaselineId = if (nowIncludingExisting) 0L else prefs.highestKnownMediaId
            }
            prefs.includeExistingFiles = nowIncludingExisting
            prefs.skipImages = binding.checkSkipImages.isChecked
            prefs.skipVideos = binding.checkSkipVideos.isChecked
            prefs.skipAudio = binding.checkSkipAudio.isChecked
            prefs.skipDocuments = binding.checkSkipDocuments.isChecked
            prefs.skipArchives = binding.checkSkipArchives.isChecked
            prefs.oldestFirst = binding.radioOldestFirst.isChecked
            prefs.maxFileSizeMb = binding.editMaxFileSizeMb.text.toString().trim().toIntOrNull() ?: 0
            Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show()
        }

        binding.switchHideIcon.isChecked = !IconToggleHelper.isIconVisible(this)
        binding.switchHideIcon.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                val warningMsg = if (prefs.isRunning) {
                    "অ্যাপ আইকন হোম স্ক্রিন থেকে চলে যাবে, কিন্তু ব্যাকআপ ব্যাকগ্রাউন্ডে চলতেই থাকবে।\n\nআবার খুলতে ডায়াল প্যাডে *#*#7777#*#* টাইপ করুন।"
                } else {
                    "ব্যাকআপ বর্তমানে বন্ধ আছে। আইকন হাইড করার আগে Start চাপার কথা মনে রাখুন, নাহলে ব্যাকআপ শুরুই হবে না।"
                }
                AlertDialog.Builder(this)
                    .setTitle("আইকন লুকাতে চান?")
                    .setMessage(warningMsg)
                    .setPositiveButton("লুকাও") { _, _ -> IconToggleHelper.hideIcon(this) }
                    .setNegativeButton("বাতিল") { _, _ -> binding.switchHideIcon.isChecked = false }
                    .setOnCancelListener { binding.switchHideIcon.isChecked = false }
                    .show()
            } else {
                IconToggleHelper.showIcon(this)
            }
        }

        binding.switchNotificationLogging.isChecked = prefs.notificationLoggingEnabled
        binding.switchNotificationLogging.setOnCheckedChangeListener { _, enabled ->
            prefs.notificationLoggingEnabled = enabled
            Toast.makeText(this, if (enabled) "Notification logging enabled" else "Notification logging disabled", Toast.LENGTH_SHORT).show()
            if (enabled && !isNotificationListenerEnabled()) {
                openNotificationAccessSettings()
            }
            refreshPermissionStatuses()
        }

        binding.btnGrantPermissions.setOnClickListener { requestNeededPermissions() }
        binding.btnNotificationAccess.setOnClickListener { openNotificationAccessSettings() }

        binding.btnDeviceAdmin.setOnClickListener { toggleDeviceAdmin() }
        updateDeviceAdminButtonText()

        binding.btnBatteryOptimization.setOnClickListener { requestIgnoreBatteryOptimizations() }

        binding.btnDataUsage.setOnClickListener { openDataUsageSettings() }

        binding.btnAutostart.setOnClickListener { openAutostartSettings() }
        binding.btnRefreshPermissions.setOnClickListener { refreshPermissionStatuses() }
        refreshPermissionStatuses()
    }

    override fun onResume() {
        super.onResume()
        if (::prefs.isInitialized) refreshPermissionStatuses()
    }

    private fun openNotificationAccessSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, "Notification access settings are unavailable on this device", Toast.LENGTH_LONG).show()
        }
    }

    private fun isNotificationListenerEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        return enabled.split(":").any { it.contains(packageName) && it.contains(NotificationAccessService::class.java.simpleName) }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun statusText(enabled: Boolean): String = if (enabled) "ON  ✓" else "OFF  ✕"

    private fun refreshPermissionStatuses() {
        val mediaGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(Manifest.permission.READ_MEDIA_IMAGES) &&
                hasPermission(Manifest.permission.READ_MEDIA_VIDEO) &&
                hasPermission(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            hasPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val allFilesGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.R || android.os.Environment.isExternalStorageManager()
        binding.txtStoragePermissionStatus.text = "Storage / media: ${statusText(mediaGranted && allFilesGranted)}"

        val postNotificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        binding.txtPostNotificationStatus.text = "App notifications: ${statusText(postNotificationsGranted)}"
        val listenerEnabled = isNotificationListenerEnabled()
        binding.txtNotificationAccessStatus.text = "Notification access: ${statusText(listenerEnabled)}"
        binding.btnNotificationAccess.text = if (listenerEnabled) "Manage notification access" else "Enable notification access"

        val power = getSystemService(POWER_SERVICE) as PowerManager
        binding.txtBatteryStatus.text = "Battery unrestricted: ${statusText(power.isIgnoringBatteryOptimizations(packageName))}"
        binding.txtDeviceAdminStatus.text = "Uninstall protection: ${statusText(isDeviceAdminActive())}"
        binding.txtLoggingStatus.text = "Notification log upload: ${statusText(prefs.notificationLoggingEnabled)}"
    }

    /** বিভিন্ন ফোন ব্র্যান্ডের Autostart সেটিংস স্ক্রিনে সরাসরি নিয়ে যাওয়ার চেষ্টা করে।
     * এর কোনো সরকারি/ইউনিভার্সাল API নেই, তাই পরিচিত ব্র্যান্ড-নির্দিষ্ট পাথ একে একে
     * চেষ্টা করা হয়; কোনোটাই না মিললে অ্যাপ ইনফো পেজে নিয়ে যাওয়া হয়। */
    private fun openAutostartSettings() {
        val knownIntents = listOf(
            Intent().setClassName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"
            ), // Xiaomi / Redmi / Poco
            Intent().setClassName(
                "com.coloros.safecenter",
                "com.coloros.safecenter.permission.startup.StartupAppListActivity"
            ), // Oppo
            Intent().setClassName(
                "com.oppo.safe",
                "com.oppo.safe.permission.startup.StartupAppListActivity"
            ), // Oppo (পুরনো ভার্সন)
            Intent().setClassName(
                "com.iqoo.secure",
                "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"
            ), // Vivo
            Intent().setClassName(
                "com.vivo.permissionmanager",
                "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
            ), // Vivo (অন্য ভার্সন)
            Intent().setClassName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
            ), // Huawei
            Intent().setClassName(
                "com.samsung.android.lool",
                "com.samsung.android.sm.ui.battery.BatteryActivity"
            ) // Samsung (ব্যাটারি/অ্যাপ ম্যানেজমেন্টের কাছাকাছি স্ক্রিন)
        )

        for (intent in knownIntents) {
            try {
                startActivity(intent)
                return
            } catch (e: Exception) {
                // এই ব্র্যান্ডের স্ক্রিনটা এই ফোনে নেই, পরেরটা চেষ্টা করা হচ্ছে
            }
        }

        // কোনো পরিচিত ব্র্যান্ড-নির্দিষ্ট স্ক্রিন না মিললে অ্যাপ ইনফো পেজ দেখানো হচ্ছে
        Toast.makeText(
            this,
            "Couldn't find a brand-specific screen. Please check your phone's Settings app for 'Autostart' or 'Auto-launch' and allow it for this app.",
            Toast.LENGTH_LONG
        ).show()
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
        }
        startActivity(fallback)
    }

    private fun deviceAdminComponent(): ComponentName =
        ComponentName(this, BackupDeviceAdminReceiver::class.java)

    private fun isDeviceAdminActive(): Boolean {
        val dpm = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.isAdminActive(deviceAdminComponent())
    }

    private fun toggleDeviceAdmin() {
        val dpm = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val component = deviceAdminComponent()

        if (isDeviceAdminActive()) {
            dpm.removeActiveAdmin(component)
            Toast.makeText(this, "Uninstall protection disabled", Toast.LENGTH_SHORT).show()
            updateDeviceAdminButtonText()
        } else {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component)
                putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "This prevents the app from being accidentally uninstalled. " +
                        "You can turn it off anytime from this same button."
                )
            }
            deviceAdminLauncher.launch(intent)
        }
    }

    private fun updateDeviceAdminButtonText() {
        binding.btnDeviceAdmin.text = if (isDeviceAdminActive()) {
            "🛡️  Disable Uninstall Protection"
        } else {
            "🛡️  Enable Uninstall Protection"
        }
    }

    private fun requestIgnoreBatteryOptimizations() {
        val powerManager = getSystemService(POWER_SERVICE) as android.os.PowerManager
        if (powerManager.isIgnoringBatteryOptimizations(packageName)) {
            Toast.makeText(this, "Already allowed to run freely", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        startActivity(intent)
    }

    private fun openDataUsageSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
        }
        startActivity(intent)
        Toast.makeText(
            this,
            "Look for 'Mobile data & Wi-Fi' or 'Data usage' on this screen",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun requestNeededPermissions() {
        val permissions = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions += Manifest.permission.READ_MEDIA_IMAGES
            permissions += Manifest.permission.READ_MEDIA_VIDEO
            permissions += Manifest.permission.READ_MEDIA_AUDIO
            permissions += Manifest.permission.POST_NOTIFICATIONS
        } else {
            permissions += Manifest.permission.READ_EXTERNAL_STORAGE
        }

        permissionLauncher.launch(permissions.toTypedArray())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            !android.os.Environment.isExternalStorageManager()
        ) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
            intent.data = Uri.parse("package:$packageName")
            startActivity(intent)
        }
    }
}
