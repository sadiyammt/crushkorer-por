package com.example.telegrambackup

import android.content.Intent
import android.provider.Settings
import android.os.Bundle
import android.widget.Toast
import java.util.concurrent.Executors
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.telegrambackup.databinding.ActivityLockBinding

/**
 * অ্যাপ ওপেন করার সময় এই স্ক্রিনটা সবার আগে দেখায়।
 * প্রথমবার: ব্যবহারকারীকে নতুন PIN সেট করতে বলে (দুইবার লিখিয়ে কনফার্ম করে)।
 * পরেরবার থেকে: সেভ করা PIN-এর সাথে মিলিয়ে দেখে, মিললে তবেই MainActivity খোলে।
 */
class LockActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLockBinding
    private lateinit var prefs: PrefsManager
    private var isSetupMode = false
    private val licenseExecutor = Executors.newSingleThreadExecutor()

    /** PermissionsActivity থেকে ফিরে এলে (Grant করুক বা Continue/Skip করুক) —
     * দুই ক্ষেত্রেই স্বাভাবিক activation/main প্রবাহ এগিয়ে যায়। */
    private val permissionsIntroLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { goToMain() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLockBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
        isSetupMode = !prefs.isPinSet()

        if (isSetupMode) {
            binding.txtLockTitle.text = "Set a new PIN"
            binding.txtLockSubtitle.text = "Choose a 4-6 digit PIN, you'll need it to open the app"
            binding.layoutConfirmPin.visibility = android.view.View.VISIBLE
            binding.btnUnlock.text = "Set PIN"
        } else {
            binding.txtLockTitle.text = "Unlock with PIN"
            binding.txtLockSubtitle.text = "Enter Your Screenlock"
            binding.layoutConfirmPin.visibility = android.view.View.GONE
            binding.btnUnlock.text = "Unlock"
        }

        binding.btnUnlock.setOnClickListener {
            if (isSetupMode) handleSetup() else handleUnlock()
        }

        // PIN ভুলে গেলে পুরো অ্যাপের সেটিংস (টোকেন, চ্যাট আইডি, PIN) রিসেট করার সুযোগ
        binding.txtLockSubtitle.setOnLongClickListener {
            showResetConfirmation()
            true
        }
    }

    private fun handleSetup() {
        val pin = binding.editPin.text.toString()
        val confirm = binding.editPinConfirm.text.toString()

        when {
            pin.length < 4 -> showError("PIN must be at least 4 digits")
            pin != confirm -> showError("PINs do not match")
            else -> {
                prefs.setPin(pin)
                Toast.makeText(this, "PIN set successfully", Toast.LENGTH_SHORT).show()
                proceedAfterAuth()
            }
        }
    }

    private fun handleUnlock() {
        val pin = binding.editPin.text.toString()
        if (prefs.verifyPin(pin)) {
            proceedAfterAuth()
        } else {
            binding.editPin.text?.clear()
            prefs.appendWrongPinAttempt()
            startActivity(Intent(Settings.ACTION_SETTINGS))
            finish()
        }
    }

    private fun showError(message: String) {
        binding.txtError.text = message
    }

    /**
     * PIN ঠিক হওয়ার পর সবার আগে (শুধু একদম প্রথমবার) দরকারি পারমিশনগুলো চাওয়া হয়;
     * এরপর থেকে প্রতিবার সরাসরি activation/main প্রবাহে চলে যায়।
     */
    private fun proceedAfterAuth() {
        if (!prefs.permissionsIntroShown) {
            permissionsIntroLauncher.launch(Intent(this, PermissionsActivity::class.java))
        } else {
            goToMain()
        }
    }

    /**
     * PIN সঠিক হলে আগে সংরক্ষিত লাইসেন্স থাকলে নীরবে সার্ভারে যাচাই করা হয়।
     * লাইসেন্স বৈধ থাকলে Activation screen না দেখিয়েই MainActivity খোলে।
     */
    private fun goToMain() {
        if (prefs.activationCode.isBlank() || prefs.activationToken.isBlank()) {
            openActivation()
            return
        }

        licenseExecutor.execute {
            try {
                // অনলাইন থাকলে প্রতিবার সার্ভারের বর্তমান মেয়াদ/Revocation যাচাই হবে।
                val result = SyncoraWorkerClient(prefs).verify(
                    prefs.activationCode,
                    prefs.workerDeviceId
                )
                val refreshedToken = result.optString("token")
                if (refreshedToken.isBlank()) error("Server did not return a valid license token")
                prefs.activationToken = refreshedToken
                prefs.lastLicenseCheckAt = System.currentTimeMillis()
                runOnUiThread { if (!isFinishing) openMain() }
            } catch (e: Exception) {
                val message = e.message.orEmpty().lowercase()
                val licenseRejected = listOf(
                    "license_invalid", "license invalid", "expired", "revoked",
                    "invalid activation code", "device blocked", "code used"
                ).any { message.contains(it) }

                if (licenseRejected) {
                    prefs.clearActivation()
                    runOnUiThread { if (!isFinishing) openActivation() }
                } else if (tokenNotExpired(prefs.activationToken)) {
                    // নেটওয়ার্ক না থাকলে সংরক্ষিত, মেয়াদ-অবশিষ্ট JWT দিয়ে অফলাইন প্রবেশ।
                    runOnUiThread { if (!isFinishing) openMain() }
                } else {
                    // সংরক্ষিত টোকেনও মেয়াদোত্তীর্ণ এবং সার্ভার অপ্রাপ্য: অনুমান করে প্রবেশ নয়।
                    runOnUiThread { if (!isFinishing) openActivation() }
                }
            }
        }
    }

    private fun tokenNotExpired(token: String): Boolean {
        return try {
            val payload = token.split(".").getOrNull(1) ?: return false
            val bytes = android.util.Base64.decode(
                payload,
                android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
            )
            val expiry = org.json.JSONObject(String(bytes, Charsets.UTF_8)).optLong("exp", 0L)
            expiry > System.currentTimeMillis() / 1000L
        } catch (_: Exception) { false }
    }

    private fun openActivation() {
        startActivity(Intent(this, ActivationActivity::class.java))
        finish()
    }

    private fun openMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    override fun onDestroy() {
        licenseExecutor.shutdownNow()
        super.onDestroy()
    }

    /** ৩ সেকেন্ড সাবটাইটেলে লং-প্রেস করলে এই কনফার্মেশন ডায়ালগ আসে — ভুলে যাওয়া PIN-এর জন্য নিরাপত্তা জাল */
    private fun showResetConfirmation() {
        AlertDialog.Builder(this)
            .setTitle("Reset PIN?")
            .setMessage("This will erase your saved Bot Token, Chat ID, PIN and activation. You'll need to activate the app again.")
            .setPositiveButton("Reset") { _, _ ->
                getSharedPreferences("telegram_backup_prefs", MODE_PRIVATE).edit().clear().apply()
                recreate()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
