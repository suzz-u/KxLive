package com.suzzu.kxlive

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.media.MediaActionSound
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GridOff
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Composable
fun MonitorScreen(
    vm: MainViewModel,
    state: UiState,
    onShowLogs: () -> Unit,
    onShowHistory: () -> Unit,
    onShowImport: () -> Unit,
    onShowSettings: () -> Unit,
) {
    var showHistoryViewer by remember { mutableStateOf(false) }
    if (showHistoryViewer) {
        HistoryViewerOverlay(initialIndex = 0, onClose = { showHistoryViewer = false })
        return
    }

    val view = LocalView.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val swipeThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
    var swipeDx by remember { mutableFloatStateOf(0f) }
    var swipeDy by remember { mutableFloatStateOf(0f) }
    var swipeJob by remember { mutableStateOf<Job?>(null) }
    var hudVisible by rememberSaveable { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDisconnect by remember { mutableStateOf(false) }
    var savedBadge by remember { mutableStateOf(false) }
    var showReturnHint by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    var showExposurePanel by remember { mutableStateOf(false) }
    var showTimerDialog by remember { mutableStateOf(false) }
    var showHistogram by rememberSaveable { mutableStateOf(state.settings.showHistogram) }
    var histogram by remember { mutableStateOf<FloatArray?>(null) }

    val image = state.image
    val currentImage by rememberUpdatedState(image)
    val busy = state.capturing || state.downloading
    val countdown = state.countdown

    LaunchedEffect(image?.id) {
        zoom = 1f
        offset = Offset.Zero
        if (image != null && !image.isPreview) {
            savedBadge = true
            delay(2000)
            savedBadge = false
        } else {
            savedBadge = false
        }
    }

    LaunchedEffect(hudVisible) {
        if (!hudVisible) {
            showReturnHint = true
            delay(2500)
            showReturnHint = false
        } else {
            showReturnHint = false
        }
    }

    // 表示中の写真の明るさの分布 (ヒストグラム)。新しい写真が届いたら作り直す。
    LaunchedEffect(image?.id, showHistogram) {
        val target = image
        if (!showHistogram || target == null) {
            histogram = null
            return@LaunchedEffect
        }
        histogram = null
        histogram = withContext(Dispatchers.Default) { computeLuminanceHistogram(target.bitmap) }
    }

    val shutterSound = remember { MediaActionSound() }
    DisposableEffect(Unit) {
        runCatching { shutterSound.load(MediaActionSound.SHUTTER_CLICK) }
        onDispose { runCatching { shutterSound.release() } }
    }

    val countdownTone = remember { CountdownTone() }
    DisposableEffect(Unit) {
        countdownTone.prepare()
        onDispose { countdownTone.release() }
    }

    // セルフタイマーの合図: 残り秒数に合わせて音と振動を鳴らし、撮影直前は高めの音で知らせる。
    LaunchedEffect(countdown) {
        if (countdown == null) return@LaunchedEffect
        if (countdown > 1) {
            if (state.settings.shutterSound) countdownTone.tick()
            if (state.settings.vibration) {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }
        } else {
            if (state.settings.shutterSound) countdownTone.final()
            if (state.settings.vibration) {
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            }
        }
    }

    // インターバル撮影が最後まで終わったときの完了の合図。
    LaunchedEffect(state.intervalFinishedCue) {
        if (state.intervalFinishedCue == 0) return@LaunchedEffect
        if (state.settings.shutterSound) countdownTone.complete()
        if (state.settings.vibration) {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
        vm.consumeIntervalFinishedCue()
    }

    // カメラの電池残量が少なくなったときの警告の合図。
    LaunchedEffect(state.batteryLowCue) {
        if (state.batteryLowCue == 0) return@LaunchedEffect
        if (state.settings.shutterSound) countdownTone.final()
        if (state.settings.vibration) {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
        vm.consumeBatteryLowCue()
    }

    // AF（半押し）でピントが合ったときの短い合図。
    LaunchedEffect(state.focusLockedCue) {
        if (state.focusLockedCue == 0) return@LaunchedEffect
        if (state.settings.shutterSound) countdownTone.tick()
        if (state.settings.vibration) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
        vm.consumeFocusLockedCue()
    }

    // モニター中はシステムバーを隠して画面いっぱいに使う。
    DisposableEffect(Unit) {
        val activity = view.context.findActivity()
        val window = activity?.window
        val controller = if (window != null) WindowCompat.getInsetsController(window, view) else null
        if (window != null && controller != null) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (window != null && controller != null) {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    DisposableEffect(state.settings.keepScreenOn) {
        val window = view.context.findActivity()?.window
        if (window != null) {
            if (state.settings.keepScreenOn) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    DisposableEffect(state.settings.brightness) {
        val window = view.context.findActivity()?.window
        val previous = window?.attributes?.screenBrightness
        if (window != null) {
            val attrs = window.attributes
            attrs.screenBrightness = state.settings.brightness
            window.attributes = attrs
        }
        onDispose {
            if (window != null && previous != null) {
                val attrs = window.attributes
                attrs.screenBrightness = previous
                window.attributes = attrs
            }
        }
    }

    BackHandler {
        when {
            menuOpen -> menuOpen = false
            !hudVisible -> hudVisible = true
            confirmDisconnect -> confirmDisconnect = false
            else -> confirmDisconnect = true
        }
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val pinching = kotlin.math.abs(zoomChange - 1f) > 0.001f
        val atFitZoom = zoom <= 1.01f
        val newZoom = (zoom * zoomChange).coerceIn(1f, 6f)
        zoom = newZoom
        offset = if (newZoom <= 1f) {
            Offset.Zero
        } else {
            clampOffset(
                Offset(offset.x + panChange.x, offset.y + panChange.y),
                currentImage, boxSize, newZoom
            )
        }
        // 等倍のまま横にスワイプしたら、過去の写真のビューアを開く
        if (atFitZoom && !pinching) {
            swipeDx += panChange.x
            swipeDy += panChange.y
            swipeJob?.cancel()
            swipeJob = scope.launch {
                delay(140)
                val dx = swipeDx
                val dy = swipeDy
                swipeDx = 0f
                swipeDy = 0f
                if (dx < -swipeThresholdPx && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.4f) {
                    showHistoryViewer = true
                }
            }
        } else {
            swipeJob?.cancel()
            swipeDx = 0f
            swipeDy = 0f
        }
    }

    fun zoomTo(newZoom: Float) {
        zoom = newZoom.coerceIn(1f, 6f)
        offset = clampOffset(offset, image, boxSize, zoom)
    }

    val onShutter: () -> Unit = {
        if (!busy) {
            if (state.settings.vibration) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            if (state.settings.shutterSound) {
                runCatching { shutterSound.play(MediaActionSound.SHUTTER_CLICK) }
            }
            vm.onShutterPressed()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val wide = maxWidth > maxHeight
        Box(Modifier.fillMaxSize().onSizeChanged { boxSize = it }) {

            // ---- 画像レイヤー: タップで HUD 切替、ピンチ/ドラッグでズームとパン ----
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { hudVisible = !hudVisible },
                            onDoubleTap = {
                                if (zoom > 1f) {
                                    zoom = 1f
                                    offset = Offset.Zero
                                } else {
                                    zoom = 2.5f
                                    offset = Offset.Zero
                                }
                            },
                        )
                    }
                    .transformable(transformState),
            ) {
                Crossfade(targetState = image, animationSpec = tween(220), label = "photo") { frame ->
                    if (frame != null) {
                        Image(
                            bitmap = frame.bitmap.asImageBitmap(),
                            contentDescription = "撮影した写真",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = offset.x
                                    translationY = offset.y
                                },
                        )
                    } else {
                        EmptyViewfinder(state)
                    }
                }

                if (state.settings.gridMode != GridMode.NONE) {
                    CompositionGrid(
                        mode = state.settings.gridMode,
                        image = image,
                        zoom = zoom,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // ---- 上部 HUD ----
            if (hudVisible) {
                MonitorTopOverlay(
                    state = state,
                    wide = wide,
                    savedBadge = savedBadge,
                    burstBadge = !busy && !state.burstImporting && state.burstCount >= 2,
                    onOpenExposure = { if (state.canEditExposure) showExposurePanel = true },
                    onBatteryInfo = { vm.announceBattery() },
                    onStopInterval = { vm.stopInterval() },
                    onMenu = { menuOpen = true },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            } else {
                if (state.intervalRunning) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .displayCutoutPadding()
                            .padding(top = 12.dp),
                    ) {
                        IntervalStatusPill(state, onStop = { vm.stopInterval() })
                    }
                } else if (busy) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .displayCutoutPadding()
                            .padding(top = 12.dp),
                    ) {
                        BusyPill(state)
                    }
                }
                AnimatedVisibility(
                    visible = showReturnHint && !busy && !state.intervalRunning,
                    enter = fadeIn(tween(160)),
                    exit = fadeOut(tween(300)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(top = 12.dp),
                ) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x99000000))
                            .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(50)),
                    ) {
                        Text(
                            "タップで操作バーを表示",
                            color = Color(0xCCFFFFFF),
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // ---- 下部 / 右側の操作ドック ----
            if (hudVisible) {
                if (wide) {
                    MonitorRightDock(
                        state = state,
                        busy = busy,
                        image = image,
                        zoom = zoom,
                        onZoomIn = { zoomTo(zoom * 1.25f) },
                        onZoomOut = { zoomTo(zoom / 1.25f) },
                        onZoomReset = { zoom = 1f; offset = Offset.Zero },
                        onShowDetails = { showDetails = true },
                        onOpenTimer = { showTimerDialog = true },
                        onCapture = onShutter,
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                    if (state.canShootControl) {
                        ShootingControlsRow(
                            state = state,
                            onAfHalf = { vm.pressAfHalf() },
                            onToggleAeLock = { vm.toggleAeLock() },
                            onGreen = { vm.pressGreenButton() },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .navigationBarsPadding()
                                .displayCutoutPadding()
                                .padding(end = 104.dp, bottom = 22.dp),
                        )
                    }
                } else {
                    MonitorBottomDock(
                        state = state,
                        busy = busy,
                        image = image,
                        zoom = zoom,
                        onZoomIn = { zoomTo(zoom * 1.25f) },
                        onZoomOut = { zoomTo(zoom / 1.25f) },
                        onZoomReset = { zoom = 1f; offset = Offset.Zero },
                        onShowDetails = { showDetails = true },
                        onOpenTimer = { showTimerDialog = true },
                        onAfHalf = { vm.pressAfHalf() },
                        onToggleAeLock = { vm.toggleAeLock() },
                        onGreen = { vm.pressGreenButton() },
                        onCapture = onShutter,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }

            // ---- セルフタイマーのカウントダウン ----
            if (countdown != null) {
                Column(
                    Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color(0xCC0A0C10))
                        .border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(28.dp))
                        .clickable(role = Role.Button) { vm.cancelCountdown() }
                        .semantics { contentDescription = "セルフタイマーをキャンセル" }
                        .padding(horizontal = 28.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "$countdown",
                        color = KxText,
                        fontSize = 52.sp,
                        lineHeight = 58.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = KxNumberStyle,
                    )
                    Text(
                        "セルフタイマー ・ タップでキャンセル",
                        color = KxTextDim,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
            }

            // ---- ヒストグラム ----
            val hist = histogram
            if (showHistogram && image != null && hist != null) {
                LuminanceHistogram(
                    bins = hist,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 12.dp),
                )
            }

            // ---- メニュー ----
            if (menuOpen) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { menuOpen = false },
                        )
                )
                MonitorMenu(
                    state = state,
                    hasImage = image != null && !image.isPreview,
                    gridMode = state.settings.gridMode,
                    histogramOn = showHistogram,
                    onOpenTimer = { menuOpen = false; showTimerDialog = true },
                    onOpenExposure = {
                        menuOpen = false
                        if (state.canEditExposure) showExposurePanel = true
                    },
                    onShowDetails = {
                        menuOpen = false
                        if (image != null && !image.isPreview) showDetails = true
                    },
                    onPrint = {
                        menuOpen = false
                        val target = image
                        if (target != null && !target.isPreview) {
                            val name = target.savedName ?: "kxlive_photo.jpg"
                            if (!printPhoto(context, name, target.bitmap)) {
                                Toast.makeText(context, "印刷画面を開けませんでした", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onShare = {
                        menuOpen = false
                        val target = image
                        if (target != null && !target.isPreview) {
                            val name = target.savedName ?: "kxlive_photo.jpg"
                            scope.launch {
                                val uri = withContext(Dispatchers.IO) {
                                    ImageStore.writeShareFile(context, name, target.bitmap)
                                }
                                val shared = uri != null && ImageStore.launchShareSheet(context, uri)
                                if (!shared) {
                                    Toast.makeText(context, "共有シートを開けませんでした", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    onShowHistory = { menuOpen = false; onShowHistory() },
                    onOpenImport = { menuOpen = false; onShowImport() },
                    onOpenSettings = { menuOpen = false; onShowSettings() },
                    onCycleGrid = {
                        menuOpen = false
                        vm.updateSettings { s ->
                            val next = when (s.gridMode) {
                                GridMode.NONE -> GridMode.THIRDS
                                GridMode.THIRDS -> GridMode.GOLDEN
                                GridMode.GOLDEN -> GridMode.NONE
                            }
                            s.copy(gridMode = next)
                        }
                    },
                    onToggleHistogram = {
                        menuOpen = false
                        showHistogram = !showHistogram
                    },
                    shutterSoundOn = state.settings.shutterSound,
                    onToggleShutterSound = {
                        menuOpen = false
                        vm.updateSettings { it.copy(shutterSound = !it.shutterSound) }
                    },
                    vibrationOn = state.settings.vibration,
                    onToggleVibration = {
                        menuOpen = false
                        vm.updateSettings { it.copy(vibration = !it.vibration) }
                    },
                    onShowLogs = { menuOpen = false; onShowLogs() },
                    onUpdate = {
                        menuOpen = false
                        if (state.updateAvailable != null) vm.openUpdateDialog() else vm.checkForUpdate(true)
                    },
                    onDisconnect = { menuOpen = false; vm.disconnect() },
                    modifier = Modifier.align(Alignment.TopEnd),
                )
            }
        }
    }

    if (showTimerDialog) {
        TimerSettingsDialog(state = state, vm = vm, onDismiss = { showTimerDialog = false })
    }

    if (showExposurePanel && state.canEditExposure) {
        ExposureSettingsDialog(state = state, vm = vm, onDismiss = { showExposurePanel = false })
    }

    if (showDetails && image != null) {
        PhotoDetailsDialog(image = image, onDismiss = { showDetails = false })
    }

    if (confirmDisconnect) {
        Dialog(onDismissRequest = { confirmDisconnect = false }) {
            KxDialogSurface {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        "モニターを終了しますか？",
                        color = KxText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "カメラとの接続を切って接続画面に戻ります。",
                        color = KxTextDim,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.weight(1f))
                        KxTextButton("続ける", onClick = { confirmDisconnect = false })
                        Spacer(Modifier.width(4.dp))
                        KxPrimaryButton(
                            text = "切断する",
                            onClick = {
                                confirmDisconnect = false
                                vm.disconnect()
                            },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoDetailsDialog(image: ImageFrame, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        KxDialogSurface {
            Column(Modifier.padding(20.dp)) {
                KxDialogHeader("写真の詳細", onDismiss = onDismiss)
                if (image.savedName != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        image.savedName,
                        color = KxTextDim,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(12.dp))
                KxHairline()
                if (image.details.isEmpty()) {
                    Text(
                        "詳細情報はありません",
                        color = KxTextDim,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                } else {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        image.details.forEachIndexed { index, detail ->
                            if (index > 0) KxHairline()
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 11.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(
                                    detail.label,
                                    color = KxTextDim,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    modifier = Modifier.weight(0.38f),
                                )
                                Text(
                                    detail.value,
                                    color = KxText,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(0.62f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun clampOffset(offset: Offset, image: ImageFrame?, box: IntSize, zoom: Float): Offset {
    if (image == null || box.width <= 0 || box.height <= 0 || zoom <= 1f) return Offset.Zero
    val fit = minOf(
        box.width.toFloat() / image.width,
        box.height.toFloat() / image.height,
    )
    val dispW = image.width * fit * zoom
    val dispH = image.height * fit * zoom
    val maxX = ((dispW - box.width) / 2f).coerceAtLeast(0f)
    val maxY = ((dispH - box.height) / 2f).coerceAtLeast(0f)
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}

// ---- 空のビューファインダー ----

@Composable
private fun EmptyViewfinder(state: UiState) {
    Box(Modifier.fillMaxSize().background(Color(0xFF0E1015))) {
        Canvas(Modifier.fillMaxSize().padding(28.dp)) {
            val c = Color.White.copy(alpha = 0.14f)
            val len = 20.dp.toPx()
            val stroke = 1.25.dp.toPx()
            drawLine(c, Offset(0f, 0f), Offset(len, 0f), stroke)
            drawLine(c, Offset(0f, 0f), Offset(0f, len), stroke)
            drawLine(c, Offset(size.width, 0f), Offset(size.width - len, 0f), stroke)
            drawLine(c, Offset(size.width, 0f), Offset(size.width, len), stroke)
            drawLine(c, Offset(0f, size.height), Offset(len, size.height), stroke)
            drawLine(c, Offset(0f, size.height), Offset(0f, size.height - len), stroke)
            drawLine(c, Offset(size.width, size.height), Offset(size.width - len, size.height), stroke)
            drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - len), stroke)
        }
        Column(
            Modifier.align(Alignment.Center).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (state.capturing) {
                CircularProgressIndicator(Modifier.size(26.dp), color = KxAccent, strokeWidth = 2.dp)
            } else {
                Icon(
                    Icons.Outlined.PhotoCamera,
                    contentDescription = null,
                    tint = KxAccentBright,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            if (state.capturing) {
                Text(
                    "撮影中…",
                    color = KxText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    lineHeight = 24.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "カメラの応答を待っています",
                    color = KxTextDim,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            } else {
                Text(
                    "シャッターを切ってください",
                    color = KxText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    lineHeight = 24.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "アプリのボタン、またはカメラ本体のシャッターから",
                    color = KxTextDim,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

// ---- グリッド ----

@Composable
private fun CompositionGrid(
    mode: GridMode,
    image: ImageFrame?,
    zoom: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val stroke = 1.dp.toPx()
        val color = Color.White.copy(alpha = 0.22f)
        var l = 0f
        var t = 0f
        var w = size.width
        var h = size.height
        if (image != null && zoom <= 1.01f) {
            // 写真の表示範囲に合わせて構図ガイドを引く
            val scale = minOf(size.width / image.width, size.height / image.height)
            w = image.width * scale
            h = image.height * scale
            l = (size.width - w) / 2f
            t = (size.height - h) / 2f
        }
        val positions = when (mode) {
            GridMode.THIRDS -> floatArrayOf(1f / 3f, 2f / 3f)
            GridMode.GOLDEN -> floatArrayOf(0.381966f, 0.618034f)
            GridMode.NONE -> floatArrayOf()
        }
        for (p in positions) {
            val x = l + w * p
            val y = t + h * p
            drawLine(color, Offset(x, t), Offset(x, t + h), stroke)
            drawLine(color, Offset(l, y), Offset(l + w, y), stroke)
        }
        // 中央の十字
        val cx = l + w / 2f
        val cy = t + h / 2f
        val mark = 9.dp.toPx()
        val centerColor = Color.White.copy(alpha = 0.36f)
        drawLine(centerColor, Offset(cx - mark, cy), Offset(cx + mark, cy), stroke)
        drawLine(centerColor, Offset(cx, cy - mark), Offset(cx, cy + mark), stroke)
    }
}

// ---- 上部 HUD ----

@Composable
private fun MonitorTopOverlay(
    state: UiState,
    wide: Boolean,
    savedBadge: Boolean,
    burstBadge: Boolean,
    onOpenExposure: () -> Unit,
    onBatteryInfo: () -> Unit,
    onStopInterval: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val busy = state.capturing || state.downloading
    val info = state.cameraInfo
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xD9000000), Color(0x4D000000), Color(0x00000000))))
            .statusBarsPadding()
            .displayCutoutPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (wide) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                CameraIdentity(state, busy, Modifier.widthIn(max = 220.dp))
                Spacer(Modifier.width(12.dp))
                if (info != null && info.hasExposure) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        ExposureSummary(info)
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.width(8.dp))
                BatteryPill(info, onBatteryInfo)
                if (state.canEditExposure) {
                    OverlayIconButton(
                        icon = Icons.Outlined.Tune,
                        description = "露出設定",
                        onClick = onOpenExposure,
                        iconSize = 20.dp,
                    )
                }
                OverlayIconButton(
                    icon = Icons.Outlined.MoreVert,
                    description = "メニュー",
                    onClick = onMenu,
                    iconSize = 22.dp,
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                CameraIdentity(state, busy, Modifier.weight(1f))
                BatteryPill(info, onBatteryInfo)
                if (state.canEditExposure) {
                    OverlayIconButton(
                        icon = Icons.Outlined.Tune,
                        description = "露出設定",
                        onClick = onOpenExposure,
                        iconSize = 20.dp,
                    )
                }
                OverlayIconButton(
                    icon = Icons.Outlined.MoreVert,
                    description = "メニュー",
                    onClick = onMenu,
                    iconSize = 22.dp,
                )
            }
            if (info != null && info.hasExposure) {
                Spacer(Modifier.height(6.dp))
                ExposureSummary(info)
            }
        }

        AnimatedVisibility(visible = busy, enter = fadeIn(tween(150)), exit = fadeOut(tween(200))) {
            Box(Modifier.padding(top = 10.dp)) {
                BusyPill(state)
            }
        }
        AnimatedVisibility(
            visible = savedBadge && !busy && !burstBadge,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(300)),
        ) {
            Box(Modifier.padding(top = 10.dp)) {
                SavedBadge()
            }
        }
        AnimatedVisibility(
            visible = burstBadge,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(300)),
        ) {
            Box(Modifier.padding(top = 10.dp)) {
                BurstBadge(state.burstCount)
            }
        }
        AnimatedVisibility(
            visible = state.focusState != FocusState.IDLE,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(200)),
        ) {
            Box(Modifier.padding(top = 10.dp)) {
                FocusStatusPill(state.focusState)
            }
        }
        AnimatedVisibility(
            visible = state.aeLocked,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(200)),
        ) {
            Box(Modifier.padding(top = 10.dp)) {
                AeLockBadge()
            }
        }
        AnimatedVisibility(
            visible = state.intervalRunning,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(200)),
        ) {
            Box(Modifier.padding(top = 10.dp)) {
                IntervalStatusPill(state, onStop = onStopInterval)
            }
        }
    }
}

@Composable
private fun OverlayIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    iconSize: Dp = 20.dp,
) {
    KxIconButton(
        icon = icon,
        contentDescription = description,
        onClick = onClick,
        size = 40.dp,
        iconSize = iconSize,
        tint = KxText,
        background = Color.Transparent,
    )
}

@Composable
private fun CameraIdentity(state: UiState, busy: Boolean, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (busy) KxAmber else KxGreen)
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text(
                state.cameraName ?: "カメラ",
                color = KxText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (busy) "取り込み中" else "接続中",
                color = KxTextDim,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BatteryPill(info: CameraInfo?, onClick: () -> Unit) {
    if (info == null || (info.batteryPercent == null && info.batteryVolt == null)) return
    val low = info.batteryLow
    val tint = if (low) KxAmber else KxText
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "電池の詳細" }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (low) Icons.Outlined.BatteryAlert else Icons.Outlined.BatteryFull,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            info.batteryPercent?.let { "$it%" } ?: (info.batteryVolt?.let { "%.2fV".format(it) } ?: "—"),
            color = tint,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            style = KxNumberStyle,
        )
    }
}

@Composable
private fun ExposureSummary(info: CameraInfo, modifier: Modifier = Modifier) {
    val parts = mutableListOf<String>()
    if (info.exposureModeLabel != "—") parts.add(info.exposureModeLabel)
    if (info.shutterText != "—") parts.add(info.shutterText)
    if (info.apertureText != "—") parts.add(info.apertureText)
    val iso = info.isoText.removePrefix("ISO ").trim()
    if (iso.isNotEmpty() && iso != "—") parts.add("ISO $iso")
    ExposureSettings.whiteBalanceLabel(info.whiteBalanceMode)?.let { parts.add(it) }
    if (!info.jpegMode) parts.add("RAW")
    if (parts.isEmpty()) return

    val summary = buildAnnotatedString {
        parts.forEachIndexed { index, part ->
            if (index > 0) {
                withStyle(SpanStyle(color = Color(0x66FFFFFF))) { append("  ·  ") }
            }
            if (index == 0) {
                withStyle(SpanStyle(color = KxAccentBright)) { append(part) }
            } else {
                append(part)
            }
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0x73000000))
            .border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(50)),
    ) {
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(
                summary,
                color = KxText,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.2.sp,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun BusyPill(state: UiState) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xD9161A21))
            .border(1.dp, KxStroke, RoundedCornerShape(50))
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            Modifier.size(13.dp),
            strokeWidth = 1.5.dp,
            color = KxText,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            when {
                state.burstImporting && state.burstCount > 0 -> "連写 ${state.burstCount}枚を取り込んでいます…"
                state.burstImporting -> "連写を取り込んでいます…"
                state.downloading -> "画像を取り込んでいます…"
                else -> "撮影中…"
            },
            color = KxText,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun SavedBadge() {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xD9161A21))
            .border(1.dp, KxStroke, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(KxGreen, CircleShape))
        Spacer(Modifier.width(7.dp))
        Text(
            "保存しました",
            color = KxText,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun BurstBadge(count: Int) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xD9161A21))
            .border(1.dp, KxStroke, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(KxAccent, CircleShape))
        Spacer(Modifier.width(7.dp))
        Text(
            "連写 ${count}枚を保存しました",
            color = KxText,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            style = KxNumberStyle,
        )
    }
}

@Composable
private fun IntervalStatusPill(state: UiState, onStop: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xE6161A21))
            .border(1.dp, KxStroke, RoundedCornerShape(50))
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Timer,
            contentDescription = null,
            tint = KxAccent,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            if (state.intervalNextIn > 0) {
                "残り ${state.intervalRemaining} 枚 ・ 次まで ${state.intervalNextIn} 秒"
            } else {
                "残り ${state.intervalRemaining} 枚 ・ 撮影中…"
            },
            color = KxText,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            style = KxNumberStyle,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            "停止",
            color = KxAccent,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(role = Role.Button, onClick = onStop)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

// ---- ヒストグラム ----

private const val HISTOGRAM_BINS = 64

/** 表示中の写真の輝度 (0〜255) の分布を 64 段にまとめ、最大値 1.0 に正規化して返す。 */
private fun computeLuminanceHistogram(bitmap: Bitmap): FloatArray {
    val bins = IntArray(HISTOGRAM_BINS)
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return FloatArray(HISTOGRAM_BINS)
    // 大きな写真でもすぐ終わるよう、画素を間引いて集計する
    val step = max(1, sqrt(w.toDouble() * h.toDouble() / 20000.0).toInt())
    var y = step / 2
    while (y < h) {
        var x = step / 2
        while (x < w) {
            val p = bitmap.getPixel(x, y)
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val lum = (r * 77 + g * 150 + b * 29) shr 8
            bins[(lum * HISTOGRAM_BINS / 256).coerceIn(0, HISTOGRAM_BINS - 1)]++
            x += step
        }
        y += step
    }
    val peak = bins.maxOrNull() ?: 0
    if (peak <= 0) return FloatArray(HISTOGRAM_BINS)
    // 暗部・明部に偏った写真でも分布がつぶれないよう、平方根で圧縮する
    return FloatArray(HISTOGRAM_BINS) { i -> sqrt(bins[i].toFloat() / peak.toFloat()) }
}

@Composable
private fun LuminanceHistogram(bins: FloatArray, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xCC0A0C10))
            .border(1.dp, KxStroke, shape)
            .padding(8.dp),
    ) {
        Canvas(Modifier.width(112.dp).height(44.dp)) {
            if (bins.isEmpty()) return@Canvas
            val barWidth = size.width / bins.size
            val gap = if (barWidth > 2.4f) 1f else 0f
            for (i in bins.indices) {
                val v = bins[i].coerceIn(0f, 1f)
                if (v <= 0f) continue
                val barHeight = (size.height * v).coerceAtLeast(1.5f)
                drawRect(
                    color = Color(0xD9F4F6F9),
                    topLeft = Offset(i * barWidth, size.height - barHeight),
                    size = Size((barWidth - gap).coerceAtLeast(1f), barHeight),
                )
            }
        }
    }
}

// ---- メニュー ----

@Composable
private fun MonitorMenu(
    state: UiState,
    hasImage: Boolean,
    gridMode: GridMode,
    histogramOn: Boolean,
    onOpenTimer: () -> Unit,
    onOpenExposure: () -> Unit,
    onShowDetails: () -> Unit,
    onPrint: () -> Unit,
    onShare: () -> Unit,
    onShowHistory: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenSettings: () -> Unit,
    onCycleGrid: () -> Unit,
    onToggleHistogram: () -> Unit,
    shutterSoundOn: Boolean,
    onToggleShutterSound: () -> Unit,
    vibrationOn: Boolean,
    onToggleVibration: () -> Unit,
    onShowLogs: () -> Unit,
    onUpdate: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .statusBarsPadding()
            .displayCutoutPadding()
            .padding(top = 52.dp, end = 10.dp)
            .width(232.dp)
            .clip(shape)
            .background(Color(0xFF161A21))
            .border(1.dp, Color(0x14FFFFFF), shape)
            .padding(vertical = 6.dp),
    ) {
        MonitorMenuItem(Icons.Outlined.Timer, "タイマー", onClick = onOpenTimer)
        MonitorMenuItem(
            icon = Icons.Outlined.Tune,
            label = "露出設定",
            enabled = state.canEditExposure,
            onClick = onOpenExposure,
        )
        MonitorMenuItem(
            icon = Icons.Outlined.Info,
            label = "写真の詳細",
            enabled = hasImage,
            onClick = onShowDetails,
        )
        MonitorMenuItem(
            icon = Icons.Outlined.Print,
            label = "印刷する",
            enabled = hasImage,
            onClick = onPrint,
        )
        MonitorMenuItem(
            icon = Icons.Outlined.Share,
            label = "共有する",
            enabled = hasImage,
            onClick = onShare,
        )
        MonitorMenuItem(
            icon = Icons.Outlined.PhotoLibrary,
            label = "撮影履歴",
            onClick = onShowHistory,
        )
        if (state.canImportPhotos) {
            MonitorMenuItem(
                icon = Icons.Outlined.Download,
                label = "カメラ内の写真",
                onClick = onOpenImport,
            )
        }
        MonitorMenuDivider()
        MonitorMenuItem(
            icon = if (gridMode == GridMode.NONE) Icons.Outlined.GridOff else Icons.Outlined.GridOn,
            label = "グリッド: ${gridMode.label}",
            onClick = onCycleGrid,
        )
        MonitorMenuItem(
            icon = Icons.Outlined.BarChart,
            label = if (histogramOn) "ヒストグラムを隠す" else "ヒストグラムを表示",
            onClick = onToggleHistogram,
        )
        MonitorMenuItem(
            icon = if (shutterSoundOn) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
            label = if (shutterSoundOn) "シャッター音をオフにする" else "シャッター音をオンにする",
            onClick = onToggleShutterSound,
        )
        MonitorMenuItem(
            icon = Icons.Outlined.Vibration,
            label = if (vibrationOn) "バイブをオフにする" else "バイブをオンにする",
            onClick = onToggleVibration,
        )
        MonitorMenuItem(Icons.Outlined.Description, "ログを表示", onClick = onShowLogs)
        MonitorMenuItem(Icons.Outlined.Settings, "表示設定", onClick = onOpenSettings)
        MonitorMenuDivider()
        MonitorMenuItem(
            icon = Icons.Outlined.Refresh,
            label = if (state.updateAvailable != null) "アップデートする" else "更新を再確認",
            onClick = onUpdate,
        )
        MonitorMenuItem(Icons.Outlined.PowerSettingsNew, "切断する", onClick = onDisconnect)
    }
}

@Composable
private fun MonitorMenuItem(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) KxTextDim else Color(0x45FFFFFF),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            color = if (enabled) KxText else KxTextFaint,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun MonitorMenuDivider() {
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        KxHairline()
    }
}

// ---- AF (半押し)・AE ロック・グリーンボタン ----

@Composable
private fun ShootingControlsRow(
    state: UiState,
    onAfHalf: () -> Unit,
    onToggleAeLock: () -> Unit,
    onGreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = !state.shootControlBusy && !state.capturing && !state.downloading &&
        !state.intervalRunning
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShootingControlButton(
            label = "AF（半押し）",
            active = state.focusState == FocusState.FOCUSING,
            enabled = enabled,
            onClick = onAfHalf,
        )
        ShootingControlButton(
            label = if (state.aeLocked) "AEロック中" else "AEロック",
            active = state.aeLocked,
            enabled = enabled,
            onClick = onToggleAeLock,
        )
        ShootingControlButton(
            label = "グリーン",
            active = false,
            enabled = enabled,
            onClick = onGreen,
        )
    }
}

@Composable
private fun ShootingControlButton(
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val background = when {
        active -> if (enabled) KxAccent else KxAccentSoft
        else -> Color(0x14FFFFFF)
    }
    val textColor = when {
        active -> if (enabled) KxAccentInk else KxTextDim
        enabled -> KxText
        else -> KxTextFaint
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(11.dp))
            .background(background)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = textColor,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun FocusStatusPill(focusState: FocusState) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xE6161A21))
            .border(1.dp, KxStroke, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (focusState) {
            FocusState.FOCUSING -> {
                CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = KxAccent)
                Spacer(Modifier.width(8.dp))
                Text(
                    "AF 半押し中…",
                    color = KxText,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            FocusState.FOCUSED -> {
                Box(Modifier.size(6.dp).background(KxGreen, CircleShape))
                Spacer(Modifier.width(7.dp))
                Text(
                    "ピント合焦",
                    color = KxGreen,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            FocusState.NOT_FOCUSED -> {
                Box(Modifier.size(6.dp).background(KxAmber, CircleShape))
                Spacer(Modifier.width(7.dp))
                Text(
                    "ピント未合焦",
                    color = KxAmber,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            FocusState.IDLE -> Unit
        }
    }
}

@Composable
private fun AeLockBadge() {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xE6161A21))
            .border(1.dp, KxStroke, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(KxAccent, CircleShape))
        Spacer(Modifier.width(7.dp))
        Text(
            "AE ロック中",
            color = KxText,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

// ---- 操作ドック ----

@Composable
private fun MonitorBottomDock(
    state: UiState,
    busy: Boolean,
    image: ImageFrame?,
    zoom: Float,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomReset: () -> Unit,
    onShowDetails: () -> Unit,
    onOpenTimer: () -> Unit,
    onAfHalf: () -> Unit,
    onToggleAeLock: () -> Unit,
    onGreen: () -> Unit,
    onCapture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xF20A0C10))
            .navigationBarsPadding()
            .displayCutoutPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        KxHairline()
        if (image != null) {
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ZoomButtons(
                    vertical = false,
                    zoom = zoom,
                    onZoomIn = onZoomIn,
                    onZoomOut = onZoomOut,
                    onZoomReset = onZoomReset,
                )
            }
        }
        if (state.canShootControl) {
            ShootingControlsRow(
                state = state,
                onAfHalf = onAfHalf,
                onToggleAeLock = onToggleAeLock,
                onGreen = onGreen,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                KxIconButton(
                    icon = Icons.Outlined.Timer,
                    contentDescription = "タイマー",
                    onClick = onOpenTimer,
                    size = 40.dp,
                    iconSize = 20.dp,
                    tint = if (state.selfTimerSeconds > 0 || state.intervalRunning) KxAccent else Color(0xD9FFFFFF),
                    background = Color.Transparent,
                )
                if (image != null && !image.isPreview) {
                    KxIconButton(
                        icon = Icons.Outlined.Info,
                        contentDescription = "写真の詳細",
                        onClick = onShowDetails,
                        size = 40.dp,
                        iconSize = 19.dp,
                        tint = Color(0xD9FFFFFF),
                        background = Color.Transparent,
                    )
                }
            }
            ShutterButton(busy = busy, onClick = onCapture, size = 78.dp)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (state.captureCount > 0) {
                    Text(
                        "${state.captureCount} 枚",
                        color = Color(0xCCFFFFFF),
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Medium,
                        style = KxNumberStyle,
                    )
                }
            }
        }
    }
}

@Composable
private fun MonitorRightDock(
    state: UiState,
    busy: Boolean,
    image: ImageFrame?,
    zoom: Float,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomReset: () -> Unit,
    onShowDetails: () -> Unit,
    onOpenTimer: () -> Unit,
    onCapture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(end = 16.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier
                .width(76.dp)
                .clip(RoundedCornerShape(34.dp))
                .background(Color(0xD90A0C10))
                .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(34.dp))
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (image != null) {
                ZoomButtons(
                    vertical = true,
                    zoom = zoom,
                    onZoomIn = onZoomIn,
                    onZoomOut = onZoomOut,
                    onZoomReset = onZoomReset,
                )
                Spacer(Modifier.height(2.dp))
            }
            KxIconButton(
                icon = Icons.Outlined.Timer,
                contentDescription = "タイマー",
                onClick = onOpenTimer,
                size = 38.dp,
                iconSize = 19.dp,
                tint = if (state.selfTimerSeconds > 0 || state.intervalRunning) KxAccent else Color(0xD9FFFFFF),
                background = Color.Transparent,
            )
            if (image != null && !image.isPreview) {
                KxIconButton(
                    icon = Icons.Outlined.Info,
                    contentDescription = "写真の詳細",
                    onClick = onShowDetails,
                    size = 38.dp,
                    iconSize = 18.dp,
                    tint = Color(0xD9FFFFFF),
                    background = Color.Transparent,
                )
            }
            Spacer(Modifier.height(4.dp))
            ShutterButton(busy = busy, onClick = onCapture, size = 60.dp)
            if (state.captureCount > 0) {
                Text(
                    "${state.captureCount} 枚",
                    color = Color(0xCCFFFFFF),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Medium,
                    style = KxNumberStyle,
                )
            } else {
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}

@Composable
private fun ZoomButtons(
    vertical: Boolean,
    zoom: Float,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (vertical) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            ZoomButton("+", "ズームイン", enabled = zoom < 5.9f, onClick = onZoomIn)
            ZoomValue(zoom, onZoomReset)
            ZoomButton("−", "ズームアウト", enabled = zoom > 1.05f, onClick = onZoomOut)
        }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            ZoomButton("−", "ズームアウト", enabled = zoom > 1.05f, onClick = onZoomOut)
            ZoomValue(zoom, onZoomReset)
            ZoomButton("+", "ズームイン", enabled = zoom < 5.9f, onClick = onZoomIn)
        }
    }
}

@Composable
private fun ZoomValue(zoom: Float, onZoomReset: () -> Unit) {
    val canReset = zoom > 1.01f
    Box(
        Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(50))
            .clickable(enabled = canReset, role = Role.Button, onClick = onZoomReset)
            .semantics { contentDescription = "全体表示" }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "${(zoom * 100).roundToInt()}%",
            color = if (canReset) KxAccent else Color(0xB3FFFFFF),
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            style = KxNumberStyle,
        )
    }
}

@Composable
private fun ZoomButton(label: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (enabled) KxText else Color(0x4DFFFFFF),
            fontSize = 20.sp,
            fontWeight = FontWeight.Normal,
        )
    }
}

@Composable
private fun ShutterButton(
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 78.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(enabled = !busy, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "シャッター" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size)
                .border(3.dp, Color.White.copy(alpha = if (busy) 0.35f else 0.96f), CircleShape)
        )
        Box(
            Modifier
                .size(size - 14.dp)
                .background(Color.White.copy(alpha = if (busy) 0.35f else 1f), CircleShape)
        )
        if (busy) {
            CircularProgressIndicator(
                Modifier.size(size * 0.30f),
                color = Color(0xFF0A0B0F),
                strokeWidth = 2.5.dp,
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
