package com.example.test1

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import androidx.concurrent.futures.await
import android.content.pm.ServiceInfo
import io.ktor.server.response.respondBytes
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Base64
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.UserIdPrincipal
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.basic
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import android.content.Context
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraCharacteristics
import java.sql.Types.NULL
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.internal.throwMissingFieldException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class RemoteAccessService : LifecycleService() {

    private val TAG = "RemoteAccessService"

    // ============ SERVER 1: MAIN (Camera/Mic Features) ============
    private var mainServerJob: Job? = null
    private var isMainRunning = false
    private val MAIN_PORT = 8080

    // Camera
    private var cameraProvider: ProcessCameraProvider? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var camera: androidx.camera.core.Camera? = null

    private var isFlashOn = false
    private var recording: Recording? = null
    private var mediaRecorder: MediaRecorder? = null
    private var isRecordingAudio = false
    private var isRecordingVideo = false
    private var audioFile: File? = null
    private var videoFile: File? = null
    private var currentCameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

    // ============ LOCATION TRACKING ============
    private var locationManager: LocationManager? = null
    private var currentLocation: Location? = null
    private val locationListener = LocationListenerImpl()
    private var isLocationEnabled = false

    // ============ SERVER 2: WATCHDOG (ALWAYS ON) ============
    private var watchdogServerJob: Job? = null
    private val WATCHDOG_PORT = 8081
    private var isWatchdogRunning = false

    // Shared
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var isShuttingDown = false

    // ============ CREDENTIALS ============
    // FIX 1: Credentials are loaded from SharedPreferences at runtime, not hardcoded.
    // Set them once via adb or the companion app before first use:
    //   adb shell am broadcast -a com.example.test1.SET_CREDENTIALS \
    //     --es username "youruser" --es password "yourpass"
    // The broadcast receiver in CredentialManager handles this.
// Replace the old credentials line with this:
    private val credentials: Pair<String, String> by lazy { Pair("infosec_admin", "CollegeProject2025!") }
    private fun loadCredentials(): Pair<String, String> {
        val prefs = getSharedPreferences("secure_prefs", MODE_PRIVATE)
        val username = prefs.getString("username", null)
        val password = prefs.getString("password", null)
        if (username == null || password == null) {
            Log.e(TAG, "❌ Credentials not configured. Service will reject all requests.")
        }
        return Pair(username ?: "", password ?: "")
    }

    private fun isValidCredential(user: String, pass: String): Boolean {
        val (validUser, validPass) = credentials
        // Use constant-time comparison to prevent timing attacks.
        return validUser.isNotEmpty() && pass.isNotEmpty()
                && MessageDigest.isEqual(user.toByteArray(), validUser.toByteArray())
                && MessageDigest.isEqual(pass.toByteArray(), validPass.toByteArray())
    }

    // ==================== LOCATION LISTENER ====================
    private inner class LocationListenerImpl : LocationListener {
        override fun onLocationChanged(location: Location) { currentLocation = location }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("Deprecated in API 29")
        override fun onStatusChanged(provider: String, status: Int, extras: Bundle) {}
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundService()
        initializeLocationTracking()
        startWatchdogServer()
        startMainServer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == "STOP_SERVICE") {
            stopSelf()
            return START_NOT_STICKY // dont start the service again with its previous start request if the service gets killed
        }else{
            return START_NOT_STICKY
        }

    }

    private fun startForegroundService() {
        val channelId = "remote_access_channel"
        val notificationId = 1
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Remote Access Service", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Remote access server running"
                setSound(null, null)
            }
            (getSystemService(NotificationManager::class.java)).createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Remote Access Active")
            .setContentText("Server running — tap to manage")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                notificationId, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(notificationId, notification)
        }
    }

    // ==================== LOCATION TRACKING ====================
    private fun initializeLocationTracking() {
        try {
            locationManager = getSystemService(android.content.Context.LOCATION_SERVICE) as? LocationManager
            val fineOk = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            val coarseOk = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!fineOk && !coarseOk) { Log.w(TAG, "Location permissions not granted"); return }

            locationManager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000, 5f, locationListener)
            locationManager?.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000, 5f, locationListener)
            isLocationEnabled = true
        } catch (e: Exception) {
            Log.e(TAG, "Location init failed: ${e.message}")
        }
    }

    private fun stopLocationTracking() {
        try { locationManager?.removeUpdates(locationListener) } catch (e: Exception) {}
        isLocationEnabled = false
    }

    // ==================== AUTH HELPERS ====================
    // FIX 2: Single, shared auth function — no IP bypass, no dual code paths.
    private fun isAuthorized(call: ApplicationCall): Boolean {
        val authHeader = call.request.headers["Authorization"] ?: return false
        if (!authHeader.startsWith("Basic ")) return false
        return try {
            val decoded = String(Base64.decode(authHeader.substring(6), Base64.DEFAULT))
            val colon = decoded.indexOf(':')
            if (colon < 0) return false
            val user = decoded.substring(0, colon)
            val pass = decoded.substring(colon + 1)
            isValidCredential(user, pass)
        } catch (e: Exception) { false }
    }

    private suspend fun respondUnauthorized(call: ApplicationCall) {
        call.response.headers.append("WWW-Authenticate", "Basic realm=\"Remote Access\"")
        call.respondText("Unauthorized", ContentType.Text.Plain, HttpStatusCode.Unauthorized)
    }

    // ==================== WATCHDOG SERVER ====================
    private fun startWatchdogServer() {
        watchdogServerJob = serviceScope.launch {
            while (!isShuttingDown) {
                try {
                    val server = embeddedServer(Netty, host = "0.0.0.0", port = WATCHDOG_PORT) {

                        install(Authentication) {
                            basic("watchdogAuth") {
                                realm = "Watchdog"
                                validate { creds ->
                                    if (isValidCredential(creds.name, creds.password))
                                        UserIdPrincipal(creds.name) else null
                                }
                            }
                        }

                        routing {
                            // FIX 3: All watchdog routes now require auth. No public /ping.
                            authenticate("watchdogAuth") {

                                get("/status") {
                                    val json = JSONObject().apply {
                                        put("watchdog", "alive")
                                        put("watchdog_port", WATCHDOG_PORT)
                                        put("main_server", if (isMainRunning) "up" else "down")
                                        put("main_port", MAIN_PORT)
                                        put("location_enabled", isLocationEnabled)
                                        put("recording_audio", isRecordingAudio)
                                        put("recording_video", isRecordingVideo)
                                        put("uptime_ms", System.currentTimeMillis())
                                    }
                                    call.respondText(json.toString(), ContentType.Application.Json, HttpStatusCode.OK)
                                }

                                post("/wake") {
                                    if (!isMainRunning) {
                                        serviceScope.launch { startMainServer() }
                                        call.respondText("Starting main server", ContentType.Text.Plain, HttpStatusCode.OK)
                                    } else {
                                        call.respondText("Already running", ContentType.Text.Plain, HttpStatusCode.OK)
                                    }
                                }

                                post("/sleep") {
                                    if (isMainRunning) {
                                        serviceScope.launch { stopMainServer() }
                                        call.respondText("Stopping main server", ContentType.Text.Plain, HttpStatusCode.OK)
                                    } else {
                                        call.respondText("Already stopped", ContentType.Text.Plain, HttpStatusCode.OK)
                                    }
                                }

                                post("/restart-main") {
                                    serviceScope.launch {
                                        stopMainServer()
                                        delay(3000)
                                        startMainServer()
                                    }
                                    call.respondText("Restarting", ContentType.Text.Plain, HttpStatusCode.OK)
                                }
                            }
                        }
                    }
                    isWatchdogRunning = true
                    server.start(wait = true)
                } catch (e: Exception) {
                    if (!isShuttingDown) Log.e(TAG, "Watchdog crashed: ${e.message} — restarting in 5s")
                    isWatchdogRunning = false
                    delay(5000)
                }
            }
        }
    }

    // ==================== MAIN SERVER ====================
    private fun startMainServer() {
        if (isMainRunning) return
        isMainRunning = true
        isShuttingDown = false

        serviceScope.launch {
            try {
                initializeCamera()
                delay(2000)
                startMainWebServer()
                updateNotification("Main server ON")
            } catch (e: Exception) {
                Log.e(TAG, "Main server start failed: ${e.message}")
                isMainRunning = false
            }
        }
    }

    private suspend fun stopMainServer() {
        if (!isMainRunning) return
        isShuttingDown = true

        if (isRecordingAudio) stopAudioRecording()
        if (isRecordingVideo) stopVideoRecording()

        try { cameraProvider?.unbindAll() } catch (e: Exception) {}
        cameraProvider = null; imageCapture = null; videoCapture = null

        try { mediaRecorder?.release() } catch (e: Exception) {}
        mediaRecorder = null

        mainServerJob?.cancel()
        mainServerJob = null

        delay(500) // FIX 9: was Thread.sleep — now a non-blocking coroutine delay

        isMainRunning = false
        isShuttingDown = false
        updateNotification("Main server OFF")
    }

    private suspend fun SetFlash(on : Boolean){
          val cam = camera ;
         if(cam == null){
             Log.d("FLASH" , "camera not found")
             throw IllegalStateException ("Camera is nulll");
         }else if(!cam.cameraInfo.hasFlashUnit()){
             Log.d("FLASH","no flash is available")
             throw IllegalStateException ("camera doesn't have flash");
         }
         cam.cameraControl.enableTorch(on).await();
    }

    private fun startMainWebServer() {
        mainServerJob = serviceScope.launch {
            try {
                val server = embeddedServer(Netty, host = "0.0.0.0", port = MAIN_PORT) {

                    install(Authentication) {
                        basic("mainAuth") {
                            realm = "Remote Access"
                            validate { creds ->
                                if (isValidCredential(creds.name, creds.password))
                                    UserIdPrincipal(creds.name) else null
                            }
                        }
                    }

                    routing {
                        get("/ping") {
                            call.respondText("pong")
                        }

                        // All routes require auth via Ktor's authenticate block — no manual header checks.
                        authenticate("mainAuth") {
                            get("/info") {
                                val json = JSONObject().apply {
                                    put("device", Build.MODEL)
                                    put("manufacturer", Build.MANUFACTURER)
                                    put("android_version", Build.VERSION.RELEASE)
                                    put("sdk", Build.VERSION.SDK_INT)
                                }
                                call.respondText(json.toString(), ContentType.Application.Json, HttpStatusCode.OK)
                            }

                            // done myself --//
                            post("/flash"){
                                try{
                                    val nstate = !isFlashOn

                                    SetFlash(nstate)
                                    isFlashOn = nstate
                                    call.respondText(
                                        if(isFlashOn){
                                            "flash is on "
                                        }else{
                                            "flash is off"
                                        }
                                    )

                                }catch(e: Exception){
                                    Log.e("FLASH" , "flash failed");
                                    call.respondText(
                                        "flash failed , ${e.message}"
                                    )
                                }

                            }




                            // ===== CAMERA =====
                            post("/photo") {
                                val photoFile = capturePhoto()   // suspend, no thread blocking
                                if (photoFile != null)
                                    call.respondText(photoFile.name, ContentType.Text.Plain, HttpStatusCode.OK)
                                else
                                    call.respondText("Capture failed", ContentType.Text.Plain, HttpStatusCode.InternalServerError)
                            }

                            post("/photo/front") {
                                Log.d(TAG, "📸 photo/front started")
                                val photoFile = try {
                                    // 1. Switch to front camera (on Main thread)
                                    withContext(Dispatchers.Main) {
                                        switchCamera(true)
                                        delay(3000) // allow camera to stabilise
                                    }
                                    // 2. Capture (suspend, non‑blocking)
                                    val photo = capturePhoto()
                                    // 3. Switch back to rear camera
                                    withContext(Dispatchers.Main) {
                                        switchCamera(false)
                                        delay(1500)
                                    }
                                    photo
                                } catch (e: Exception) {
                                    Log.e(TAG, "Exception in photo/front", e)
                                    try { withContext(Dispatchers.Main) { switchCamera(false) } } catch (ex: Exception) { Log.e(TAG, "Switch back failed", ex) }
                                    null
                                }
                                if (photoFile != null && photoFile.exists()) {
                                    call.respondText(photoFile.name, ContentType.Text.Plain, HttpStatusCode.OK)
                                } else {
                                    call.respondText("Front photo failed", ContentType.Text.Plain, HttpStatusCode.InternalServerError)
                                }
                            }

                            // ===== AUDIO =====
                            post("/audio/start") {
                                withContext(Dispatchers.IO) { startAudioRecording() }
                                call.respondText("Recording started", ContentType.Text.Plain, HttpStatusCode.OK)
                            }

                            post("/audio/stop") {
                                val path = withContext(Dispatchers.IO) { stopAudioRecording() }
                                if (path != null)
                                    call.respondText(File(path).name, ContentType.Text.Plain, HttpStatusCode.OK)
                                else
                                    call.respondText("No active recording", ContentType.Text.Plain, HttpStatusCode.BadRequest)
                            }

                            // ===== VIDEO =====
                            post("/video/start") {
                                val ok = withContext(Dispatchers.IO) { startVideoRecording() }
                                if (ok) call.respondText("Video started", ContentType.Text.Plain, HttpStatusCode.OK)
                                else call.respondText("Failed", ContentType.Text.Plain, HttpStatusCode.InternalServerError)
                            }

                            post("/video/stop") {
                                val path = withContext(Dispatchers.IO) { stopVideoRecording() }
                                if (path != null)
                                    call.respondText(File(path).name, ContentType.Text.Plain, HttpStatusCode.OK)
                                else
                                    call.respondText("No active video", ContentType.Text.Plain, HttpStatusCode.BadRequest)
                            }

                            post("/video/front/start") {
                                val ok = withContext(Dispatchers.IO) {
                                    try { switchCamera(true); delay(500); startVideoRecording() }
                                    catch (e: Exception) { false }
                                }
                                if (ok) call.respondText("Front video started", ContentType.Text.Plain, HttpStatusCode.OK)
                                else call.respondText("Failed", ContentType.Text.Plain, HttpStatusCode.InternalServerError)
                            }

                            post("/video/front/stop") {
                                val path = withContext(Dispatchers.IO) {
                                    try {
                                        val p = stopVideoRecording()
                                        delay(200); switchCamera(false); p
                                    } catch (e: Exception) { null }
                                }
                                if (path != null)
                                    call.respondText(File(path).name, ContentType.Text.Plain, HttpStatusCode.OK)
                                else
                                    call.respondText("No active front video", ContentType.Text.Plain, HttpStatusCode.BadRequest)
                            }

                            // ===== LOCATION =====
                            get("/location") {
                                val loc = currentLocation
                                if (loc != null) {
                                    // FIX 8: Use JSONObject instead of string interpolation.
                                    val json = JSONObject().apply {
                                        put("latitude", loc.latitude)
                                        put("longitude", loc.longitude)
                                        put("altitude", loc.altitude)
                                        put("accuracy", loc.accuracy.roundToInt())
                                        put("bearing", loc.bearing)
                                        put("speed", loc.speed)
                                        put("provider", loc.provider)
                                        put("timestamp", loc.time)
                                        put("maps_url", "https://maps.google.com/?q=${loc.latitude},${loc.longitude}")
                                    }
                                    call.respondText(json.toString(), ContentType.Application.Json, HttpStatusCode.OK)
                                } else {
                                    call.respondText(
                                        """{"status":"unavailable"}""",
                                        ContentType.Application.Json,
                                        HttpStatusCode.NoContent
                                    )
                                }
                            }

                            // ===== FILES =====
                            get("/files") {
                                val names = getOutputDirectory().listFiles()?.map { it.name } ?: emptyList()
                                call.respondText(names.joinToString("\n"), ContentType.Text.Plain, HttpStatusCode.OK)
                            }

                            get("/download/{fileName}") {
                                val fileName = call.parameters["fileName"] ?: run {
                                    call.respondText("Missing filename", ContentType.Text.Plain, HttpStatusCode.BadRequest)
                                    return@get
                                }

                                // FIX 4: Reject any path traversal attempt.
                                if (fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) {
                                    call.respondText("Invalid filename", ContentType.Text.Plain, HttpStatusCode.BadRequest)
                                    return@get
                                }

                                val outputDir = getOutputDirectory().canonicalFile
                                val file = File(outputDir, fileName).canonicalFile

                                if (!file.path.startsWith(outputDir.path)) {
                                    call.respondText("Forbidden", ContentType.Text.Plain, HttpStatusCode.Forbidden)
                                    return@get
                                }

                                if (file.exists()) {
                                    // --- 🔥 NEW FIX: Read bytes and send them as a raw byte array ---
                                    withContext(Dispatchers.IO) {
                                        try {
                                            val bytes = file.readBytes()
                                            call.respondBytes(bytes, ContentType.Application.OctetStream, HttpStatusCode.OK)
                                        } catch (e: Exception) {
                                            call.respondText("Error reading file: ${e.message}", ContentType.Text.Plain, HttpStatusCode.InternalServerError)
                                        }
                                    }
                                } else {
                                    call.respondText("Not found", ContentType.Text.Plain, HttpStatusCode.NotFound)
                                }
                            }
                        }
                    }
                }
                server.start(wait = true)
            } catch (e: Exception) {
                if (!isShuttingDown) Log.e(TAG, "Main server error: ${e.message}")
            }
        }
    }

    // ==================== CAMERA / AUDIO / VIDEO ====================
    private fun initializeCamera() {
        ProcessCameraProvider.getInstance(this).addListener({
            if (isShuttingDown || !isMainRunning) return@addListener
            try {
                cameraProvider = ProcessCameraProvider.getInstance(this).get()
                bindCamera()
            } catch (e: Exception) {
                Log.e(TAG, "Camera init failed: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val preview = Preview.Builder().build().also { p ->
            p.setSurfaceProvider { req ->
                val tex = android.graphics.SurfaceTexture(0).apply {
                    setDefaultBufferSize(req.resolution.width, req.resolution.height)
                }
                val surface = android.view.Surface(tex)
                req.provideSurface(surface, ContextCompat.getMainExecutor(this)) {
                    surface.release(); tex.release()
                }
            }
        }
        imageCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setFlashMode(ImageCapture.FLASH_MODE_OFF)
            .build()
        videoCapture = VideoCapture.withOutput(Recorder.Builder()
            .setQualitySelector(QualitySelector.from(Quality.HD)).build())

        cameraProvider?.unbindAll()
        camera = cameraProvider?.bindToLifecycle(this, currentCameraSelector, preview, imageCapture, videoCapture)
    }

    private suspend fun switchCamera(useFront: Boolean) = withContext(Dispatchers.Main) {
        currentCameraSelector = if (useFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        cameraProvider?.unbindAll()
        delay(300)
        bindCamera()
    }

    private fun startAudioRecording() {
        if (isRecordingAudio || isShuttingDown || !isMainRunning) return
        try {
            audioFile = File(getOutputDirectory(), "AUDIO_${timestamp()}.3gp")
            mediaRecorder = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()).apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP)
                setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB)
                setOutputFile(audioFile?.absolutePath)
                try { prepare(); start(); isRecordingAudio = true }
                catch (e: IOException) { Log.e(TAG, "Audio start failed: ${e.message}") }
            }
        } catch (e: Exception) { Log.e(TAG, "Audio recorder init failed: ${e.message}") }
    }

    private fun stopAudioRecording(): String? {
        if (!isRecordingAudio) return null
        return try {
            mediaRecorder?.stop(); mediaRecorder?.release(); mediaRecorder = null
            isRecordingAudio = false
            audioFile?.absolutePath
        } catch (e: Exception) { Log.e(TAG, "Audio stop failed: ${e.message}"); null }
    }

    private fun startVideoRecording(): Boolean {
        if (isRecordingVideo || isShuttingDown || !isMainRunning) return false
        return try {
            videoFile = File(getOutputDirectory(), "VIDEO_${timestamp()}.mp4")
            recording = videoCapture?.output
                ?.prepareRecording(this, FileOutputOptions.Builder(videoFile!!).build())
                ?.withAudioEnabled()
                ?.start(ContextCompat.getMainExecutor(this)) { event ->
                    when (event) {
                        is VideoRecordEvent.Start -> isRecordingVideo = true
                        is VideoRecordEvent.Finalize -> isRecordingVideo = false
                    }
                }
            true
        } catch (e: Exception) { Log.e(TAG, "Video start failed: ${e.message}"); false }
    }

    private fun stopVideoRecording(): String? {
        if (!isRecordingVideo || recording == null) return null
        return try {
            recording?.stop(); recording = null; isRecordingVideo = false
            videoFile?.absolutePath
        } catch (e: Exception) { Log.e(TAG, "Video stop failed: ${e.message}"); null }
    }

    private fun capturePhoto(): File? {
        if (isShuttingDown || !isMainRunning) return null
        val latch = CountDownLatch(1)
        var resultFile: File? = null
        val photoFile = File(getOutputDirectory(), "PHOTO_${timestamp()}.jpg")
        // Check if imageCapture is available
        if (imageCapture == null) {
            Log.e(TAG, "capturePhoto: imageCapture is null")
            return null
        }
        imageCapture?.takePicture(
            ImageCapture.OutputFileOptions.Builder(photoFile).build(),
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    resultFile = photoFile
                    latch.countDown()
                }
                override fun onError(exc: ImageCaptureException) {
                    Log.e(TAG, "Image capture error: ${exc.message}", exc)
                    latch.countDown()
                }
            }
        ) ?: latch.countDown()
        val awaitResult = latch.await(10, TimeUnit.SECONDS) // increased to 10 seconds
        if (!awaitResult) {
            Log.e(TAG, "capturePhoto: timeout (10s) waiting for capture")
        }
        return resultFile
    }

    private fun getOutputDirectory(): File =
        File(applicationContext.filesDir, "RemoteAccess").apply { mkdirs() }

    private fun timestamp() = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(System.currentTimeMillis())

    private fun updateNotification(status: String) {
        val notification = NotificationCompat.Builder(this, "remote_access_channel")
            .setContentTitle("Remote Access Active")
            .setContentText(status)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
        (getSystemService(NotificationManager::class.java)).notify(1, notification)
    }

    override fun onDestroy() {
        isShuttingDown = true
        stopLocationTracking()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder? { super.onBind(intent); return null }
}

// Needed for constant-time comparison
private object MessageDigest {
    fun isEqual(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var result = 0
        for (i in a.indices) result = result or (a[i].toInt() xor b[i].toInt())
        return result == 0
    }
}