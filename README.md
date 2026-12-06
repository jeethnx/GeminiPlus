# Gemini+

Honestly, I find the Gemini website (`gemini.google.com`) better than the official Play Store app, so I vibecoded an Android app just for the web version — and yeah, here it is.

## What's Inside

- **Full Gemini Web Experience**: Wraps `https://gemini.google.com/app` in a clean, edge-to-edge Android WebView with no clunky browser chrome.
- **Custom Gemini+ Icon**: Uses the 4-color Gemini spark paired with a thick, bold, pill-shaped white **`+`** tucked underneath the blue tip (including Android 13+ monochrome themed icon support).
- **Choreographed Boot Animation**: Animated 4-color Gemini spark bloom, pill-shaped **`+`** pop-in, `Gemini+` wordmark reveal, and glowing energy ribbon while the page loads.
- **Works Like a Real App**:
  - Persistent cookies and Google Sign-In support.
  - File & photo uploads (including optional camera capture) and microphone/camera permissions for voice and visual input.
  - Authenticated file/image downloads via Android `DownloadManager`.
  - System back navigation within WebView history, plus configuration-change preservation so rotating your phone doesn't wipe your chat.
  - External links open in your default browser while keeping Gemini and Google account flows in-app.
  - Offline/error retry screen and automatic light/dark theme matching.

## Building

Open the project in Android Studio and run the `:app` configuration, or build from the command line:

```bash
./gradlew :app:assembleDebug
```
