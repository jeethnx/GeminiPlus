package com.android.gemini

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.provider.MediaStore
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.ViewGroup
import android.view.Window
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.Insets as AndroidInsets
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.android.gemini.ui.theme.GeminiTheme
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.roundToInt

private data class LiveEdgeFrames(
    val topStrip: ImageBitmap? = null,
    val bottomStrip: ImageBitmap? = null,
    val topColor: Color? = null,
    val bottomColor: Color? = null,
    val leftColor: Color? = null,
    val rightColor: Color? = null,
)

@Composable
fun GeminiWebScreen(
    modifier: Modifier = Modifier,
    initialUrl: String = GeminiUrlPolicy.GEMINI_HOME_URL,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val windowContainerSize = LocalWindowInfo.current.containerSize
    val fallbackSurfaceColor = MaterialTheme.colorScheme.background

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val webViewStateBundle = rememberSaveable { Bundle() }
    var canGoBack by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var hasCommittedFirstPage by rememberSaveable { mutableStateOf(false) }
    var bootIntroFinished by rememberSaveable { mutableStateOf(false) }
    var errorDescription by remember { mutableStateOf<String?>(null) }
    var liveFrames by remember { mutableStateOf(LiveEdgeFrames()) }

    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingWebPermissionRequest by remember { mutableStateOf<PermissionRequest?>(null) }

    val showBootAnimation = (!hasCommittedFirstPage || !bootIntroFinished) &&
        errorDescription == null

    val edgeSampler = remember(context) {
        EdgeFrameSampler(
            windowProvider = { context.findActivity()?.window },
            onSampled = { topBmp, bottomBmp, topAvg, bottomAvg, leftEdge, rightEdge ->
                liveFrames = liveFrames.copy(
                    topStrip = topBmp ?: liveFrames.topStrip,
                    bottomStrip = bottomBmp ?: liveFrames.bottomStrip,
                    topColor = topAvg ?: liveFrames.topColor,
                    bottomColor = bottomAvg ?: liveFrames.bottomColor,
                    leftColor = leftEdge ?: liveFrames.leftColor,
                    rightColor = rightEdge ?: liveFrames.rightColor,
                )
            },
        )
    }

    // Measure system bar & cutout frame sizes so our live edge strips fill the exact upper
    // (status bar + cutout) and lower (gesture nav bar / foldable Taskbar / cutout) frames
    // seamlessly around the WebView across phones, foldables, tablets, and multi-window.
    val topInsetPx = WindowInsets.statusBars.union(WindowInsets.displayCutout).getTop(density)
    val navBottomPx = WindowInsets.navigationBars.union(WindowInsets.displayCutout).getBottom(density)
    val sideInsets = WindowInsets.displayCutout.union(WindowInsets.navigationBars)
    val leftInsetPx = sideInsets.getLeft(density, layoutDirection)
    val rightInsetPx = sideInsets.getRight(density, layoutDirection)

    val topFrameDp = with(density) { topInsetPx.toDp() }
    val bottomFrameDp = with(density) { navBottomPx.toDp() }
    val leftFrameDp = with(density) { leftInsetPx.toDp() }
    val rightFrameDp = with(density) { rightInsetPx.toDp() }

    val topFallbackColor = liveFrames.topColor ?: fallbackSurfaceColor
    val bottomFallbackColor = liveFrames.bottomColor ?: topFallbackColor
    var lastAppliedWebViewBgArgb by remember { mutableIntStateOf(topFallbackColor.toArgb()) }

    // Sample the rendered WebView edge pixels right after the boot animation finishes
    // revealing the page, and whenever the screen system bar/cutout insets or posture change
    // (e.g. rotation, folding/unfolding, or multi-window resize).
    LaunchedEffect(
        showBootAnimation,
        errorDescription,
        topInsetPx,
        navBottomPx,
        leftInsetPx,
        rightInsetPx,
        windowContainerSize,
    ) {
        edgeSampler.enabled = !showBootAnimation && errorDescription == null
        if (!showBootAnimation && errorDescription == null) {
            webViewRef?.let { wv ->
                delay(40)
                edgeSampler.requestSample(wv, force = true)
                delay(240)
                edgeSampler.requestSample(wv, force = true)
                delay(420)
                edgeSampler.requestSample(wv, force = true)
            }
        }
    }

    // Auto-adapt status bar and navigation bar icon colors independently to match the
    // exact live luminance of the upper and lower frames on every screen state.
    val lightStatusIcons = if (showBootAnimation) {
        false
    } else {
        topFallbackColor.luminance() > 0.5f
    }
    val lightNavIcons = if (showBootAnimation) {
        false
    } else {
        bottomFallbackColor.luminance() > 0.5f
    }
    LaunchedEffect(lightStatusIcons, lightNavIcons) {
        val window = context.findActivity()?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = lightStatusIcons
            isAppearanceLightNavigationBars = lightNavIcons
        }
    }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        val cameraUri = pendingCameraUri
        pendingCameraUri = null

        if (callback == null) return@rememberLauncherForActivityResult

        val uris = extractChooserUris(result.resultCode, result.data, cameraUri)
        callback.onReceiveValue(uris)
    }

    val webPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val request = pendingWebPermissionRequest
        pendingWebPermissionRequest = null
        if (request == null) return@rememberLauncherForActivityResult

        val grantedResources = request.resources.filter { resource ->
            when (resource) {
                PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                    grants[Manifest.permission.RECORD_AUDIO] == true
                PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                    grants[Manifest.permission.CAMERA] == true
                else -> false
            }
        }
        if (grantedResources.isNotEmpty()) {
            request.grant(grantedResources.toTypedArray())
        } else {
            request.deny()
        }
    }

    // Gesture back & system back navigate through Gemini's WebView & SPA history
    // when available, and hand off to predictive back-to-home at the root page.
    BackHandler(enabled = canGoBack) {
        val wv = webViewRef ?: return@BackHandler
        if (wv.canGoBack()) {
            wv.goBack()
            canGoBack = wv.canGoBack()
            wv.postDelayed({
                canGoBack = wv.canGoBack()
                edgeSampler.requestBurst(wv)
            }, 150)
        } else {
            canGoBack = false
        }
    }

    DisposableEffect(lifecycleOwner, webViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            val wv = webViewRef ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    wv.onResume()
                    edgeSampler.requestBurst(wv)
                }
                Lifecycle.Event.ON_PAUSE -> {
                    wv.onPause()
                    CookieManager.getInstance().flush()
                }
                Lifecycle.Event.ON_STOP -> {
                    webViewStateBundle.clear()
                    wv.saveState(webViewStateBundle)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            edgeSampler.release()
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            pendingWebPermissionRequest?.deny()
            pendingWebPermissionRequest = null
            CookieManager.getInstance().flush()
            webViewRef?.apply {
                webViewStateBundle.clear()
                saveState(webViewStateBundle)
                removeJavascriptInterface(JS_BRIDGE_NAME)
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(topFallbackColor)
    ) {
        // Upper frame (status bar & camera cutout): mirrors the exact live top pixel row
        // of the WebView (including horizontal splits like the open sidebar or gradients).
        if (topFrameDp > 0.dp) {
            EdgeStripFrame(
                strip = liveFrames.topStrip,
                fallbackColor = topFallbackColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(topFrameDp)
                    .align(Alignment.TopCenter),
            )
        }

        // Lower frame (gesture navigation bar): mirrors the exact live bottom pixel row
        // of the WebView (including bottom blue glows, bottom sheets, and open sidebar splits).
        if (bottomFrameDp > 0.dp) {
            EdgeStripFrame(
                strip = liveFrames.bottomStrip,
                fallbackColor = bottomFallbackColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(bottomFrameDp)
                    .align(Alignment.BottomCenter),
            )
        }

        // Side cutout frames in landscape mode
        if (leftFrameDp > 0.dp) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(leftFrameDp)
                    .align(Alignment.CenterStart)
                    .background(liveFrames.leftColor ?: topFallbackColor)
            )
        }
        if (rightFrameDp > 0.dp) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(rightFrameDp)
                    .align(Alignment.CenterEnd)
                    .background(liveFrames.rightColor ?: topFallbackColor)
            )
        }

        // Keep WebView safely framed inside systemBars, displayCutout, and ime so the
        // prompt bar sits above the keyboard, while zeroing those handled insets on the
        // WebView itself to avoid double-padding or layout-resize focus loops.
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            factory = { ctx ->
                createConfiguredWebView(
                    context = ctx,
                    initialUrl = initialUrl,
                    savedState = webViewStateBundle.takeIf { !it.isEmpty },
                    backgroundColorArgb = topFallbackColor.toArgb(),
                    edgeSampler = edgeSampler,
                    onOpenInExternalBrowser = {
                        openInBrowser(ctx, GeminiUrlPolicy.GEMINI_HOME_URL)
                    },
                    onProgressChanged = { progress ->
                        loadProgress = progress
                        if (progress >= 65) {
                            hasCommittedFirstPage = true
                        }
                    },
                    onPageStarted = {
                        errorDescription = null
                    },
                    onPageCommitVisible = { viewInstance ->
                        hasCommittedFirstPage = true
                        edgeSampler.requestBurst(viewInstance)
                    },
                    onPageFinished = { viewInstance ->
                        canGoBack = viewInstance.canGoBack()
                        hasCommittedFirstPage = true
                        edgeSampler.requestBurst(viewInstance)
                    },
                    onNavigationStateChanged = { backAvailable ->
                        canGoBack = backAvailable
                    },
                    onJsEdgeColorsChanged = { topColor, bottomColor ->
                        // Use JS-reported colors as instant fallback before/between GPU samples
                        if (liveFrames.topStrip == null) {
                            liveFrames = liveFrames.copy(
                                topColor = topColor,
                                bottomColor = bottomColor,
                                leftColor = topColor,
                                rightColor = topColor,
                            )
                        }
                    },
                    onVisualStateChanged = { viewInstance ->
                        edgeSampler.requestBurst(viewInstance)
                    },
                    onMainFrameError = { description ->
                        hasCommittedFirstPage = true
                        errorDescription = description
                    },
                    onShowFileChooser = { callback, params ->
                        pendingFileCallback?.onReceiveValue(null)
                        pendingFileCallback = callback

                        val (chooserIntent, cameraOutputUri) = buildFileChooserIntent(ctx, params)
                        pendingCameraUri = cameraOutputUri
                        try {
                            fileChooserLauncher.launch(chooserIntent)
                            true
                        } catch (_: ActivityNotFoundException) {
                            pendingFileCallback?.onReceiveValue(null)
                            pendingFileCallback = null
                            pendingCameraUri = null
                            false
                        }
                    },
                    onWebPermissionRequest = { request ->
                        val requiredPermissions = request.resources.mapNotNull { resource ->
                            when (resource) {
                                PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                                    Manifest.permission.RECORD_AUDIO
                                PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                                    Manifest.permission.CAMERA
                                else -> null
                            }
                        }.distinct()

                        if (requiredPermissions.isEmpty()) {
                            request.deny()
                        } else {
                            val allGranted = requiredPermissions.all { permission ->
                                ContextCompat.checkSelfPermission(ctx, permission) ==
                                    PackageManager.PERMISSION_GRANTED
                            }
                            if (allGranted) {
                                request.grant(request.resources)
                            } else {
                                pendingWebPermissionRequest?.deny()
                                pendingWebPermissionRequest = request
                                webPermissionLauncher.launch(requiredPermissions.toTypedArray())
                            }
                        }
                    },
                ).also { created ->
                    webViewRef = created
                }
            },
            update = { webView ->
                val bgArgb = topFallbackColor.toArgb()
                if (lastAppliedWebViewBgArgb != bgArgb) {
                    lastAppliedWebViewBgArgb = bgArgb
                    webView.setBackgroundColor(bgArgb)
                }
                val backAvailable = webView.canGoBack()
                if (canGoBack != backAvailable) {
                    canGoBack = backAvailable
                }
            },
        )

        if (!showBootAnimation && loadProgress in 1..99 && errorDescription == null) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                    .height(2.dp)
                    .align(Alignment.TopCenter),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.Transparent,
            )
        }

        AnimatedVisibility(
            visible = showBootAnimation,
            enter = fadeIn(animationSpec = tween(durationMillis = 150)),
            exit = fadeOut(animationSpec = tween(durationMillis = 380)) +
                scaleOut(targetScale = 1.08f, animationSpec = tween(durationMillis = 380)),
            modifier = Modifier.fillMaxSize(),
        ) {
            GeminiBootAnimation(
                onIntroFinished = { bootIntroFinished = true },
            )
        }

        if (errorDescription != null) {
            GeminiErrorOverlay(
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                onRetry = {
                    errorDescription = null
                    webViewRef?.let { wv ->
                        if (wv.url.isNullOrBlank() || wv.url == "about:blank") {
                            wv.loadUrl(initialUrl)
                        } else {
                            wv.reload()
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun EdgeStripFrame(
    strip: ImageBitmap?,
    fallbackColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        drawRect(color = fallbackColor)
        if (strip != null && size.width >= 1f && size.height >= 1f) {
            drawImage(
                image = strip,
                dstSize = IntSize(
                    width = size.width.roundToInt().coerceAtLeast(1),
                    height = size.height.roundToInt().coerceAtLeast(1),
                ),
                filterQuality = FilterQuality.Low,
            )
        }
    }
}

private class EdgeFrameSampler(
    private val windowProvider: () -> Window?,
    private val onSampled: (
        topStrip: ImageBitmap?,
        bottomStrip: ImageBitmap?,
        topAvg: Color?,
        bottomAvg: Color?,
        leftEdge: Color?,
        rightEdge: Color?,
    ) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val copyThread = HandlerThread("GeminiEdgeSampler").apply { start() }
    private val copyHandler = Handler(copyThread.looper)

    @Volatile
    var enabled: Boolean = false

    @Volatile
    private var released: Boolean = false

    private var lastSampleElapsedMs: Long = 0L
    private val pendingBurstRunnables = mutableListOf<Runnable>()

    fun requestBurst(webView: WebView) {
        if (released || !enabled) return
        clearPendingBursts()
        requestSample(webView, force = false)
        val delays = longArrayOf(90L, 220L, 420L, 700L)
        for (delayMs in delays) {
            val task = Runnable { requestSample(webView, force = true) }
            pendingBurstRunnables.add(task)
            mainHandler.postDelayed(task, delayMs)
        }
    }

    fun requestSample(webView: WebView, force: Boolean) {
        if (released || !enabled) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastSampleElapsedMs < 55L) return
        lastSampleElapsedMs = now

        val window = windowProvider() ?: return
        val decor = window.decorView
        if (!webView.isAttachedToWindow || webView.width < 16 || webView.height < 16) return
        if (decor.width <= 0 || decor.height <= 0) return

        val loc = IntArray(2)
        webView.getLocationInWindow(loc)
        val left = loc[0].coerceIn(0, decor.width - 1)
        val right = (loc[0] + webView.width).coerceIn(left + 1, decor.width)
        val topY = (loc[1] + 2).coerceIn(0, decor.height - 2)
        val bottomY = (loc[1] + webView.height - 3).coerceIn(0, decor.height - 2)

        val topRect = Rect(left, topY, right, topY + 1)
        val bottomRect = Rect(left, bottomY, right, bottomY + 1)
        if (topRect.isEmpty || bottomRect.isEmpty) return

        val topBitmap = Bitmap.createBitmap(SAMPLE_WIDTH, 1, Bitmap.Config.ARGB_8888)
        val bottomBitmap = Bitmap.createBitmap(SAMPLE_WIDTH, 1, Bitmap.Config.ARGB_8888)

        var topDone = false
        var bottomDone = false
        var topSuccess = false
        var bottomSuccess = false

        fun finishIfReady() {
            if (!topDone || !bottomDone || released) return
            val topImg = if (topSuccess) topBitmap.asImageBitmap() else null
            val bottomImg = if (bottomSuccess) bottomBitmap.asImageBitmap() else null
            val topAvg = if (topSuccess) computeAverageColor(topBitmap) else null
            val bottomAvg = if (bottomSuccess) computeAverageColor(bottomBitmap) else null
            val leftEdge = if (topSuccess) Color(topBitmap.getPixel(0, 0)) else null
            val rightEdge = if (topSuccess) Color(topBitmap.getPixel(SAMPLE_WIDTH - 1, 0)) else null

            if (topImg != null || bottomImg != null) {
                mainHandler.post {
                    if (!released && enabled) {
                        onSampled(topImg, bottomImg, topAvg, bottomAvg, leftEdge, rightEdge)
                    }
                }
            }
        }

        try {
            PixelCopy.request(
                window,
                topRect,
                topBitmap,
                { result ->
                    topSuccess = result == PixelCopy.SUCCESS
                    topDone = true
                    finishIfReady()
                },
                copyHandler,
            )
            PixelCopy.request(
                window,
                bottomRect,
                bottomBitmap,
                { result ->
                    bottomSuccess = result == PixelCopy.SUCCESS
                    bottomDone = true
                    finishIfReady()
                },
                copyHandler,
            )
        } catch (_: Exception) {
            // Window surface may not be ready yet during activity transitions.
        }
    }

    private fun computeAverageColor(strip: Bitmap): Color {
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        val count = strip.width
        for (x in 0 until count) {
            val pixel = strip.getPixel(x, 0)
            rSum += android.graphics.Color.red(pixel)
            gSum += android.graphics.Color.green(pixel)
            bSum += android.graphics.Color.blue(pixel)
        }
        return Color(
            red = (rSum / count).toInt().coerceIn(0, 255) / 255f,
            green = (gSum / count).toInt().coerceIn(0, 255) / 255f,
            blue = (bSum / count).toInt().coerceIn(0, 255) / 255f,
            alpha = 1f,
        )
    }

    private fun clearPendingBursts() {
        for (task in pendingBurstRunnables) {
            mainHandler.removeCallbacks(task)
        }
        pendingBurstRunnables.clear()
    }

    fun release() {
        released = true
        enabled = false
        clearPendingBursts()
        copyThread.quitSafely()
    }

    companion object {
        private const val SAMPLE_WIDTH = 128
    }
}

private const val JS_BRIDGE_NAME = "GeminiPlusBridge"

private class GeminiPlusJsBridge(
    private val webViewProvider: () -> WebView?,
    private val onEdgeColorsChanged: (Color, Color) -> Unit,
    private val onVisualStateChanged: (WebView) -> Unit,
    private val onHistoryChanged: (Boolean) -> Unit,
    private val onOpenInExternalBrowser: () -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onEdgeColorsChanged(
        topR: Int,
        topG: Int,
        topB: Int,
        bottomR: Int,
        bottomG: Int,
        bottomB: Int,
    ) {
        val topColor = Color(
            red = topR.coerceIn(0, 255) / 255f,
            green = topG.coerceIn(0, 255) / 255f,
            blue = topB.coerceIn(0, 255) / 255f,
            alpha = 1f,
        )
        val bottomColor = Color(
            red = bottomR.coerceIn(0, 255) / 255f,
            green = bottomG.coerceIn(0, 255) / 255f,
            blue = bottomB.coerceIn(0, 255) / 255f,
            alpha = 1f,
        )
        mainHandler.post {
            onEdgeColorsChanged(topColor, bottomColor)
        }
    }

    @JavascriptInterface
    fun onVisualStateChanged() {
        mainHandler.post {
            webViewProvider()?.let { wv -> onVisualStateChanged(wv) }
        }
    }

    @JavascriptInterface
    fun onHistoryChanged() {
        mainHandler.post {
            val wv = webViewProvider()
            onHistoryChanged(wv?.canGoBack() == true)
            if (wv != null) onVisualStateChanged(wv)
        }
    }

    @JavascriptInterface
    fun reloadPage() {
        mainHandler.post {
            webViewProvider()?.reload()
        }
    }

    @Suppress("unused")
    @JavascriptInterface
    fun openInExternalBrowser() {
        mainHandler.post {
            onOpenInExternalBrowser()
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
private fun createConfiguredWebView(
    context: Context,
    initialUrl: String,
    savedState: Bundle?,
    backgroundColorArgb: Int,
    edgeSampler: EdgeFrameSampler,
    onOpenInExternalBrowser: () -> Unit,
    onProgressChanged: (Int) -> Unit,
    onPageStarted: (String?) -> Unit,
    onPageCommitVisible: (WebView) -> Unit,
    onPageFinished: (WebView) -> Unit,
    onNavigationStateChanged: (Boolean) -> Unit,
    onJsEdgeColorsChanged: (Color, Color) -> Unit,
    onVisualStateChanged: (WebView) -> Unit,
    onMainFrameError: (String) -> Unit,
    onShowFileChooser: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams?) -> Boolean,
    onWebPermissionRequest: (PermissionRequest) -> Unit,
): WebView {
    return WebView(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        setBackgroundColor(backgroundColorArgb)
        isVerticalScrollBarEnabled = true
        isHorizontalScrollBarEnabled = false
        overScrollMode = WebView.OVER_SCROLL_NEVER

        // Zero insets already applied by the Compose container (systemBars, displayCutout, ime)
        // so WebView never double-pads or triggers competing visual-viewport shrink loops.
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, windowInsets ->
            val handledTypes = WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or
                WindowInsetsCompat.Type.ime()
            WindowInsetsCompat.Builder(windowInsets)
                .setInsets(handledTypes, AndroidInsets.NONE)
                .build()
        }

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(this, true)

        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            allowFileAccess = false
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = false
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            userAgentString = GeminiUrlPolicy.sanitizeUserAgent(
                WebSettings.getDefaultUserAgent(context)
            )
        }

        // Non-consuming touch listener keeps upper/lower frames synced smoothly during
        // sidebar drags, taps, bottom sheet slides, and scrolling.
        setOnTouchListener { view, event ->
            val wv = view as WebView
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> edgeSampler.requestSample(wv, force = false)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> edgeSampler.requestBurst(wv)
            }
            false
        }

        val bridge = GeminiPlusJsBridge(
            webViewProvider = { this },
            onEdgeColorsChanged = onJsEdgeColorsChanged,
            onVisualStateChanged = onVisualStateChanged,
            onHistoryChanged = onNavigationStateChanged,
            onOpenInExternalBrowser = onOpenInExternalBrowser,
        )
        addJavascriptInterface(bridge, JS_BRIDGE_NAME)

        setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            handleDownload(context, url, userAgent, contentDisposition, mimeType)
        }

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val url = request.url?.toString() ?: return false
                return routeUrl(context, view, url)
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                onNavigationStateChanged(view.canGoBack())
                injectPageScripts(view, url)
                edgeSampler.requestBurst(view)
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                onPageStarted(url)
                onNavigationStateChanged(view.canGoBack())
            }

            override fun onPageCommitVisible(view: WebView, url: String?) {
                onPageCommitVisible(view)
                injectPageScripts(view, url)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                injectPageScripts(view, url)
                onPageFinished(view)
                CookieManager.getInstance().flush()
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
            ) {
                if (request.isForMainFrame && error.errorCode != ERROR_UNSUPPORTED_SCHEME) {
                    onMainFrameError(error.description?.toString().orEmpty())
                }
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                onProgressChanged(newProgress)
            }

            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams?,
            ): Boolean {
                return onShowFileChooser(filePathCallback, fileChooserParams)
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                onWebPermissionRequest(request)
            }

            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?,
            ): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val tempWebView = WebView(view.context).apply {
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            popupView: WebView,
                            request: WebResourceRequest,
                        ): Boolean {
                            val targetUrl = request.url?.toString()
                            if (!targetUrl.isNullOrBlank()) {
                                routeInAppOrSuppress(context, view, targetUrl)
                            }
                            popupView.destroy()
                            return true
                        }
                    }
                }
                transport.webView = tempWebView
                resultMsg.sendToTarget()
                return true
            }
        }

        val restored = savedState?.let { restoreState(it) }
        if (restored == null) {
            loadUrl(initialUrl)
        }
    }
}

private fun injectPageScripts(webView: WebView, url: String?) {
    webView.evaluateJavascript(GeminiWebScripts.CORE_SYNC_SCRIPT, null)
    if (GeminiUrlPolicy.isGeminiPage(url)) {
        webView.evaluateJavascript(GeminiWebScripts.SUPPRESS_APP_UPSELLS_SCRIPT, null)
        webView.evaluateJavascript(GeminiWebScripts.GEMINI_PLUS_UI_ENHANCEMENTS_SCRIPT, null)
    }
}

private fun routeUrl(context: Context, webView: WebView, url: String): Boolean {
    if (GeminiUrlPolicy.isAppDownloadUrl(url)) {
        GeminiUrlPolicy.extractSafeFallbackUrl(url)?.let { fallback ->
            webView.loadUrl(fallback)
        }
        return true
    }
    if (GeminiUrlPolicy.shouldKeepInApp(url)) {
        return false
    }
    if (url.startsWith("intent://", ignoreCase = true)) {
        GeminiUrlPolicy.extractSafeFallbackUrl(url)?.let { fallback ->
            webView.loadUrl(fallback)
        }
        return true
    }
    openNativeScheme(context, url)
    return true
}

private fun routeInAppOrSuppress(context: Context, mainWebView: WebView, url: String) {
    if (GeminiUrlPolicy.isAppDownloadUrl(url)) {
        GeminiUrlPolicy.extractSafeFallbackUrl(url)?.let { fallback ->
            mainWebView.loadUrl(fallback)
        }
        return
    }
    if (GeminiUrlPolicy.shouldKeepInApp(url)) {
        mainWebView.loadUrl(url)
        return
    }
    if (url.startsWith("intent://", ignoreCase = true)) {
        GeminiUrlPolicy.extractSafeFallbackUrl(url)?.let { fallback ->
            mainWebView.loadUrl(fallback)
        }
        return
    }
    openNativeScheme(context, url)
}

private fun openInBrowser(context: Context, url: String) {
    val pm = context.packageManager
    val browserProbe = Intent(Intent.ACTION_VIEW, "https://example.com".toUri()).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
    }
    val defaultBrowserPkg = pm.resolveActivity(browserProbe, PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo
        ?.packageName
        ?.takeIf { pkg ->
            pkg != "android" &&
                pkg != context.packageName &&
                pkg != "com.google.android.googlequicksearchbox" &&
                pkg != "com.google.android.apps.bard"
        }

    val targetIntent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (defaultBrowserPkg != null) {
            setPackage(defaultBrowserPkg)
        }
    }

    if (defaultBrowserPkg != null) {
        try {
            context.startActivity(targetIntent)
            return
        } catch (_: ActivityNotFoundException) {
            targetIntent.setPackage(null)
        }
    }

    val browserPackages = pm.queryIntentActivities(browserProbe, PackageManager.MATCH_DEFAULT_ONLY)
        .mapNotNull { it.activityInfo?.packageName }
        .distinct()
        .filter { pkg ->
            pkg != "android" &&
                pkg != context.packageName &&
                pkg != "com.google.android.googlequicksearchbox" &&
                pkg != "com.google.android.apps.bard"
        }

    for (pkg in browserPackages) {
        try {
            context.startActivity(
                Intent(targetIntent).apply { setPackage(pkg) },
            )
            return
        } catch (_: ActivityNotFoundException) {
            // Try next browser candidate
        }
    }

    openNativeScheme(context, url)
}

private fun openNativeScheme(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_browser_found, Toast.LENGTH_SHORT).show()
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun handleDownload(
    context: Context,
    url: String,
    userAgent: String,
    contentDisposition: String?,
    mimeType: String?,
) {
    if (!url.startsWith("http://", ignoreCase = true) &&
        !url.startsWith("https://", ignoreCase = true)
    ) {
        Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
        val request = DownloadManager.Request(url.toUri()).apply {
            setMimeType(mimeType)
            val cookies = CookieManager.getInstance().getCookie(url)
            if (!cookies.isNullOrBlank()) {
                addRequestHeader("Cookie", cookies)
            }
            addRequestHeader("User-Agent", userAgent)
            setTitle(fileName)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
        }
        val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        downloadManager.enqueue(request)
        Toast.makeText(
            context,
            context.getString(R.string.download_started, fileName),
            Toast.LENGTH_SHORT,
        ).show()
    } catch (_: Exception) {
        Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show()
    }
}

private fun buildFileChooserIntent(
    context: Context,
    params: WebChromeClient.FileChooserParams?,
): Pair<Intent, Uri?> {
    val acceptTypes = params?.acceptTypes?.filter { it.isNotBlank() }.orEmpty()
    val allowMultiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE

    val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = if (acceptTypes.size == 1 && acceptTypes.first().contains("/")) {
            acceptTypes.first()
        } else {
            "*/*"
        }
        if (acceptTypes.size > 1) {
            putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes.toTypedArray())
        }
        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, allowMultiple)
    }

    val wantsImage = acceptTypes.isEmpty() || acceptTypes.any {
        it.startsWith("image/", ignoreCase = true) || it == "*/*"
    }

    var cameraUri: Uri? = null
    val extraIntents = mutableListOf<Intent>()
    if (wantsImage &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    ) {
        createCameraCaptureUri(context)?.let { uri ->
            cameraUri = uri
            val captureIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            extraIntents.add(captureIntent)
        }
    }

    val chooser = Intent.createChooser(
        contentIntent,
        context.getString(R.string.choose_file),
    ).apply {
        if (extraIntents.isNotEmpty()) {
            putExtra(Intent.EXTRA_INITIAL_INTENTS, extraIntents.toTypedArray())
        }
    }
    return chooser to cameraUri
}

private fun createCameraCaptureUri(context: Context): Uri? {
    return runCatching {
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        val photoFile = File.createTempFile("gemini_capture_", ".jpg", dir)
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            photoFile,
        )
    }.getOrNull()
}

private fun extractChooserUris(
    resultCode: Int,
    data: Intent?,
    cameraUri: Uri?,
): Array<Uri>? {
    if (resultCode != Activity.RESULT_OK) return null
    val clipData = data?.clipData
    if (clipData != null && clipData.itemCount > 0) {
        return Array(clipData.itemCount) { index -> clipData.getItemAt(index).uri }
    }
    data?.data?.let { singleUri ->
        return arrayOf(singleUri)
    }
    if (cameraUri != null) {
        return arrayOf(cameraUri)
    }
    return null
}

@Composable
private fun GeminiErrorOverlay(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_gemini_plus_mark),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(20.dp)),
            )
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.offline_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.offline_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onRetry) {
                Text(text = stringResource(R.string.retry))
            }
        }
    }
}

@Preview(name = "Phone", device = Devices.PHONE, showBackground = true)
@Preview(name = "Foldable", device = Devices.FOLDABLE, showBackground = true)
@Preview(name = "Tablet", device = Devices.TABLET, showBackground = true)
@Composable
private fun GeminiErrorOverlayPreview() {
    GeminiTheme(darkTheme = true) {
        GeminiErrorOverlay(onRetry = {})
    }
}
