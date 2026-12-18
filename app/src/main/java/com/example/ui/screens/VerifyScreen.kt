package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.util.Size
import android.view.Surface as AndroidSurface
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.doOnAttach
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.core.ImageUtils
import com.example.core.awaitWindowSettled
import com.example.data.model.CameraMode
import com.example.data.model.CaptureFlowState
import com.example.data.model.FlashSetting
import com.example.data.model.RecentLogBanner
import com.example.ui.RosterStats
import com.example.ui.components.UserAccountAvatar
import com.example.ui.theme.LocalStudioColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val CAM_TAG = "VerifyScreen"

@Composable
fun VerifyScreen(
    stats: RosterStats,
    activeSessionTag: String,
    cameraMode: CameraMode,
    useFrontCamera: Boolean,
    flashSetting: FlashSetting,
    showGrid: Boolean,
    lowLightDetected: Boolean,
    captureFlow: CaptureFlowState,
    recentBanner: RecentLogBanner?,
    userPhotoUrl: String?,
    userDisplayName: String?,
    onModeChange: (CameraMode) -> Unit,
    onToggleLens: () -> Unit,
    onCycleFlash: () -> Unit,
    onLowLightChanged: (Boolean) -> Unit,
    onCapturedBitmap: (Bitmap) -> Unit,
    onPickedPhotoUri: (Uri) -> Unit,
    onCancelAnalysis: () -> Unit,
    onOpenSessionSheet: () -> Unit,
    onOpenAccountSheet: () -> Unit,
    onUndoBanner: () -> Unit,
    onViewPerson: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val studio = LocalStudioColors.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var permissionRequested by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var shutterFlashVisible by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }
    var focusTapId by remember { mutableLongStateOf(0L) }

    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    val boundProviderRef = remember { AtomicReference<ProcessCameraProvider?>(null) }
    val lowLightRef = remember { AtomicBoolean(false) }
    val wasStoppedRef = remember { AtomicBoolean(false) }
    var bindGeneration by remember { mutableIntStateOf(0) }
    val cameraExecutorLazy = remember { lazy { Executors.newSingleThreadExecutor() } }

    DisposableEffect(hasCameraPermission) {
        if (!hasCameraPermission) {
            runCatching { boundProviderRef.getAndSet(null)?.unbindAll() }
            imageCapture = null
            boundCamera = null
        }
        onDispose { }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    // Release camera binding on stop so CameraX does not reopen Camera2
                    // synchronously during ON_START while the resume window sync is active.
                    wasStoppedRef.set(true)
                    runCatching { boundProviderRef.getAndSet(null)?.unbindAll() }
                    imageCapture = null
                    boundCamera = null
                }
                Lifecycle.Event.ON_RESUME -> {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.CAMERA,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted != hasCameraPermission) {
                        hasCameraPermission = granted
                    }
                    if (wasStoppedRef.compareAndSet(true, false) && granted && boundCamera == null) {
                        bindGeneration += 1
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { boundProviderRef.getAndSet(null)?.unbindAll() }
            if (cameraExecutorLazy.isInitialized()) {
                cameraExecutorLazy.value.shutdown()
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        permissionRequested = true
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            onPickedPhotoUri(uri)
        }
    }

    // Bind CameraX only after the window is resumed, focused, laid out, and settled,
    // so Camera2/HAL setup never stalls ViewRootImpl's SurfaceSyncGroup window transaction.
    LaunchedEffect(previewView, hasCameraPermission, useFrontCamera, lifecycleOwner, bindGeneration) {
        val view = previewView ?: return@LaunchedEffect
        if (!hasCameraPermission) return@LaunchedEffect
        cameraError = null
        try {
            awaitWindowSettled(view = view, lifecycleOwner = lifecycleOwner, extraSettleMs = 300L)
            if (!isActive || !view.isAttachedToWindow ||
                !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            ) {
                return@LaunchedEffect
            }
            val provider = awaitCameraProvider(context)
            if (!isActive || !view.isAttachedToWindow ||
                !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            ) {
                return@LaunchedEffect
            }
            boundProviderRef.set(provider)

            val preferred = if (useFrontCamera) {
                CameraSelector.DEFAULT_FRONT_CAMERA
            } else {
                CameraSelector.DEFAULT_BACK_CAMERA
            }
            val selector = when {
                provider.hasCamera(preferred) -> preferred
                provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                else -> {
                    cameraError = "No camera hardware was found on this device. Choose a photo from your library instead."
                    return@LaunchedEffect
                }
            }

            val rotation = view.display?.rotation ?: AndroidSurface.ROTATION_0
            val previewResolution = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(960, 720),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                    ),
                )
                .build()
            val captureResolution = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(1280, 960),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                    ),
                )
                .build()
            val analysisResolution = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(320, 240),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                    ),
                )
                .build()

            val preview = Preview.Builder()
                .setResolutionSelector(previewResolution)
                .build()
                .also {
                    it.surfaceProvider = view.surfaceProvider
                }

            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setResolutionSelector(captureResolution)
                .setTargetRotation(rotation)
                .setFlashMode(flashSetting.toCameraXMode())
                .build()

            val executor = cameraExecutorLazy.value
            val lastAnalyzed = AtomicLong(0L)
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(analysisResolution)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { useCase ->
                    useCase.setAnalyzer(executor) { proxy ->
                        try {
                            val now = System.currentTimeMillis()
                            if (now - lastAnalyzed.get() >= 650L) {
                                lastAnalyzed.set(now)
                                val buffer = proxy.planes[0].buffer
                                val start = buffer.position()
                                val remaining = buffer.remaining()
                                val step = (remaining / 256).coerceAtLeast(1)
                                var sum = 0L
                                var count = 0
                                var i = 0
                                while (i < remaining) {
                                    sum += buffer.get(start + i).toInt() and 0xFF
                                    count++
                                    i += step
                                }
                                val avgLuma = if (count > 0) sum / count else 128L
                                val wasLow = lowLightRef.get()
                                val isLow = if (wasLow) avgLuma < 48L else avgLuma < 36L
                                if (isLow != wasLow) {
                                    lowLightRef.set(isLow)
                                    onLowLightChanged(isLow)
                                }
                            }
                        } finally {
                            proxy.close()
                        }
                    }
                }

            provider.unbindAll()
            val camera = try {
                provider.bindToLifecycle(lifecycleOwner, selector, preview, capture, analysis)
            } catch (_: IllegalArgumentException) {
                // Legacy camera hardware may only support two simultaneous use cases.
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
            }
            imageCapture = capture
            boundCamera = camera
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(CAM_TAG, "Failed to bind CameraX use cases", e)
            cameraError = e.localizedMessage ?: "Unable to start camera preview."
        }
    }

    LaunchedEffect(flashSetting, imageCapture) {
        imageCapture?.flashMode = flashSetting.toCameraXMode()
    }

    LaunchedEffect(shutterFlashVisible) {
        if (shutterFlashVisible) {
            delay(110L)
            shutterFlashVisible = false
        }
    }

    LaunchedEffect(focusTapId) {
        if (focusTapId != 0L) {
            delay(950L)
            focusTapOffset = null
        }
    }

    fun triggerCapture() {
        val capture = imageCapture ?: return
        val view = previewView ?: return
        val executor = cameraExecutorLazy.value
        if (isCapturing || captureFlow !is CaptureFlowState.Idle || executor.isShutdown) return
        isCapturing = true
        shutterFlashVisible = true
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val rotation = view.display?.rotation ?: AndroidSurface.ROTATION_0
        val appCacheDir = context.cacheDir

        scope.launch {
            val tempFile = runCatching {
                withContext(Dispatchers.IO) {
                    File.createTempFile("tallycam_cap_", ".jpg", appCacheDir)
                }
            }.getOrNull()
            if (tempFile == null || executor.isShutdown) {
                runCatching { tempFile?.delete() }
                isCapturing = false
                cameraError = "Unable to prepare storage for captured photo."
                return@launch
            }
            val outputOptions = ImageCapture.OutputFileOptions.Builder(tempFile).build()
            capture.targetRotation = rotation
            capture.takePicture(
                outputOptions,
                executor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        scope.launch {
                            val bmp = ImageUtils.loadBitmapFromFile(
                                file = tempFile,
                                mirrorHorizontal = useFrontCamera,
                                maxDim = 768,
                            )
                            withContext(Dispatchers.IO) { runCatching { tempFile.delete() } }
                            isCapturing = false
                            if (bmp != null) {
                                onCapturedBitmap(bmp)
                            } else {
                                cameraError = "Captured image could not be processed. Try again."
                            }
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        Log.e(CAM_TAG, "Photo capture failed", exception)
                        scope.launch {
                            withContext(Dispatchers.IO) { runCatching { tempFile.delete() } }
                            isCapturing = false
                            cameraError = exception.localizedMessage ?: "Failed to capture frame."
                        }
                    }
                },
            )
        }
    }

    val isAnalyzing = captureFlow is CaptureFlowState.Analyzing

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(studio.cameraBackdrop),
    ) {
        // 1. Live camera preview or permission / error surface
        when {
            !hasCameraPermission -> {
                CameraPermissionView(
                    wasDenied = permissionRequested,
                    onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onOpenSettings = {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                        context.startActivity(intent)
                    },
                    onPickPhoto = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                )
            }
            cameraError != null -> {
                CameraUnavailableView(
                    message = cameraError!!,
                    onPickPhoto = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                )
            }
            else -> {
                AndroidView(
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        }.also { created ->
                            created.doOnAttach { attached ->
                                attached.post {
                                    if (attached.isAttachedToWindow) {
                                        previewView = created
                                    }
                                }
                            }
                        }
                    },
                    onRelease = { released ->
                        if (previewView === released) previewView = null
                        runCatching { boundProviderRef.getAndSet(null)?.unbindAll() }
                        imageCapture = null
                        boundCamera = null
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(boundCamera, previewView) {
                            detectTapGestures { offset ->
                                val camera = boundCamera ?: return@detectTapGestures
                                val view = previewView ?: return@detectTapGestures
                                val point = view.meteringPointFactory.createPoint(offset.x, offset.y)
                                val action = FocusMeteringAction.Builder(point)
                                    .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                    .build()
                                runCatching { camera.cameraControl.startFocusAndMetering(action) }
                                focusTapOffset = offset
                                focusTapId = System.currentTimeMillis()
                            }
                        },
                )

                // Optical gradient scrims for legible HUD controls
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(studio.cameraBackdrop.copy(alpha = 0.78f), Color.Transparent),
                            ),
                        ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, studio.cameraBackdrop.copy(alpha = 0.90f)),
                            ),
                        ),
                )

                // Reticle brackets & optional rule-of-thirds grid
                ViewfinderOverlay(
                    showGrid = showGrid,
                    isEnrollMode = cameraMode == CameraMode.ENROLL,
                    isLowLight = lowLightDetected,
                    isAnalyzing = isAnalyzing,
                    focusTapOffset = focusTapOffset,
                    accentColor = when {
                        cameraMode == CameraMode.ENROLL -> studio.cautionAccent
                        lowLightDetected -> studio.cautionAccent
                        else -> studio.verifiedAccent
                    },
                )

                // Brief shutter flash
                AnimatedVisibility(
                    visible = shutterFlashVisible,
                    enter = fadeIn(tween(30)),
                    exit = fadeOut(tween(110)),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(Modifier.fillMaxSize().background(studio.cameraHudContent.copy(alpha = 0.55f)))
                }
            }
        }

        // 2. Top HUD (session tag, count summary, account avatar)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val sessionCd = stringResource(R.string.cd_session_tag)
            Surface(
                onClick = onOpenSessionSheet,
                shape = RoundedCornerShape(999.dp),
                color = studio.cameraHudSurface,
                border = BorderStroke(1.dp, studio.cameraHudBorder),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = sessionCd }
                    .testTag("session_tag_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tag,
                        contentDescription = null,
                        tint = studio.verifiedAccent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = activeSessionTag,
                        style = MaterialTheme.typography.labelLarge,
                        color = studio.cameraHudContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 128.dp),
                    )
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = studio.cameraHudMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = studio.cameraHudSurface,
                    border = BorderStroke(1.dp, studio.cameraHudBorder),
                ) {
                    Text(
                        text = stringResource(
                            R.string.hud_enrolled_today,
                            stats.enrolledCount,
                            stats.todayAppearances,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = studio.cameraHudContent,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }

                IconButton(
                    onClick = onOpenAccountSheet,
                    modifier = Modifier.testTag("account_menu_button"),
                ) {
                    UserAccountAvatar(
                        photoUrl = userPhotoUrl,
                        displayName = userDisplayName,
                        size = 36.dp,
                    )
                }
            }
        }

        // 3. Bottom controls & transient log banner
        if (hasCameraPermission && cameraError == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AnimatedVisibility(
                    visible = recentBanner != null && !isAnalyzing,
                    enter = slideInVertically { it / 2 } + fadeIn(),
                    exit = slideOutVertically { it / 2 } + fadeOut(),
                ) {
                    recentBanner?.let { banner ->
                        RecentLogToast(
                            banner = banner,
                            onUndo = onUndoBanner,
                            onView = { onViewPerson(banner.personId) },
                        )
                    }
                }

                // Guidance status pill
                val statusText = when {
                    isCapturing -> stringResource(R.string.status_capturing)
                    lowLightDetected -> stringResource(R.string.status_low_light)
                    cameraMode == CameraMode.ENROLL -> stringResource(R.string.status_align_enroll)
                    stats.enrolledCount == 0 -> stringResource(R.string.status_first_enroll)
                    else -> stringResource(R.string.status_align_verify)
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = studio.cameraHudSurface,
                    border = BorderStroke(
                        1.dp,
                        if (lowLightDetected) studio.cautionAccent.copy(alpha = 0.6f) else studio.cameraHudBorder,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (lowLightDetected) {
                            Icon(
                                imageVector = Icons.Rounded.WbSunny,
                                contentDescription = null,
                                tint = studio.cautionAccent,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (lowLightDetected) studio.cautionAccent else studio.cameraHudContent,
                        )
                    }
                }

                // Verify / Enroll mode selector
                ModeTogglePill(
                    mode = cameraMode,
                    onModeChange = onModeChange,
                )

                // Shutter & camera utility bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HudCircleButton(
                        icon = Icons.Rounded.PhotoLibrary,
                        contentDescription = stringResource(R.string.cd_pick_photo),
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        modifier = Modifier.testTag("pick_photo_button"),
                    )

                    val hasFlash = boundCamera?.cameraInfo?.hasFlashUnit() ?: true
                    HudCircleButton(
                        icon = when (flashSetting) {
                            FlashSetting.AUTO -> Icons.Rounded.FlashAuto
                            FlashSetting.ON -> Icons.Rounded.FlashOn
                            FlashSetting.OFF -> Icons.Rounded.FlashOff
                        },
                        contentDescription = stringResource(R.string.cd_toggle_flash),
                        tint = if (flashSetting == FlashSetting.ON) studio.cautionAccent else studio.cameraHudContent,
                        enabled = hasFlash && !useFrontCamera,
                        onClick = onCycleFlash,
                        modifier = Modifier.testTag("flash_toggle_button"),
                    )

                    ShutterButton(
                        isEnrollMode = cameraMode == CameraMode.ENROLL,
                        isBusy = isCapturing || isAnalyzing,
                        onClick = ::triggerCapture,
                        modifier = Modifier.testTag("shutter_button"),
                    )

                    HudCircleButton(
                        icon = Icons.Rounded.Cameraswitch,
                        contentDescription = stringResource(R.string.cd_flip_camera),
                        onClick = onToggleLens,
                        modifier = Modifier.testTag("flip_camera_button"),
                    )

                    // Invisible symmetry spacer? Better: subtle compact flash status label? Keep clean 4-control layout with balanced spacing!
                }
            }
        }

        // 4. Analyzing overlay while Gemini verifies the captured frame
        AnimatedVisibility(
            visible = isAnalyzing,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (captureFlow is CaptureFlowState.Analyzing) {
                AnalyzingOverlay(
                    bitmap = captureFlow.capturedBitmap,
                    rosterCount = captureFlow.rosterCount,
                    onCancel = onCancelAnalysis,
                )
            }
        }
    }
}

private suspend fun awaitCameraProvider(context: Context): ProcessCameraProvider {
    val appContext = context.applicationContext
    val future = withContext(Dispatchers.Default) {
        ProcessCameraProvider.getInstance(appContext)
    }
    if (future.isDone) return future.get()
    return suspendCancellableCoroutine { cont ->
        future.addListener(
            {
                try {
                    if (cont.isActive) cont.resume(future.get())
                } catch (e: Exception) {
                    if (cont.isActive) cont.resumeWithException(e)
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }
}

private fun FlashSetting.toCameraXMode(): Int = when (this) {
    FlashSetting.AUTO -> ImageCapture.FLASH_MODE_AUTO
    FlashSetting.ON -> ImageCapture.FLASH_MODE_ON
    FlashSetting.OFF -> ImageCapture.FLASH_MODE_OFF
}

@Composable
private fun ViewfinderOverlay(
    showGrid: Boolean,
    isEnrollMode: Boolean,
    isLowLight: Boolean,
    isAnalyzing: Boolean,
    focusTapOffset: Offset?,
    accentColor: Color,
) {
    val pulseAlpha = if (isAnalyzing) {
        val pulseTransition = rememberInfiniteTransition(label = "reticle_pulse")
        pulseTransition.animateFloat(
            initialValue = 0.65f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "reticle_alpha",
        ).value
    } else {
        0.9f
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        if (showGrid) {
            val gridColor = Color.White.copy(alpha = 0.10f)
            val stroke = 1.dp.toPx()
            drawLine(gridColor, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), stroke)
            drawLine(gridColor, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), stroke)
            drawLine(gridColor, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), stroke)
            drawLine(gridColor, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), stroke)
        }

        // Centered portrait viewfinder brackets slightly above geometric center to balance bottom controls
        val frameWidth = (size.width * 0.68f).coerceAtMost(320.dp.toPx())
        val frameHeight = (frameWidth * 1.18f).coerceAtMost(size.height * 0.48f)
        val left = (size.width - frameWidth) / 2f
        val top = (size.height * 0.44f - frameHeight / 2f).coerceAtLeast(100.dp.toPx())
        val right = left + frameWidth
        val bottom = top + frameHeight
        val cornerLen = 28.dp.toPx()
        val strokeWidth = if (isEnrollMode || isLowLight) 3.dp.toPx() else 2.5.dp.toPx()
        val bracketColor = accentColor.copy(alpha = if (isAnalyzing) pulseAlpha else 0.9f)

        // Top-left
        drawLine(bracketColor, Offset(left, top), Offset(left + cornerLen, top), strokeWidth, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, top), Offset(left, top + cornerLen), strokeWidth, StrokeCap.Round)
        // Top-right
        drawLine(bracketColor, Offset(right, top), Offset(right - cornerLen, top), strokeWidth, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, top), Offset(right, top + cornerLen), strokeWidth, StrokeCap.Round)
        // Bottom-left
        drawLine(bracketColor, Offset(left, bottom), Offset(left + cornerLen, bottom), strokeWidth, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, bottom), Offset(left, bottom - cornerLen), strokeWidth, StrokeCap.Round)
        // Bottom-right
        drawLine(bracketColor, Offset(right, bottom), Offset(right - cornerLen, bottom), strokeWidth, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, bottom), Offset(right, bottom - cornerLen), strokeWidth, StrokeCap.Round)

        // Tap-to-focus ring
        if (focusTapOffset != null) {
            drawCircle(
                color = accentColor.copy(alpha = 0.85f),
                radius = 30.dp.toPx(),
                center = focusTapOffset,
                style = Stroke(width = 2.dp.toPx()),
            )
            drawCircle(
                color = accentColor.copy(alpha = 0.35f),
                radius = 4.dp.toPx(),
                center = focusTapOffset,
            )
        }
    }
}

@Composable
private fun ModeTogglePill(
    mode: CameraMode,
    onModeChange: (CameraMode) -> Unit,
) {
    val studio = LocalStudioColors.current
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = studio.cameraHudSurface,
        border = BorderStroke(1.dp, studio.cameraHudBorder),
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ModeSegment(
                label = stringResource(R.string.mode_verify),
                selected = mode == CameraMode.VERIFY,
                activeColor = studio.verifiedAccent,
                onClick = { onModeChange(CameraMode.VERIFY) },
                modifier = Modifier.testTag("mode_verify_tab"),
            )
            ModeSegment(
                label = stringResource(R.string.mode_enroll),
                selected = mode == CameraMode.ENROLL,
                activeColor = studio.cautionAccent,
                onClick = { onModeChange(CameraMode.ENROLL) },
                modifier = Modifier.testTag("mode_enroll_tab"),
            )
        }
    }
}

@Composable
private fun ModeSegment(
    label: String,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val studio = LocalStudioColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) activeColor else Color.Transparent,
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) studio.cameraBackdrop else studio.cameraHudContent,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun HudCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LocalStudioColors.current.cameraHudContent,
    enabled: Boolean = true,
) {
    val studio = LocalStudioColors.current
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(52.dp),
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(studio.cameraHudSurface.copy(alpha = if (enabled) 0.85f else 0.4f))
                .border(1.dp, studio.cameraHudBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint.copy(alpha = if (enabled) 1f else 0.4f),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun ShutterButton(
    isEnrollMode: Boolean,
    isBusy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val studio = LocalStudioColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "shutter_scale",
    )
    val cd = stringResource(
        if (isEnrollMode) R.string.cd_shutter_enroll else R.string.cd_shutter_verify,
    )
    val ringColor = if (isEnrollMode) studio.cautionAccent else studio.verifiedAccent

    Box(
        modifier = modifier
            .size(78.dp)
            .scale(scale)
            .clip(CircleShape)
            .border(3.5.dp, ringColor, CircleShape)
            .clickable(
                enabled = !isBusy,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = cd,
                onClick = onClick,
            )
            .semantics { contentDescription = cd },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(if (isEnrollMode) studio.cautionAccent else studio.cameraHudContent),
            contentAlignment = Alignment.Center,
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = studio.cameraBackdrop,
                    strokeWidth = 2.5.dp,
                )
            }
        }
    }
}

@Composable
private fun RecentLogToast(
    banner: RecentLogBanner,
    onUndo: () -> Unit,
    onView: () -> Unit,
) {
    val studio = LocalStudioColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("recent_log_banner"),
        shape = RoundedCornerShape(16.dp),
        color = studio.cameraHudSurface,
        border = BorderStroke(1.dp, studio.verifiedAccent.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = studio.verifiedAccent,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = if (banner.wasNewEnrollment) {
                    stringResource(R.string.toast_person_enrolled, banner.personName)
                } else {
                    stringResource(R.string.toast_appearance_logged, banner.personName, banner.occurrenceNumber)
                },
                style = MaterialTheme.typography.bodySmall,
                color = studio.cameraHudContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onUndo,
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.action_undo), color = studio.cautionAccent)
            }
            TextButton(
                onClick = onView,
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.action_view), color = studio.verifiedAccent)
            }
        }
    }
}

@Composable
private fun AnalyzingOverlay(
    bitmap: Bitmap,
    rosterCount: Int,
    onCancel: () -> Unit,
) {
    val studio = LocalStudioColors.current
    val transition = rememberInfiniteTransition(label = "scan_line")
    val scanProgress by transition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scan_y",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(studio.cameraBackdrop.copy(alpha = 0.90f))
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.widthIn(max = 360.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(230.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .border(2.dp, studio.verifiedAccent.copy(alpha = 0.8f), RoundedCornerShape(24.dp)),
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.cd_captured_frame),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val y = size.height * scanProgress
                    drawLine(
                        color = studio.verifiedAccent,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 3.dp.toPx(),
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, studio.verifiedAccent.copy(alpha = 0.28f), Color.Transparent),
                            startY = (y - 28.dp.toPx()).coerceAtLeast(0f),
                            endY = (y + 28.dp.toPx()).coerceAtMost(size.height),
                        ),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = studio.verifiedAccent,
                    strokeWidth = 2.5.dp,
                )
                Text(
                    text = if (rosterCount > 0) {
                        stringResource(
                            R.string.status_analyzing,
                            rosterCount,
                            stringResource(if (rosterCount == 1) R.string.word_profile else R.string.word_profiles),
                        )
                    } else {
                        stringResource(R.string.status_checking_frame)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = studio.cameraHudContent,
                )
            }

            OutlinedButton(
                onClick = onCancel,
                border = BorderStroke(1.dp, studio.cameraHudBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = studio.cameraHudContent),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("cancel_analysis_button"),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.dialog_cancel))
            }
        }
    }
}

@Composable
private fun CameraPermissionView(
    wasDenied: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onPickPhoto: () -> Unit,
) {
    val studio = LocalStudioColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(studio.cameraBackdrop)
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 380.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(studio.verifiedAccent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Videocam,
                    contentDescription = null,
                    tint = studio.verifiedAccent,
                    modifier = Modifier.size(34.dp),
                )
            }
            Text(
                text = stringResource(R.string.camera_permission_title),
                style = MaterialTheme.typography.headlineMedium,
                color = studio.cameraHudContent,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.camera_permission_body),
                style = MaterialTheme.typography.bodyMedium,
                color = studio.cameraHudMuted,
                textAlign = TextAlign.Center,
            )
            if (wasDenied) {
                Text(
                    text = stringResource(R.string.camera_permission_denied_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = studio.cautionAccent,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = if (wasDenied) onOpenSettings else onRequestPermission,
                colors = ButtonDefaults.buttonColors(
                    containerColor = studio.verifiedAccent,
                    contentColor = studio.cameraBackdrop,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("grant_camera_button"),
            ) {
                Text(
                    text = stringResource(
                        if (wasDenied) R.string.camera_open_settings else R.string.camera_permission_grant,
                    ),
                    fontWeight = FontWeight.Bold,
                )
            }
            OutlinedButton(
                onClick = onPickPhoto,
                border = BorderStroke(1.dp, studio.cameraHudBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = studio.cameraHudContent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("permission_pick_photo_button"),
            ) {
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_pick_photo))
            }
        }
    }
}

@Composable
private fun CameraUnavailableView(
    message: String,
    onPickPhoto: () -> Unit,
) {
    val studio = LocalStudioColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(studio.cameraBackdrop)
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 380.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Videocam,
                contentDescription = null,
                tint = studio.cautionAccent,
                modifier = Modifier.size(40.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = studio.cameraHudContent,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onPickPhoto,
                colors = ButtonDefaults.buttonColors(
                    containerColor = studio.verifiedAccent,
                    contentColor = studio.cameraBackdrop,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_pick_photo), fontWeight = FontWeight.Bold)
            }
        }
    }
}
