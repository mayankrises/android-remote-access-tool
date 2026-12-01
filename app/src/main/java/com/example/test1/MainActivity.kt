package com.example.test1

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private val TAG = "MainActivity"
    private val PERMISSION_REQUEST_CODE = 100

    // UI Components
    private lateinit var statusTextView: TextView
    private lateinit var startServiceButton: Button
    private lateinit var stopServiceButton: Button
    private lateinit var openControlPanelButton: Button

    override fun onCreate(savedInstanceState: Bundle?) { // bundle is android class that stores key value pairs
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Initialize UI
        initializeUI()

        // Request permissions
        requestRequiredPermissions()

        // Check if service is already running
        checkServiceStatus()
    }

    // ============== UI INITIALIZATION ==============
    private fun initializeUI() {
        statusTextView = findViewById(R.id.statusTextView)
        startServiceButton = findViewById(R.id.startServiceButton)
        stopServiceButton = findViewById(R.id.stopServiceButton)
        openControlPanelButton = findViewById(R.id.openControlPanelButton)

        // Start Service Button
        startServiceButton.setOnClickListener {
            Log.d(TAG, "Start Service button clicked")
            startRemoteAccessService()
        }

        // Stop Service Button
        stopServiceButton.setOnClickListener {
            Log.d(TAG, "Stop Service button clicked")
            stopRemoteAccessService()
        }

        // Open Control Panel Button
        openControlPanelButton.setOnClickListener {
            Log.d(TAG, "Open Control Panel button clicked")
            val intent = Intent(this, RemoteAccessActivity::class.java)
            startActivity(intent)
        }
    }

    // ============== PERMISSION HANDLING ==============
    private fun requestRequiredPermissions() {
        val requiredPermissions = arrayOf(
            Manifest.permission.INTERNET,
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )

        // For Android 12 and above
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requiredPermissions.indices.forEach { i ->
                val permission = requiredPermissions[i]
                if (ContextCompat.checkSelfPermission(
                        this,
                        permission
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    ActivityCompat.requestPermissions(
                        this,
                        arrayOf(permission),
                        PERMISSION_REQUEST_CODE + i
                    )
                }
            }
        }

        Log.d(TAG, "Permission request complete")
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        for (i in permissions.indices) {
            if (grantResults[i] == PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "✅ Permission granted: ${permissions[i]}")
            } else {
                Log.w(TAG, "❌ Permission denied: ${permissions[i]}")
            }
        }
    }

    // ============== SERVICE MANAGEMENT ==============
    // ============== SERVICE MANAGEMENT ==============
    private fun startRemoteAccessService() {
        try {
            // 1. Start the original HTTP Server (Camera/Video/Location)
            val httpIntent = Intent(this, RemoteAccessService::class.java)

            // 2. Start the NEW WebSocket Bridge (Connection to Render)
            val wsIntent = Intent(this, WebSocketBridgeService::class.java)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // For Android 8+, start as foreground service
                ContextCompat.startForegroundService(this, httpIntent)
                ContextCompat.startForegroundService(this, wsIntent)
                Log.d(TAG, "🚀 Started both services (HTTP + WS Bridge)")
            } else {
                // For Android 7 and below
                startService(httpIntent)
                startService(wsIntent)
                Log.d(TAG, "🚀 Started both services")
            }

            updateStatus("✅ Services Started")
            statusTextView.setTextColor(android.graphics.Color.GREEN)

        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to start services: ${e.message}")
            updateStatus("❌ Failed to start services")
            e.printStackTrace()
        }
    }

    private fun stopRemoteAccessService() {
        try {
            // Stop both services
            val httpIntent = Intent(this, RemoteAccessService::class.java)
            val wsIntent = Intent(this, WebSocketBridgeService::class.java)

            stopService(httpIntent)
            stopService(wsIntent)

            Log.d(TAG, "🛑 Stopped both services")

            updateStatus("❌ Services Stopped")
            statusTextView.setTextColor(android.graphics.Color.RED)

        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to stop services: ${e.message}")
            e.printStackTrace()
        }
    }
    private fun checkServiceStatus() {
        // This is a simple check - in production, use a more robust method
//        updateStatus("⏳ Initializing...")
        statusTextView.setTextColor(android.graphics.Color.YELLOW)
    }

    private fun updateStatus(message: String) {
        runOnUiThread {
            statusTextView.text = message
            Log.d(TAG, message)
        }
    }

    override fun onResume() {
        super.onResume()
        checkServiceStatus()
    }
}