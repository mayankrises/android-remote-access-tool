package com.example.test1

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Log.d("BootReceiver", "Boot completed received! Action: ${intent.action}")

        // Check if this is a boot event
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == "android.intent.action.QUICKBOOT_POWERON" ||
            intent.action == "com.htc.intent.action.QUICKBOOT_POWERON") {

            Log.d("BootReceiver", "Device booted - starting both services")

            // 1. Start the original HTTP Server (Camera/Location/Video)
            val httpIntent = Intent(context, RemoteAccessService::class.java)

            // 2. Start the NEW WebSocket Bridge (Connects to Render)
            val wsIntent = Intent(context, WebSocketBridgeService::class.java)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(httpIntent)
                context.startForegroundService(wsIntent)
                Log.d("BootReceiver", "Started both foreground services")
            } else {
                context.startService(httpIntent)
                context.startService(wsIntent)
                Log.d("BootReceiver", "Started both background services")
            }
        }
    }
}