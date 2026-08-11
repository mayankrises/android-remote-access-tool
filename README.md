# Android Remote Access & Vulnerability Testing Tool

## About This Project

I built this Android app as part of my journey into information security and penetration testing. It's a security research tool that demonstrates how vulnerable Android devices can be to remote access attacks. The whole point is to help people understand these risks and protect themselves better.

The app turns an Android device into a remote‑accessible server. You can connect to it from another device and access the camera, microphone, and location – all the stuff that would be scary if someone unauthorized did it. That's exactly why I made this – to show people what's possible and how to defend against it.

### ⚠️ Important: Two Components

This Android app works **together with a Node.js server** that acts as a WebSocket relay and file uploader.  
The server is hosted on Render and provides a web dashboard to control your phone from anywhere.

🔗 **Server Repository (Phone Relay):**  
[https://github.com/mayankrises/phone-relay](https://github.com/mayankrises/phone-relay)

The Android app connects to that server via WebSocket, so you don't need to worry about port forwarding or dynamic IPs – the relay handles everything.

---

## Screenshots

### Home Screen – Initializing
![Home Screen Initializing](screenshots/home_screen_initializing.png)

### Service Started
![Service Started](screenshots/service_started.png)

### Service Stopped
![Service Stopped](screenshots/service_stopped.png)

---

## What It Does

Here's what the app can do:

- Control an Android device remotely through a web dashboard
- Access the device's camera and stream video
- Record audio from the microphone
- Track GPS location in real‑time
- Start/stop the service with a simple button
- Works over the internet via WebSocket (no port forwarding needed)
- Shows live connection status and device info

The web dashboard is pretty straightforward – I kept it simple so anyone can use it for testing.

---

## Tech Stack

I wrote this in **Kotlin** because it's what I'm most comfortable with for Android development. Here's what I used:

**Framework & Tools:**
- Android Studio
- Minimum Android version: 7.0 (API 24)
- Target: Android 14 (API 34)
- Java 8 compatibility

**Key Libraries:**
- Ktor for the local HTTP server (camera/photo/video endpoints)
- CameraX for camera access (way better than the old Camera2 API)
- Kotlin Coroutines for handling async operations
- Google Play Services for location tracking
- OkHttp for WebSocket communication with the Relay server
- Material Design components for the UI

Full dependency list:
```
androidx.core:core-ktx:1.12.0
androidx.appcompat:appcompat:1.6.1
com.google.android.material:material:1.10.0
androidx.constraintlayout:constraintlayout:2.1.4
androidx.lifecycle:lifecycle-runtime-ktx:2.6.2
androidx.lifecycle:lifecycle-service:2.6.2
androidx.camera:camera-core:1.3.0
androidx.camera:camera-camera2:1.3.0
androidx.camera:camera-lifecycle:1.3.0
androidx.camera:camera-video:1.3.0
io.ktor:ktor-server-core:2.3.6
io.ktor:ktor-server-netty:2.3.6
io.ktor:ktor-server-auth:2.3.6
io.ktor:ktor-http:2.3.6
org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3
org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3
com.google.android.gms:play-services-location:21.0.1
com.squareup.okhttp3:okhttp:4.12.0
```

---

## How to Set It Up

**What you'll need:**
- Android Studio (I'm using Hedgehog 2023.1.1 but newer versions should work)
- An Android device running 7.0 or higher, or an emulator
- Basic knowledge of Android development

**Getting it running:**

1. Clone the repo:
```bash
git clone https://github.com/mayankrises/android-remote-access-tool.git
```

2. Open it in Android Studio and let Gradle do its thing (grab some coffee, this takes a minute)

3. Connect your phone or start an emulator

4. Hit Run (or Shift + F10 if you're into shortcuts)

5. Open the app and tap "Start Service"

---

## How to Actually Use It

### With the Phone Relay Server (Recommended)

1. **Deploy the server** using the instructions in the [Phone Relay repository](https://github.com/mayankrises/phone-relay).  
   The server will give you a public URL (e.g., `https://phone-relay-xxxx.onrender.com`).

2. **Open the app** on your phone and tap **"Start Service"**.

3. **Find your Device ID**:  
   The app registers with the server using a unique Device ID (default is `My_Phone_1` in the code).  
   To find the exact ID:
    - Go to your server's **Render Dashboard** → Logs.
    - Look for a line like: `📱 Phone (YOUR_DEVICE_ID) connected!`
    - Copy that ID.

4. **Open the dashboard URL** in your browser and log in with the password you set.

5. **Paste the Device ID** into the "Device ID" field on the dashboard.

6. **Send commands** – see the [command reference in the server repo](https://github.com/mayankrises/phone-relay#-command-reference--expected-responses) for all options.

### Local Network (Fallback – Direct HTTP)

If you want to test the local Ktor server directly (without the Relay), you can still use the old method:

1. Make sure your phone and computer are on the same WiFi.
2. Start the server in the app.
3. Open a browser and go to `http://[your-phone-ip]:8080`.
4. You'll see the control panel (but note that the Relay dashboard is more feature‑complete).

To find your phone's IP: Settings → WiFi → tap your network → look for IP address.

---

## Legal Stuff (Please Read)

I made this to learn about Android security and help others understand these vulnerabilities. **You can only use this on devices you own or have explicit permission to test.**

Using this on someone else's device without permission is illegal pretty much everywhere. Don't do it. I'm not responsible if you do something stupid with this code.

Legit uses:
- Testing your own devices
- Security research with proper authorization
- Educational demos in a controlled environment
- Penetration testing with written permission

Not okay:
- Spying on anyone
- Unauthorized access to devices
- Anything that violates privacy laws
- Being a creep

---

## What I Learned

This project taught me a ton:

- How to build a proper web server in Android (Ktor is awesome)
- Working with CameraX instead of the old camera APIs
- Kotlin coroutines for handling multiple things at once
- Android's permission system and how to work with runtime permissions
- Network programming and dealing with different connection types
- WebSocket communication and how to integrate with a cloud relay
- Why security matters and how easy it is to exploit poor security practices

The biggest takeaway? Android's permission model is pretty good, but users need to actually pay attention to what permissions they grant. Most people just tap "Allow" without thinking.

---

## Future Plans

If I get time, I want to add:
- Proper encryption for all the data transmission
- Two‑factor auth for accessing the server
- Screen recording/screenshots
- File transfer capabilities
- A dark mode (because why not)
- Support for controlling multiple devices

---

## About Me

I'm Mayank Sharma, currently learning about cybersecurity and Android development. You can find me:
- GitHub: [@mayankrises](https://github.com/mayankrises)
- LinkedIn: [mayank-sharma](https://www.linkedin.com/in/mayank-sharma-333188305/)
- Email: checkmatechess93@gmail.com

Feel free to reach out if you have questions or want to discuss security stuff!

---

## License

MIT License – basically you can use this code however you want, just don't blame me if something breaks. See the LICENSE file for the legal details.

---

## Thanks

Big thanks to the teams behind Ktor, CameraX, OkHttp, and the entire Kotlin community. Also shoutout to all the security researchers who share their knowledge – I learned a lot from you all.

---

If you found this helpful or interesting, give it a star! And remember – use your powers for good, not evil 🔐