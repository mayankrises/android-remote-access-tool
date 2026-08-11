package com.example.test1

import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

class RemoteAccessActivity : AppCompatActivity() {

    private val TAG = "RemoteAccessActivity"
    private val scope = MainScope()

    // Configuration
    private val username = "infosec_admin"
    private val password = "CollegeProject2025!"
    private var serverHost = "localhost"  // Default
    private var mainPort = 8080
    private var watchdogPort = 8081

    // UI Components
    private lateinit var outputTextView: TextView
    private lateinit var scrollView: ScrollView
    private lateinit var hostEditText: EditText
    private lateinit var pingButton: Button
    private lateinit var statusButton: Button
    private lateinit var photoButton: Button
    private lateinit var frontPhotoButton: Button
    private lateinit var videoStartButton: Button
    private lateinit var videoStopButton: Button
    private lateinit var locationButton: Button
    private lateinit var clearButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Set the layout - THIS IS CRITICAL!
        setContentView(R.layout.activity_remote_access)

        // Initialize UI AFTER setting content view
        initializeUI()

        // Setup button listeners
        setupListeners()

        Log.d(TAG, "✅ RemoteAccessActivity initialized")
    }

    // ============== UI INITIALIZATION ==============
    private fun initializeUI() {
        try {
            // Find views by ID - Make sure these match the XML file exactly
            outputTextView = findViewById(R.id.outputTextView)
            scrollView = findViewById(R.id.scrollView)
            hostEditText = findViewById(R.id.hostEditText)
            pingButton = findViewById(R.id.pingButton)
            statusButton = findViewById(R.id.statusButton)
            photoButton = findViewById(R.id.photoButton)
            frontPhotoButton = findViewById(R.id.frontPhotoButton)
            videoStartButton = findViewById(R.id.videoStartButton)
            videoStopButton = findViewById(R.id.videoStopButton)
            locationButton = findViewById(R.id.locationButton)
            clearButton = findViewById(R.id.clearButton)

            // Set default host
            hostEditText.setText("10.0.2.2")  // Emulator default

            Log.d(TAG, "✅ All UI views initialized successfully")
            addOutput("📱 Control Panel Ready\n")

        } catch (e: Exception) {
            Log.e(TAG, "❌ Error initializing UI: ${e.message}")
            e.printStackTrace()
        }
    }

    // ============== SETUP LISTENERS ==============
    private fun setupListeners() {
        try {
            pingButton.setOnClickListener { testPing() }
            statusButton.setOnClickListener { getStatus() }
            photoButton.setOnClickListener { capturePhoto() }
            frontPhotoButton.setOnClickListener { captureFrontPhoto() }
            videoStartButton.setOnClickListener { startVideo() }
            videoStopButton.setOnClickListener { stopVideo() }
            locationButton.setOnClickListener { getLocation() }
            clearButton.setOnClickListener { clearOutput() }

            Log.d(TAG, "✅ All button listeners attached")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error setting up listeners: ${e.message}")
            e.printStackTrace()
        }
    }

    // ============== API CALLS ==============
    private fun testPing() {
        updateHost()
        scope.launch(Dispatchers.IO) {
            try {
                val url = URL("http://$serverHost:$watchdogPort/ping")
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 5000
                connection.readTimeout = 5000

                val responseCode = connection.responseCode
                val response = if (responseCode == 200) {
                    connection.inputStream.bufferedReader().readText()
                } else {
                    "Error: HTTP $responseCode"
                }
                connection.disconnect()

                runOnUiThread {
                    addOutput("✅ PING Response: $response\n")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    addOutput("❌ PING Error: ${e.message}\n")
                }
                Log.e(TAG, "Ping error: ${e.message}")
            }
        }
    }

    private fun getStatus() {
        updateHost()
        scope.launch(Dispatchers.IO) {
            try {
                val url = URL("http://$serverHost:$watchdogPort/status")
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.requestProperty("Authorization", getBasicAuth())
                connection.connectTimeout = 5000
                connection.readTimeout = 5000

                val responseCode = connection.responseCode
                val response = if (responseCode == 200) {
                    connection.inputStream.bufferedReader().readText()
                } else {
                    "Error: HTTP $responseCode"
                }
                connection.disconnect()

                runOnUiThread {
                    addOutput("📊 Status:\n$response\n\n")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    addOutput("❌ Status Error: ${e.message}\n\n")
                }
                Log.e(TAG, "Status error: ${e.message}")
            }
        }
    }

    private fun HttpURLConnection.requestProperty(string: String, basicAuth: String) {}

    private fun capturePhoto() {
        updateHost()
        scope.launch(Dispatchers.IO) {
            try {
                val url = URL("http://$serverHost:$mainPort/photo")
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.requestProperty("Authorization", getBasicAuth())
                connection.connectTimeout = 10000
                connection.readTimeout = 10000

                val responseCode = connection.responseCode
                val response = if (responseCode == 200) {
                    connection.inputStream.bufferedReader().readText()
                } else {
                    "Error: HTTP $responseCode"
                }
                connection.disconnect()

                runOnUiThread {
                    addOutput("📷 Photo: $response\n")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    addOutput("❌ Photo Error: ${e.message}\n")
                }
                Log.e(TAG, "Photo error: ${e.message}")
            }
        }
    }

    private fun captureFrontPhoto() {
        updateHost()
        scope.launch(Dispatchers.IO) {
            try {
                val url = URL("http://$serverHost:$mainPort/photo/front")
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.requestProperty("Authorization", getBasicAuth())
                connection.connectTimeout = 10000
                connection.readTimeout = 10000

                val responseCode = connection.responseCode
                val response = if (responseCode == 200) {
                    connection.inputStream.bufferedReader().readText()
                } else {
                    "Error: HTTP $responseCode"
                }
                connection.disconnect()

                runOnUiThread {
                    addOutput("📱 Front Photo: $response\n")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    addOutput("❌ Front Photo Error: ${e.message}\n")
                }
                Log.e(TAG, "Front photo error: ${e.message}")
            }
        }
    }

    private fun startVideo() {
        updateHost()
        scope.launch(Dispatchers.IO) {
            try {
                val url = URL("http://$serverHost:$mainPort/video/start")
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.requestProperty("Authorization", getBasicAuth())
                connection.connectTimeout = 10000
                connection.readTimeout = 10000

                val responseCode = connection.responseCode
                val response = if (responseCode == 200) {
                    connection.inputStream.bufferedReader().readText()
                } else {
                    "Error: HTTP $responseCode"
                }
                connection.disconnect()

                runOnUiThread {
                    addOutput("🎬 Video Started: $response\n")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    addOutput("❌ Video Start Error: ${e.message}\n")
                }
                Log.e(TAG, "Video start error: ${e.message}")
            }
        }
    }

    private fun stopVideo() {
        updateHost()
        scope.launch(Dispatchers.IO) {
            try {
                val url = URL("http://$serverHost:$mainPort/video/stop")
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.requestProperty("Authorization", getBasicAuth())
                connection.connectTimeout = 10000
                connection.readTimeout = 10000

                val responseCode = connection.responseCode
                val response = if (responseCode == 200) {
                    connection.inputStream.bufferedReader().readText()
                } else {
                    "Error: HTTP $responseCode"
                }
                connection.disconnect()

                runOnUiThread {
                    addOutput("⏹️ Video Stopped: $response\n")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    addOutput("❌ Video Stop Error: ${e.message}\n")
                }
                Log.e(TAG, "Video stop error: ${e.message}")
            }
        }
    }

    private fun getLocation() {
        updateHost()
        scope.launch(Dispatchers.IO) {
            try {
                val url = URL("http://$serverHost:$mainPort/location/json")
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.requestProperty("Authorization", getBasicAuth())
                connection.connectTimeout = 5000
                connection.readTimeout = 5000

                val responseCode = connection.responseCode
                val response = if (responseCode == 200) {
                    connection.inputStream.bufferedReader().readText()
                } else {
                    "Error: HTTP $responseCode"
                }
                connection.disconnect()

                runOnUiThread {
                    addOutput("📍 Location:\n$response\n\n")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    addOutput("❌ Location Error: ${e.message}\n\n")
                }
                Log.e(TAG, "Location error: ${e.message}")
            }
        }
    }

    // ============== UTILITY FUNCTIONS ==============
    private fun getBasicAuth(): String {
        val credentials = "$username:$password"
        val encoded = Base64.getEncoder().encodeToString(credentials.toByteArray())
        return "Basic $encoded"
    }

    private fun updateHost() {
        val inputHost = hostEditText.text.toString().trim()
        if (inputHost.isNotEmpty()) {
            serverHost = inputHost
            Log.d(TAG, "Server host updated to: $serverHost")
        }
    }

    private fun addOutput(text: String) {
        runOnUiThread {
            outputTextView.append(text)
            // Auto-scroll to bottom
            scrollView.post {
                scrollView.fullScroll(ScrollView.FOCUS_DOWN)
            }
        }
    }

    private fun clearOutput() {
        outputTextView.text = ""
        Log.d(TAG, "Output cleared")
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "💀 RemoteAccessActivity destroyed")
    }
}