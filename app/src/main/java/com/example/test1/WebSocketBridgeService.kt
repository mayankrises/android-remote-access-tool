package com.example.test1

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.MultipartBody
import java.util.Base64
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

class WebSocketBridgeService : Service() {

    private val TAG = "WSBridgeService"
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var webSocket: WebSocket? = null
    private var isConnected = false

    // YOUR RENDER URL. REPLACE WITH YOUR EXACT URL.
    private val RENDER_URL = "wss://phone-relay-ztqf.onrender.com/phone"
    private val TOKEN = "mySecret123" // Must match Render Env Var
    private val DEVICE_ID = "My_Phone_1" // Unique ID

    // Existing HTTP server port
    private val LOCAL_PORT = 8080

    // ---------- NEW: Base URL for file upload ----------
    private val UPLOAD_BASE_URL = "https://phone-relay-ztqf.onrender.com" // CHANGE TO YOUR RENDER URL

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundService()
        startWebSocketConnection()
        return START_STICKY
    }

    private fun startForegroundService() {
        val channelId = "ws_bridge_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "WebSocket Bridge", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NotificationManager::class.java)).createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Relay Connected")
            .setContentText("Forwarding HTTP commands to Node.js")
            .setSmallIcon(android.R.drawable.ic_menu_upload)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        startForeground(2, notification)
    }

    private fun startWebSocketConnection() {
        serviceScope.launch {
            val client = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()

            val request = Request.Builder()
                .url("$RENDER_URL?token=$TOKEN&deviceId=$DEVICE_ID")
                .build()

            webSocket = client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    isConnected = true
                    Log.d(TAG, "✅ Connected to Node.js Relay")
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    Log.d(TAG, "📩 Received command: $text")
                    try {
                        val json = JSONObject(text)
                        val command = json.optString("command")

                        serviceScope.launch {
                            val result = handleLocalCommand(command)
                            if (result != null) {
                                webSocket.send(JSONObject(mapOf(
                                    "type" to "phone_response",
                                    "deviceId" to DEVICE_ID,
                                    "data" to result
                                )).toString())
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error parsing command: ${e.message}")
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    isConnected = false
                    Log.e(TAG, "❌ WebSocket disconnected. Retrying in 5s...")
                    serviceScope.launch {
                        delay(5000)
                        startWebSocketConnection()
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    isConnected = false
                }
            })
        }
    }

    // ---------- NEW: Upload file to the server ----------
    private suspend fun uploadFileToServer(file: File): String? {
        return withContext(Dispatchers.IO) {
            try {
                val client = OkHttpClient()
                val requestBody = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("file", file.name, file.asRequestBody("image/jpeg".toMediaTypeOrNull()))
                    .build()

                val request = Request.Builder()
                    .url("$UPLOAD_BASE_URL/upload")
                    .post(requestBody)
                    .build()

                val response = client.newCall(request).execute()
                if (response.isSuccessful) {
                    val json = JSONObject(response.body?.string() ?: "{}")
                    json.optString("url", null)
                } else {
                    Log.e(TAG, "Upload failed with code ${response.code}")
                    null
                }
            } catch (e: Exception) {
                Log.e(TAG, "Upload error: ${e.message}")
                null
            }
        }
    }

    // ---------- MAIN COMMAND HANDLER ----------
    private suspend fun handleLocalCommand(command: String): String? {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "🛠️ EXECUTING COMMAND: $command")

                // --- DIRECT FILE ACCESS + UPLOAD (NEW) ---
                if (command.startsWith("download/")) {
                    val fileName = command.substringAfter("download/")
                    val file = java.io.File(getOutputDirectory(), fileName)

                    if (!file.exists()) {
                        return@withContext "Error: File not found at ${file.absolutePath}"
                    }

                    Log.d(TAG, "📂 Processing file: ${file.absolutePath}")

                    // ---- Optionally resize before uploading ----
                    var fileToUpload = file
                    if (fileName.startsWith("PHOTO_")) {
                        // Resize to 1024px to reduce upload time & storage
                        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(file.absolutePath, options)

                        val maxSize = 1024
                        var scale = 1.0
                        if (options.outWidth > maxSize || options.outHeight > maxSize) {
                            scale = Math.min(
                                maxSize.toDouble() / options.outWidth,
                                maxSize.toDouble() / options.outHeight
                            )
                        }

                        if (scale < 1.0) {
                            val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                            val newWidth = (options.outWidth * scale).toInt()
                            val newHeight = (options.outHeight * scale).toInt()
                            val scaledBitmap = Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)

                            val baos = ByteArrayOutputStream()
                            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 80, baos)
                            val bytes = baos.toByteArray()

                            // Save resized image to a temporary file
                            val tempFile = File(getOutputDirectory(), "resized_$fileName")
                            tempFile.writeBytes(bytes)

                            // Clean up
                            bitmap.recycle()
                            scaledBitmap.recycle()

                            Log.d(TAG, "✅ Resized photo: ${options.outWidth}x${options.outHeight} -> ${newWidth}x${newHeight}, size: ${bytes.size / 1024} KB")
                            fileToUpload = tempFile
                        }
                    }

                    // ----- UPLOAD the file -----
                    val uploadUrl = uploadFileToServer(fileToUpload)

                    // Delete the temporary resized file if created
                    if (fileToUpload != file) {
                        fileToUpload.delete()
                    }

                    return@withContext if (uploadUrl != null) {
                        "File uploaded: $uploadUrl"
                    } else {
                        "Upload failed"
                    }
                }

                // --- KEEP HTTP FOR OTHER COMMANDS (VIDEO, LOCATION, etc.) ---
                val url = java.net.URL("http://localhost:$LOCAL_PORT/$command")
                val connection = url.openConnection() as java.net.HttpURLConnection
                connection.requestMethod = if (command.startsWith("video") || command.startsWith("photo") ||  command.startsWith("flash")) "POST" else "GET"

                if (command.startsWith("photo") || command.startsWith("video")|| command.startsWith("flash")) {
                    connection.connectTimeout = 30000 // 30 seconds for camera operations
                    connection.readTimeout = 30000
                } else {
                    connection.connectTimeout = 5000
                    connection.readTimeout = 5000
                }

                val username = "infosec_admin"
                val password = "CollegeProject2025!"
                val credentials = "$username:$password"
                val encodedCredentials = Base64.getEncoder().encodeToString(credentials.toByteArray())
                connection.setRequestProperty("Authorization", "Basic $encodedCredentials")

                val responseCode = connection.responseCode
                val response = if (responseCode == 200) {
                    connection.inputStream.bufferedReader().readText()
                } else {
                    "HTTP Error $responseCode"
                }
                connection.disconnect()
                response
            } catch (e: Exception) {
                "Error: ${e.message}"
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun getOutputDirectory(): File {
        return File(applicationContext.filesDir, "RemoteAccess").apply { mkdirs() }
    }

    override fun onDestroy() {
        webSocket?.close(1000, "Service destroyed")
        webSocket = null
        serviceScope.cancel()
        super.onDestroy()
    }
}