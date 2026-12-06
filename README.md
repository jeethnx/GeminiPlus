# Gemini+

Honestly, I find the Gemini website (`gemini.google.com`) better than the official Play Store app, so I vibecoded an Android app just for the web version — and yeah, here it is.

## What's Inside

- **Full Gemini Web Experience**: Wraps `https://gemini.google.com/app` in a clean Android WebView with no clunky browser chrome, keeping all Google Sign-In steps and clicked buttons inside the app.
- **Live Pixel-Matched Immersive Frames**: Automatically mirrors the rendered top and bottom edge strips of the WebView into the status bar and gesture navigation bar frames in real time—adapting to the open sidebar, bottom gradients, modals, and light/dark pages while keeping UI chrome clear of system bars.
- **No App-Install Nags**: Suppresses "Get the Gemini app", "Download app", and "Open in app" banners, buttons, popups, and Play Store redirects.
- **Custom Gemini+ Icon**: Uses the 4-color Gemini spark paired with a thick, bold, pill-shaped white **`+`** tucked underneath the blue tip (including Android 13+ monochrome themed icon support).
- **Choreographed Boot Animation**: Animated 4-color Gemini spark bloom, pill-shaped **`+`** pop-in, `Gemini+` wordmark reveal, and glowing energy ribbon while the page loads.
- **Works Like a Real App**:
  - Persistent cookies and full in-app Google Sign-In flow.
  - File & photo uploads (including optional camera capture) and microphone/camera permissions for voice and visual input.
  - Authenticated file/image downloads via Android `DownloadManager`.
  - Predictive gesture navigation and SPA history back handling, plus configuration-change preservation so rotating your phone doesn't wipe your chat.
  - Offline/error retry screen.

## Building

Open the project in Android Studio and run the `:app` configuration, or build from the command line:

```bash
./gradlew :app:assembleDebug
```
