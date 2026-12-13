package com.worksoc.goaicoach.ui.vision

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.os.SystemClock
import android.util.Size as AndroidSize
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.worksoc.goaicoach.ui.designsystem.AppRadius
import com.worksoc.goaicoach.ui.designsystem.AppSpacing
import com.worksoc.goaicoach.ui.designsystem.VisionPalette
import com.worksoc.goaicoach.ui.l10n.LocalUiStrings
import com.worksoc.goaicoach.ui.l10n.boardScanStringsFor
import com.worksoc.goaicoach.ui.quickactions.AppQuickActions
import com.worksoc.goaicoach.vision.BoardPhotoDecoder
import com.worksoc.goaicoach.vision.BoardSteadiness
import java.util.concurrent.Executors
import kotlin.math.hypot

@Composable
internal fun CameraCaptureView(
    onPhotoCaptured: (Bitmap) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val text = boardScanStringsFor(LocalUiStrings.current.language)
    // 촬영·불러오기 실패를 조용히 삼키지 않는다 — 옛 화면은 셔터를 눌러도 아무 일이 없는 것처럼 보였다.
    var failure by remember { mutableStateOf<String?>(null) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        hasCameraPermission = isGranted
    }

    val camera = remember { BoundCamera() }

    // 갤러리 이미지 선택기
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        // ⚠️ EXIF 회전 + 긴 변 2048px로 줄여 읽는다(백로그 #210) — 원본 그대로는 옆으로 눕거나 메모리가 모자란다.
        val photo = uri?.let { BoardPhotoDecoder.decode(context, it) ?: run { failure = text.photoLoadFailed; null } }
        if (photo != null) onPhotoCaptured(photo) else camera.analyzer?.enabled = true // 고르지 않고 돌아왔다 — 라이브를 다시 켠다
    }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }

    var isCapturing by remember { mutableStateOf(false) }
    val currentOnPhotoCaptured by rememberUpdatedState(onPhotoCaptured)

    // ── 라이브 카메라(#263 단계 4 · 고도화): 품질 게이트·스무딩을 거쳐 안정되면 즉시 자동 촬영한다 ──
    var liveSnapshot by remember { mutableStateOf(BoardSteadiness.Snapshot.Empty) }
    var liveFrameSize by remember { mutableStateOf<AndroidSize?>(null) }
    val steadiness = remember { BoardSteadiness() }
    // ⚠️ 사진 변환(toBitmap·회전·축소)을 메인 스레드에서 하지 않는다 — 1200만 화소를 돌리는 동안 화면이 멎었다.
    val captureExecutor = remember { Executors.newSingleThreadExecutor() }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    // 사진첩을 고르는 동안은 라이브 판정을 멈춘다 — 선택 창은 카메라 화면을 다 가리지 않아 카메라가 계속 돈다. 판을 비춘 채 사진첩을
    // 열면 고르는 사이에 자동 촬영이 끼어들 수 있었다(에뮬레이터: 선택 창 뒤에서 「판을 찾았어요」).
    fun pickPhoto() {
        camera.analyzer?.enabled = false
        steadiness.reset()
        liveSnapshot = BoardSteadiness.Snapshot.Empty
        liveFrameSize = null
        galleryLauncher.launch("image/*")
    }

    fun capture() {
        if (isCapturing) return
        isCapturing = true
        camera.analyzer?.enabled = false
        val main = ContextCompat.getMainExecutor(context)
        imageCapture.takePicture(
            captureExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bmp = runCatching { image.use { BoardPhotoDecoder.limit(it.toBitmap().rotate(it.imageInfo.rotationDegrees)) } }.getOrNull()
                    main.execute {
                        if (camera.disposed) return@execute // 찍는 사이 화면을 떠났다 — 늦게 온 사진으로 다시 열지 않는다
                        isCapturing = false
                        if (bmp != null) {
                            currentOnPhotoCaptured(bmp)
                        } else {
                            camera.analyzer?.enabled = true
                            failure = text.captureFailed
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    main.execute {
                        if (camera.disposed) return@execute
                        isCapturing = false
                        camera.analyzer?.enabled = true
                        steadiness.reset()
                        liveSnapshot = BoardSteadiness.Snapshot.Empty
                        failure = text.captureFailed
                    }
                }
            },
        )
    }

    // 화면을 떠나면 카메라를 놓는다 — 액티비티 수명에 묶여 있어서, 놓지 않으면 핀·보정 화면에서도 카메라가 켜져 있었다.
    DisposableEffect(Unit) {
        onDispose {
            camera.disposed = true
            camera.analyzer?.enabled = false
            runCatching { camera.provider?.unbindAll() }
            analysisExecutor.shutdown()
            captureExecutor.shutdown()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VisionPalette.Backdrop),
    ) {
        if (hasCameraPermission) {
            // CameraX 프리뷰
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val previewView = PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener({
                        // 카메라가 준비되기 전에 화면을 닫았으면 걸지 않는다 — 걸면 액티비티 수명에 묶여 다른 화면에서도 카메라가 켜진다.
                        if (camera.disposed) return@addListener
                        val cameraProvider = cameraProviderFuture.get()
                        camera.provider = cameraProvider
                        // 미리보기와 분석을 **같은 4:3**으로 — 그래야 분석 프레임의 좌표를 미리보기 위에 그대로 옮겨 그릴 수 있다.
                        val fourByThree = ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                            .build()
                        val preview = Preview.Builder().setResolutionSelector(fourByThree).build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val main = ContextCompat.getMainExecutor(ctx)
                        val analyzer = LiveBoardAnalyzer { found ->
                            main.execute {
                                // 끈 뒤에 도착한 프레임(분석 중이던 것)도 버린다 — 사진첩을 고르는 중이거나 찍는 중이다.
                                if (camera.disposed || isCapturing || camera.analyzer?.enabled == false) return@execute
                                if (found != null) {
                                    liveFrameSize = AndroidSize(found.frameWidth, found.frameHeight)
                                }
                                val snapshot = steadiness.feed(found?.candidate, SystemClock.uptimeMillis())
                                liveSnapshot = snapshot
                                if (snapshot.state == BoardSteadiness.State.Steady) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    capture()
                                }
                            }
                        }
                        camera.analyzer = analyzer
                        val analysis = ImageAnalysis.Builder()
                            .setResolutionSelector(
                                ResolutionSelector.Builder()
                                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                                    .setResolutionStrategy(
                                        ResolutionStrategy(AndroidSize(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
                                    )
                                    .build(),
                            )
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                            .build()
                            .also { it.setAnalyzer(analysisExecutor, analyzer) }
                        val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                        // 미리보기 + 촬영 + 분석 셋을 함께 못 거는 기기도 있다 — 그때는 라이브 없이 예전처럼 셔터만.
                        runCatching {
                            cameraProvider.unbindAll()
                            cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, imageCapture, analysis)
                        }.recoverCatching {
                            camera.analyzer = null
                            cameraProvider.unbindAll()
                            cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, imageCapture)
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                },
            )

            // 라이브로 찾은 판이 있으면 스무딩된 테두리와 락온 진행 게이지를, 없으면 정사각형 안내선을 그린다.
            Canvas(modifier = Modifier.fillMaxSize()) {
                val corners = liveSnapshot.displayCorners
                val frame = liveFrameSize
                if (corners != null && frame != null) {
                    // 미리보기는 FILL_CENTER — 4:3 프레임을 화면에 꽉 채우고 넘치는 쪽을 가운데로 자른다.
                    val scale = maxOf(size.width / frame.width, size.height / frame.height)
                    val ox = (size.width - frame.width * scale) / 2f
                    val oy = (size.height - frame.height * scale) / 2f
                    val pts = corners.map { Offset(it.x * frame.width * scale + ox, it.y * frame.height * scale + oy) }
                    val outline = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        pts.drop(1).forEach { lineTo(it.x, it.y) }
                        close()
                    }
                    val progress = liveSnapshot.lockProgress
                    val lockedAccent = liveSnapshot.state == BoardSteadiness.State.Steady ||
                        liveSnapshot.highQuality ||
                        progress >= 0.7f
                    val baseColor = if (lockedAccent) VisionPalette.GuideHighlight else VisionPalette.Guide
                    drawPath(outline, color = baseColor.copy(alpha = 0.12f + 0.10f * progress))
                    drawPath(outline, color = baseColor.copy(alpha = 0.65f), style = Stroke(width = 2.5.dp.toPx()))
                    drawQuadProgressPerimeter(
                        pts = pts,
                        progress = progress,
                        color = VisionPalette.GuideHighlight,
                        strokeWidth = 4.dp.toPx(),
                    )
                    drawQuadCornerBrackets(
                        pts = pts,
                        color = VisionPalette.GuideHighlight,
                        strokeWidth = 4.dp.toPx(),
                    )
                    return@Canvas
                }
                val boxWidth = size.width * 0.85f
                val left = (size.width - boxWidth) / 2f
                val top = (size.height - boxWidth) / 2.3f

                // 가이드라인 사각형 테두리
                drawRect(
                    color = VisionPalette.Guide,
                    topLeft = Offset(left, top),
                    size = Size(boxWidth, boxWidth),
                    style = Stroke(width = 2.5.dp.toPx()),
                )

                // 4개 귀 화점/코너 강조 표시
                val cornerLen = 24.dp.toPx()
                val cornerStroke = 4.dp.toPx()
                val goldColor = VisionPalette.GuideHighlight

                // 좌상
                drawLine(goldColor, Offset(left, top), Offset(left + cornerLen, top), cornerStroke)
                drawLine(goldColor, Offset(left, top), Offset(left, top + cornerLen), cornerStroke)
                // 우상
                drawLine(goldColor, Offset(left + boxWidth, top), Offset(left + boxWidth - cornerLen, top), cornerStroke)
                drawLine(goldColor, Offset(left + boxWidth, top), Offset(left + boxWidth, top + cornerLen), cornerStroke)
                // 좌하
                drawLine(goldColor, Offset(left, top + boxWidth), Offset(left + cornerLen, top + boxWidth), cornerStroke)
                drawLine(goldColor, Offset(left, top + boxWidth), Offset(left, top + boxWidth - cornerLen), cornerStroke)
                // 우하
                drawLine(goldColor, Offset(left + boxWidth, top + boxWidth), Offset(left + boxWidth - cornerLen, top + boxWidth), cornerStroke)
                drawLine(goldColor, Offset(left + boxWidth, top + boxWidth), Offset(left + boxWidth, top + boxWidth - cornerLen), cornerStroke)
            }
        } else {
            // 권한을 묻기 전에도, 거부한 뒤에도 같은 안내 화면 — 시스템 창은 아래 「권한 허용하기」로만 뜬다(QA-20, 2026-11-23).
            // 들어오자마자 묻는 효과를 되살리지 말 것(설명 없이 창이 먼저 뜬다 · 거부한 사람에게 들어올 때마다 다시 묻는다).
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(AppSpacing.Space24),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = text.cameraPermissionNeeded,
                    style = MaterialTheme.typography.titleMedium,
                    color = VisionPalette.OnBackdrop,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 26.sp,
                )
                Spacer(modifier = Modifier.height(AppSpacing.Space16))
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    shape = RoundedCornerShape(AppRadius.Corner8),
                ) {
                    Text(text.grantPermission)
                }
                Spacer(modifier = Modifier.height(AppSpacing.Space12))
                OutlinedButton(
                    onClick = { pickPhoto() },
                    shape = RoundedCornerShape(AppRadius.Corner8),
                ) {
                    Text(text.loadFromGallery, color = VisionPalette.OnBackdrop)
                }
            }
        }

        // 상단 헤더 (닫기 버튼 및 팁 안내)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                // targetSdk 36부터 앱이 상태 표시줄 밑까지 그린다 — 닫기·안내가 시계·아이콘에 깔리지 않게(#263에서 안내가 길어지며 드러났다).
                .statusBarsPadding()
                .padding(horizontal = AppSpacing.Space16, vertical = AppSpacing.Space12),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onClose,
                shape = RoundedCornerShape(AppRadius.Corner8),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = VisionPalette.OnBackdrop),
            ) {
                Text(text.close)
            }

            Text(
                text = when {
                    !hasCameraPermission -> text.captureHint
                    isCapturing -> text.liveCapturing
                    liveSnapshot.state == BoardSteadiness.State.Searching -> text.liveSearching
                    else -> text.liveFound
                },
                style = MaterialTheme.typography.bodySmall,
                color = VisionPalette.OnBackdrop,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(start = AppSpacing.Space12)
                    .background(VisionPalette.Backdrop.copy(alpha = 0.55f), RoundedCornerShape(AppRadius.Corner8))
                    .padding(horizontal = AppSpacing.Space10, vertical = AppSpacing.Space6),
            )
            // 빠른 버튼 묶음(#270) — 어두운 카메라 바탕이라 이 화면의 글자색으로 그린다. 핀 맞춤·고치기 단계는 판을 가득 쓰는 편집 화면이라 두지 않았다.
            AppQuickActions(tint = VisionPalette.OnBackdrop)
        }

        failure?.let { message ->
            Text(
                text = message,
                color = VisionPalette.OnBackdrop,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 128.dp)
                    .background(VisionPalette.Backdrop.copy(alpha = 0.7f), RoundedCornerShape(AppRadius.Corner8))
                    .clickable { failure = null }
                    .padding(horizontal = AppSpacing.Space12, vertical = AppSpacing.Space8),
            )
        }

        // 하단 조작 패널 (갤러리 버튼, 촬영 셔터 버튼)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 36.dp)
                .align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 갤러리 불러오기 버튼
            OutlinedButton(
                onClick = { pickPhoto() },
                shape = RoundedCornerShape(AppRadius.Corner8),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = VisionPalette.OnBackdrop),
            ) {
                Text(text.gallery)
            }

            // 셔터 촬영 버튼 (+ 라이브 락온 원형 진행 링)
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(VisionPalette.OnBackdrop.copy(alpha = 0.3f))
                    .clickable(enabled = hasCameraPermission && !isCapturing) { capture() },
                contentAlignment = Alignment.Center,
            ) {
                if (liveSnapshot.state != BoardSteadiness.State.Searching && !isCapturing) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = 3.5.dp.toPx()
                        drawArc(
                            color = VisionPalette.GuideHighlight,
                            startAngle = -90f,
                            sweepAngle = 360f * liveSnapshot.lockProgress.coerceIn(0f, 1f),
                            useCenter = false,
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = Size(size.width - stroke, size.height - stroke),
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(AppSpacing.Space6)
                        .clip(CircleShape)
                        .background(if (isCapturing) VisionPalette.ShutterBusy else VisionPalette.OnBackdrop),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isCapturing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = VisionPalette.ShutterProgress,
                            strokeWidth = 3.dp,
                        )
                    }
                }
            }

            // 우측 여백 균형용 빈 공간
            Spacer(modifier = Modifier.width(64.dp))
        }
    }
}

/** 화면이 붙잡은 카메라 — 떠날 때 놓으려고, 라이브 분석을 촬영 중에 끄려고 든다. */
private class BoundCamera {
    var provider: ProcessCameraProvider? = null
    var analyzer: LiveBoardAnalyzer? = null
    var disposed: Boolean = false
}

/** 검출된 사각형 테두리를 따라 자동 촬영 락온 진행도([progress] 0~1)를 그린다. */
private fun DrawScope.drawQuadProgressPerimeter(
    pts: List<Offset>,
    progress: Float,
    color: Color,
    strokeWidth: Float,
) {
    val clamped = progress.coerceIn(0f, 1f)
    if (pts.size != 4 || clamped <= 0f) return
    val edgeLengths = FloatArray(4) { i ->
        val a = pts[i]
        val b = pts[(i + 1) % 4]
        hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
    }
    var remaining = edgeLengths.sum() * clamped
    val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
    val path = Path().apply {
        moveTo(pts[0].x, pts[0].y)
        for (i in 0 until 4) {
            if (remaining <= 0f) break
            val len = edgeLengths[i]
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            if (len <= 1e-3f) continue
            if (remaining >= len) {
                lineTo(b.x, b.y)
                remaining -= len
            } else {
                val t = remaining / len
                lineTo(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                remaining = 0f
            }
        }
    }
    drawPath(path, color = color, style = stroke)
}

/** 검출된 사각형 네 모서리에 인접 변 방향의 강조 브래킷을 그린다. */
private fun DrawScope.drawQuadCornerBrackets(
    pts: List<Offset>,
    color: Color,
    strokeWidth: Float,
) {
    if (pts.size != 4) return
    val frac = 0.12f
    for (i in 0 until 4) {
        val curr = pts[i]
        val prev = pts[(i + 3) % 4]
        val next = pts[(i + 1) % 4]
        val p1 = Offset(curr.x + (prev.x - curr.x) * frac, curr.y + (prev.y - curr.y) * frac)
        val p2 = Offset(curr.x + (next.x - curr.x) * frac, curr.y + (next.y - curr.y) * frac)
        drawLine(color = color, start = curr, end = p1, strokeWidth = strokeWidth, cap = StrokeCap.Round)
        drawLine(color = color, start = curr, end = p2, strokeWidth = strokeWidth, cap = StrokeCap.Round)
    }
}

internal fun Bitmap.rotate(degrees: Int): Bitmap {
    if (degrees == 0) return this
    val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
}
