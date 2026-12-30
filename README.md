# Wizzizizy

**Wizzizizy v1.0** is a local-network Android walkie-talkie. Hold the talk button to send live voice to another Wizzizizy device on the same Wi-Fi network.

## v1 features

- Automatic discovery of other Wizzizizy devices on the local Wi-Fi.
- Select a nearby radio by its device name.
- Push-to-talk: audio is captured only while the talk button is held.
- Live, direct UDP voice streaming between phones.
- Custom radio name and a simple dark, touch-friendly interface.
- No account, cloud server, or internet service required for voice traffic.

## Build

The repository includes a GitHub Actions workflow at `.github/workflows/android.yml`.

1. Open the **Actions** tab in this repository.
2. Select **Build Wizzizizy Android APK**.
3. Open the latest successful run.
4. Download the **Wizzizizy-v1-debug-apk** artifact.
5. Extract the ZIP and install `app-debug.apk` on each Android phone.

You can also run the workflow manually with **Run workflow**. Every push to `main` builds a fresh APK artifact.

### Local build requirements

- JDK 17
- Gradle 8.9
- Android SDK Platform 35

Build command:

```shell
gradle assembleDebug
```

## Using Wizzizizy

1. Install the same APK on both Android phones.
2. Connect both phones to the same Wi-Fi network.
3. Open Wizzizizy on both devices and allow microphone permission.
4. Set a radio name so the other person can identify your phone.
5. Wait for the other radio to appear under **Nearby Radios**, then select it.
6. Press and hold **Hold to Talk** while speaking. Release to stop transmitting.

Keep the app open while talking. The v1 build is designed for foreground use.

## Network notes

Wizzizizy discovers peers using a UDP broadcast on port **39471** and sends voice packets to port **39472**. Both phones must be able to communicate directly on the local network. Some guest Wi-Fi networks, client-isolated access points, VPNs, or router firewall settings block device-to-device traffic. If the devices do not appear, try a normal home Wi-Fi network with client/AP isolation disabled.

Voice packets are sent directly over the local network and are **not encrypted in v1**. Use Wizzizizy only on a trusted Wi-Fi network. The app does not send voice to a cloud service.

## Technical details

- Android native app, Kotlin
- Minimum Android version: Android 8.0 (API 26)
- Compile SDK: 35
- Audio: 16 kHz, mono, PCM16
- LAN discovery: UDP broadcast
- Voice transport: UDP unicast to the selected peer

## Current scope

This is the first working foundation. It supports one selected peer per device at a time. Background listening, multi-person group channels, encryption, and Bluetooth transport are not part of v1.
