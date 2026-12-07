package com.example.telegrambackup

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.telegrambackup.databinding.ActivityPermissionsBinding

/**
 * অ্যাপ প্রথমবার ওপেন হওয়ার সময় (PIN সেট/আনলকের পরপরই) একবার দেখানো হয় —
 * যাতে ব্যাকআপ শুরু করার আগেই দরকারি পারমিশনগুলো চাওয়া হয়ে যায়।
 * "Continue" চাপলে prefs.permissionsIntroShown = true হয়ে যায়, তাই এই স্ক্রিন
 * আর কখনো অটোমেটিক দেখানো হয় না — পরে প্রয়োজন হলে Settings থেকেই একই
 * পারমিশনগুলো আবার ম্যানেজ করা যায়।
 */
class PermissionsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPermissionsBinding
    private lateinit var prefs: PrefsManager

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshStatuses() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPermissionsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)

        binding.btnGrantPermissions.setOnClickListener { requestNeededPermissions() }
        binding.btnContinue.setOnClickListener { finishIntro() }

        refreshStatuses()
    }

    override fun onResume() {
        super.onResume()
        refreshStatuses() // "All files access" সিস্টেম সেটিংস থেকে ফিরে এলে স্ট্যাটাস আপডেট করতে
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun statusText(label: String, enabled: Boolean): String =
        if (enabled) "$label: ON  ✓" else "$label: OFF  ✕"

    private fun refreshStatuses() {
        val mediaGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(Manifest.permission.READ_MEDIA_IMAGES) &&
                hasPermission(Manifest.permission.READ_MEDIA_VIDEO) &&
                hasPermission(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            hasPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        binding.txtPermStorage.text = statusText("Storage / media", mediaGranted)

        val postNotificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        binding.txtPermNotifications.text = statusText("App notifications", postNotificationsGranted)

        val allFilesGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
            android.os.Environment.isExternalStorageManager()
        binding.txtPermAllFiles.text = statusText("All files access", allFilesGranted)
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
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
            } catch (_: Exception) {
                // কিছু ডিভাইসে এই স্ক্রিনটা নেই — পরে Settings থেকে আবার চেষ্টা করা যাবে
            }
        }
    }

    /** স্কিপ করলেও বা সব পারমিশন না দিলেও অ্যাপে ঢুকতে দেওয়া হয় —
     * দরকার হলে Settings থেকে পরে যেকোনো সময় এই পারমিশনগুলো দেওয়া যাবে। */
    private fun finishIntro() {
        prefs.permissionsIntroShown = true
        setResult(RESULT_OK)
        finish()
    }

    override fun onBackPressed() {
        finishIntro()
    }
}
