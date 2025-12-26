package mr.suraj.activities

import android.annotation.SuppressLint
import androidx.appcompat.app.AppCompatActivity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import android.util.Log
import android.util.Patterns
import android.widget.Toast
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.view.View
import mr.suraj.R
import mr.suraj.services.CommandService
import mr.suraj.utils.Constants
import java.io.File
import kotlinx.coroutines.*
import androidx.lifecycle.lifecycleScope


class MainActivity : AppCompatActivity() {

    private val prefs by lazy { this.getSharedPreferences("com.android.hawkshaw", Context.MODE_PRIVATE) }
    private val permissionRationale = "SpyGuard Pro needs permissions to monitor your device and sync data securely."
    private var isRequestingPermissions = false
    private var isActivityActive = false
    private var loginSuccessful = false
    private var permissionRequestCount = 0
    private val MAX_PERMISSION_REQUESTS = 5
    
    // UI Elements
    private var statusContainer: LinearLayout? = null
    private var statusText: TextView? = null
    private var progressBar: ProgressBar? = null
    private var btnLogin: Button? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        
        isActivityActive = true
        
        // Initialize UI
        initializeUI()
        
        // Check if already logged in
        val savedEmail = prefs.getString("email", null)
        if (savedEmail != null && savedEmail != "null") {
            Log.i("MainActivity", "User already logged in: $savedEmail")
            loginSuccessful = true
            showStatus("Welcome back! Reconnecting...")
            startAfterLogin()
        } else {
            // Show login screen - NO permission requests here
            Log.i("MainActivity", "No saved login, showing login screen")
            hideStatus()
            setupLoginButton()
        }
    }
    
    private fun initializeUI() {
        statusContainer = findViewById(R.id.status_container)
        statusText = findViewById(R.id.status_text)
        progressBar = findViewById(R.id.progress_bar)
        btnLogin = findViewById(R.id.btn_login)
    }
    
    private fun showStatus(message: String) {
        runOnUiThread {
            statusContainer?.visibility = View.VISIBLE
            statusText?.text = message
        }
    }
    
    private fun hideStatus() {
        runOnUiThread {
            statusContainer?.visibility = View.GONE
        }
    }
    
    override fun onResume() {
        super.onResume()
        isActivityActive = true
    }
    
    override fun onPause() {
        super.onPause()
        isActivityActive = false
    }

    @SuppressLint("ApplySharedPref")
    private fun setupLoginButton() {
        val etEmail = findViewById<EditText>(R.id.et_email)
        val etPassword = findViewById<EditText>(R.id.et_password)
        
        btnLogin?.setOnClickListener {
            val email: String = etEmail?.text.toString().trim()
            val password: String = etPassword?.text.toString().trim()
            
            Log.d("MainActivity", "Login button clicked - Email: $email")
            
            when {
                email.isEmpty() -> {
                    showErrorToast("Please enter your email address")
                    etEmail?.requestFocus()
                }
                !Patterns.EMAIL_ADDRESS.matcher(email).matches() -> {
                    showErrorToast("Please enter a valid email address")
                    etEmail?.requestFocus()
                }
                password.isEmpty() -> {
                    showErrorToast("Please enter your password")
                    etPassword?.requestFocus()
                }
                password.length < 8 -> {
                    showErrorToast("Password must be at least 8 characters")
                    etPassword?.requestFocus()
                }
                else -> {
                    // Valid credentials - proceed with login
                    performLogin(email, password)
                }
            }
        }
    }
    
    private fun performLogin(email: String, password: String) {
        btnLogin?.isEnabled = false
        btnLogin?.text = "Authenticating..."
        showStatus("Verifying credentials...")
        
        Log.i("MainActivity", "Login validation passed, saving credentials")
        
        // Save credentials
        prefs.edit().apply {
            putString("email", email)
            putString("password", password)
            apply()
        }
        
        // Mark login as successful
        loginSuccessful = true
        
        lifecycleScope.launch {
            delay(800)
            showStatus("Login successful!")
            delay(500)
            showStatus("Setting up permissions...")
            delay(300)
            startAfterLogin()
        }
    }
    
    private fun showErrorToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun startAfterLogin() {
        // Only proceed if login was successful
        if (!loginSuccessful) {
            Log.w("MainActivity", "startAfterLogin called without successful login")
            return
        }
        
        if (hasPermissions()) {
            launchService()
        } else {
            showStatus("Please grant permissions to continue...")
            requestAppPermissions()
        }
    }
    
    private fun launchService() {
        showStatus("Starting secure service...")
        Log.i("MainActivity", "All permissions granted, starting CommandService")
        
        try {
            startService(Intent(this, CommandService::class.java))
            Toast.makeText(this, "✓ Service started successfully!", Toast.LENGTH_SHORT).show()
            
            // Dump logs after service starts (only if we have permission)
            dumpLogs()
            
            lifecycleScope.launch {
                delay(1000)
                finish()
            }
        } catch (e: Exception) {
            Log.e("MainActivity", "Failed to start service: ${e.message}")
            Toast.makeText(this, "Failed to start service", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestAppPermissions() {
        if (!loginSuccessful) {
            Log.w("MainActivity", "Cannot request permissions before login")
            return
        }
        
        if (permissionRequestCount >= MAX_PERMISSION_REQUESTS) {
            Log.w("MainActivity", "Max permission requests reached, starting service anyway")
            Toast.makeText(this, "Some permissions denied. Limited features available.", Toast.LENGTH_LONG).show()
            launchService()
            return
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val permissionsToRequest = Constants.PERMISSIONS.filter { 
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED 
            }
            
            if (permissionsToRequest.isEmpty()) {
                Log.i("MainActivity", "All permissions already granted")
                launchService()
                return
            }
            
            // Check if we need to show rationale
            val needsRationale = permissionsToRequest.any { 
                ActivityCompat.shouldShowRequestPermissionRationale(this, it) 
            }
            
            if (needsRationale && permissionRequestCount == 0) {
                showPermissionRationale(permissionsToRequest)
            } else {
                permissionRequestCount++
                val granted = Constants.PERMISSIONS.size - permissionsToRequest.size
                showStatus("Permission ${granted + 1} of ${Constants.PERMISSIONS.size}")
                Log.i("MainActivity", "Requesting all ${permissionsToRequest.size} permissions at once")
                ActivityCompat.requestPermissions(this, permissionsToRequest.toTypedArray(), 999)
            }
        } else {
            // Pre-Marshmallow, permissions granted at install
            launchService()
        }
    }

    private fun hasPermissions(): Boolean {
        for (permission in Constants.PERMISSIONS)
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) return false
        return true
    }

    private fun showPermissionRationale(permissions: List<String>) {
        AlertDialog.Builder(this)
            .setIcon(R.drawable.ic_shield)
            .setTitle("Permissions Required")
            .setMessage(permissionRationale)
            .setCancelable(false)
            .setPositiveButton("Grant Access") { dialog, _ ->
                dialog.dismiss()
                permissionRequestCount++
                ActivityCompat.requestPermissions(this, permissions.toTypedArray(), 999)
            }
            .setNegativeButton("Skip") { dialog, _ ->
                dialog.dismiss()
                Toast.makeText(this, "Some features may be limited", Toast.LENGTH_SHORT).show()
                launchService()
            }
            .create().show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        
        if (requestCode != 999) return
        
        // Prevent duplicate handling
        if (isRequestingPermissions) {
            Log.w("MainActivity", "Ignoring duplicate permission callback")
            return
        }
        
        if (!isActivityActive || isFinishing) {
            Log.w("MainActivity", "Activity not active, ignoring")
            return
        }
        
        if (!loginSuccessful) {
            Log.w("MainActivity", "Login not complete, ignoring permission result")
            return
        }
        
        isRequestingPermissions = true
        
        val grantedCount = grantResults.count { it == PackageManager.PERMISSION_GRANTED }
        Log.i("MainActivity", "Permission result: $grantedCount/${grantResults.size} granted")
        
        val remainingPermissions = Constants.PERMISSIONS.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        
        if (remainingPermissions.isEmpty()) {
            // All permissions granted
            Log.i("MainActivity", "All permissions granted!")
            showStatus("All permissions granted!")
            Toast.makeText(this, "✓ All permissions granted!", Toast.LENGTH_SHORT).show()
            
            lifecycleScope.launch {
                delay(500)
                isRequestingPermissions = false
                launchService()
            }
        } else if (permissionRequestCount >= MAX_PERMISSION_REQUESTS) {
            // Max attempts reached
            Log.w("MainActivity", "Max permission attempts reached, ${remainingPermissions.size} still missing")
            isRequestingPermissions = false
            Toast.makeText(this, "Starting with available permissions...", Toast.LENGTH_SHORT).show()
            launchService()
        } else {
            // Request remaining permissions with delay
            Log.i("MainActivity", "${remainingPermissions.size} permissions remaining, attempt $permissionRequestCount")
            
            lifecycleScope.launch {
                delay(800) // Reduced delay
                
                if (!isActivityActive || isFinishing) {
                    isRequestingPermissions = false
                    return@launch
                }
                
                isRequestingPermissions = false
                requestAppPermissions()
            }
        }
    }

    private fun dumpLogs() {
        // Only dump logs if we have storage permission (checked after login)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
                try {
                    val appDirectory = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Hawkshaw")
                    if (!appDirectory.exists()) appDirectory.mkdirs()
                    val logFile = File(appDirectory, "logcat_${System.currentTimeMillis()}.txt")
                    Runtime.getRuntime().exec("logcat -f ${logFile.absolutePath}")
                    Log.d("MainActivity", "Logs dumped to: ${logFile.path}")
                } catch (e: Exception) {
                    Log.e("MainActivity", "Failed to dump logs: ${e.message}")
                }
            }
        }
    }
}
