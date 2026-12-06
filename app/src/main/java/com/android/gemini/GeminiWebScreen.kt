package com.android.gemini

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.os.Message
import android.provider.MediaStore
import android.view.ViewGroup
import android.webkit.CookieManager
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.android.gemini.ui.theme.GeminiTheme
import java.io.File

@Composable
fun GeminiWebScreen(
    modifier: Modifier = Modifier,
    initialUrl: String = GeminiUrlPolicy.GEMINI_HOME_URL,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val surfaceColor = MaterialTheme.colorScheme.background

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var hasCommittedFirstPage by remember { mutableStateOf(false) }
    var bootIntroFinished by remember { mutableStateOf(false) }
    var errorDescription by remember { mutableStateOf<String?>(null) }
    var currentUrl by remember { mutableStateOf(initialUrl) }

    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingWebPermissionRequest by remember { mutableStateOf<PermissionRequest?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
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
        contract = ActivityResultContracts.RequestMultiplePermissions()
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

    BackHandler(enabled = canGoBack) {
        webViewRef?.goBack()
    }

    DisposableEffect(lifecycleOwner, webViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            val wv = webViewRef ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> wv.onResume()
                Lifecycle.Event.ON_PAUSE -> {
                    wv.onPause()
                    CookieManager.getInstance().flush()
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
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            pendingWebPermissionRequest?.deny()
            pendingWebPermissionRequest = null
            CookieManager.getInstance().flush()
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    val showBootAnimation = (!hasCommittedFirstPage || !bootIntroFinished) &&
        errorDescription == null

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(surfaceColor)
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            factory = { ctx ->
                createConfiguredWebView(
                    context = ctx,
                    initialUrl = initialUrl,
                    backgroundColorArgb = surfaceColor.toArgb(),
                    onProgressChanged = { progress ->
                        loadProgress = progress
                        if (progress >= 65) {
                            hasCommittedFirstPage = true
                        }
                    },
                    onPageStarted = { url ->
                        if (url != null) currentUrl = url
                        errorDescription = null
                    },
                    onPageCommitVisible = {
                        hasCommittedFirstPage = true
                    },
                    onPageFinished = { view, url ->
                        if (url != null) currentUrl = url
                        canGoBack = view.canGoBack()
                        hasCommittedFirstPage = true
                    },
                    onNavigationStateChanged = { backAvailable ->
                        canGoBack = backAvailable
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
                webView.setBackgroundColor(surfaceColor.toArgb())
                canGoBack = webView.canGoBack()
            },
        )

        if (!showBootAnimation && loadProgress in 1..99 && errorDescription == null) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .height(2.5.dp)
                    .align(Alignment.TopCenter),
                color = MaterialTheme.colorScheme.primary,
                trackColor = surfaceColor.copy(alpha = 0.25f),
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
                onOpenExternal = {
                    openExternalUrl(context, currentUrl)
                },
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createConfiguredWebView(
    context: Context,
    initialUrl: String,
    backgroundColorArgb: Int,
    onProgressChanged: (Int) -> Unit,
    onPageStarted: (String?) -> Unit,
    onPageCommitVisible: () -> Unit,
    onPageFinished: (WebView, String?) -> Unit,
    onNavigationStateChanged: (Boolean) -> Unit,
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

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                onPageStarted(url)
                onNavigationStateChanged(view.canGoBack())
            }

            override fun onPageCommitVisible(view: WebView, url: String?) {
                onPageCommitVisible()
            }

            override fun onPageFinished(view: WebView, url: String?) {
                onPageFinished(view, url)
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
                                if (GeminiUrlPolicy.shouldKeepInApp(targetUrl)) {
                                    view.loadUrl(targetUrl)
                                } else {
                                    openExternalUrl(context, targetUrl)
                                }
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

        loadUrl(initialUrl)
    }
}

private fun routeUrl(context: Context, webView: WebView, url: String): Boolean {
    if (GeminiUrlPolicy.shouldKeepInApp(url)) {
        return false
    }
    if (url.startsWith("intent://", ignoreCase = true)) {
        return handleIntentScheme(context, webView, url)
    }
    openExternalUrl(context, url)
    return true
}

private fun handleIntentScheme(context: Context, webView: WebView, url: String): Boolean {
    return try {
        val intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            component = null
            selector = null
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            val fallbackUrl = intent.getStringExtra("browser_fallback_url")
            if (!fallbackUrl.isNullOrBlank()) {
                if (GeminiUrlPolicy.shouldKeepInApp(fallbackUrl)) {
                    webView.loadUrl(fallbackUrl)
                } else {
                    openExternalUrl(context, fallbackUrl)
                }
            }
        }
        true
    } catch (_: Exception) {
        true
    }
}

private fun openExternalUrl(context: Context, url: String) {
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
    onOpenExternal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp),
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(onClick = onRetry) {
                    Text(text = stringResource(R.string.retry))
                }
                OutlinedButton(onClick = onOpenExternal) {
                    Text(text = stringResource(R.string.open_in_browser))
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun GeminiErrorOverlayPreview() {
    GeminiTheme(darkTheme = true) {
        GeminiErrorOverlay(onRetry = {}, onOpenExternal = {})
    }
}
