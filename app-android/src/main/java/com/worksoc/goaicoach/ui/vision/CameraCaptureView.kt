package com.worksoc.goaicoach.ui.vision

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraControl
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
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
import com.worksoc.goaicoach.vision.GuideCrop
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay

/**
 * 바둑판 촬영 화면 — 3:4(세로 4:3) 뷰포트에 사각형 가이드선을 표시하고,
 * 촬영 직후 가이드 바깥 영역을 [GuideCrop]으로 잘라낸 고해상도 정사각 이미지를 분석 파이프라인으로 넘긴다.
 *
 * 전체 화면 확대(FILL_CENTER)로 보일 때의 화각 왜곡과 배경 잡음(책상·모니터 테두리 등)을 없애
 * 사용자 직관성과 판 찾기(OpenCV 원근/격자 · BoardLocator) 정확도를 함께 높인다(2026-12-14).
 */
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

    // 갤러리 이미지 선택기 — 이미 저장된 사진은 임의로 자르지 않고 원본 그대로 분석한다.
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        // ⚠️ EXIF 회전 + 긴 변 2048px로 줄여 읽는다(백로그 #210) — 원본 그대로는 옆으로 눕거나 메모리가 모자란다.
        val photo = uri?.let { BoardPhotoDecoder.decode(context, it) ?: run { failure = text.photoLoadFailed; null } }
        if (photo != null) onPhotoCaptured(photo)
    }

    val fourByThree = remember {
        ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .build()
    }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setResolutionSelector(fourByThree)
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }

    var isCapturing by remember { mutableStateOf(false) }
    var focusIndicator by remember { mutableStateOf<Offset?>(null) }
    var focusTapSeq by remember { mutableIntStateOf(0) }
    val currentOnPhotoCaptured by rememberUpdatedState(onPhotoCaptured)
    // ⚠️ 사진 변환(toBitmap·회전·가이드 크롭·축소)을 메인 스레드에서 하지 않는다 — 1200만 화소를 돌리는 동안 화면이 멎었다.
    val captureExecutor = remember { Executors.newSingleThreadExecutor() }

    // 탭 초점 링은 짧은 피드백 후 스스로 사라진다(함정 103 — 끝없는 애니메이션 금지).
    LaunchedEffect(focusTapSeq) {
        if (focusTapSeq > 0) {
            delay(FocusIndicatorMillis)
            focusIndicator = null
        }
    }

    fun pickPhoto() {
        failure = null
        galleryLauncher.launch("image/*")
    }

    fun triggerFocus(offset: Offset) {
        val previewView = camera.previewView ?: return
        val control = camera.control ?: return
        val point = previewView.meteringPointFactory.createPoint(offset.x, offset.y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        runCatching { control.startFocusAndMetering(action) }
        focusIndicator = offset
        focusTapSeq += 1
    }

    fun capture() {
        if (isCapturing) return
        failure = null
        isCapturing = true
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val main = ContextCompat.getMainExecutor(context)
        imageCapture.takePicture(
            captureExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bmp = runCatching {
                        image.use {
                            val upright = it.toBitmap().rotate(it.imageInfo.rotationDegrees)
                            val cropped = GuideCrop.crop(upright, previewAspectRatio = PreviewAspectRatio)
                            BoardPhotoDecoder.limit(cropped)
                        }
                    }.getOrNull()
                    main.execute {
                        if (camera.disposed) return@execute // 찍는 사이 화면을 떠났다 — 늦게 온 사진으로 다시 열지 않는다
                        isCapturing = false
                        if (bmp != null) {
                            currentOnPhotoCaptured(bmp)
                        } else {
                            failure = text.captureFailed
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    main.execute {
                        if (camera.disposed) return@execute
                        isCapturing = false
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
            camera.control = null
            camera.previewView = null
            runCatching { camera.provider?.unbindAll() }
            captureExecutor.shutdown()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VisionPalette.Backdrop)
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. 상단 헤더 (닫기 버튼 · 가이드 안내 · 빠른 버튼)
        Row(
            modifier = Modifier
                .fillMaxWidth()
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
                text = if (isCapturing) text.capturing else text.captureHint,
                style = MaterialTheme.typography.bodySmall,
                color = VisionPalette.OnBackdrop,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = AppSpacing.Space12)
                    .background(VisionPalette.EditorBackdrop, RoundedCornerShape(AppRadius.Corner8))
                    .padding(horizontal = AppSpacing.Space10, vertical = AppSpacing.Space6),
            )
            // 빠른 버튼 묶음(#270) — 어두운 카메라 바탕이라 이 화면의 글자색으로 그린다. 핀 맞춤·고치기 단계는 판을 가득 쓰는 편집 화면이라 두지 않았다.
            AppQuickActions(tint = VisionPalette.OnBackdrop)
        }

        // 2. 가운데 3:4(세로 4:3) 카메라 프리뷰 영역 + 정사각형 가이드선
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            if (hasCameraPermission) {
                val previewWidth = minOf(maxWidth, maxHeight * PreviewAspectRatio)
                val previewHeight = previewWidth / PreviewAspectRatio

                Box(
                    modifier = Modifier
                        .size(width = previewWidth, height = previewHeight)
                        .clipToBounds()
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                if (!isCapturing) triggerFocus(offset)
                            }
                        },
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            val previewView = PreviewView(ctx).apply {
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                            }
                            camera.previewView = previewView
                            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                            cameraProviderFuture.addListener({
                                // 카메라가 준비되기 전에 화면을 닫았으면 걸지 않는다 — 걸면 액티비티 수명에 묶여 다른 화면에서도 카메라가 켜진다.
                                if (camera.disposed) return@addListener
                                val cameraProvider = cameraProviderFuture.get()
                                camera.provider = cameraProvider
                                val preview = Preview.Builder()
                                    .setResolutionSelector(fourByThree)
                                    .build()
                                    .also { it.surfaceProvider = previewView.surfaceProvider }
                                val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                                runCatching {
                                    cameraProvider.unbindAll()
                                    val bound = cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, imageCapture)
                                    camera.control = bound.cameraControl
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                            previewView
                        },
                    )

                    // 정사각형 가이드 프레임 (바깥 어두운 크롭 마스크 + 3×3 보조격자 + 4모서리 골드 브래킷 + 탭 초점 링)
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val boxSize = minOf(size.width, size.height) * GuideCrop.GuideWidthFraction
                        val left = (size.width - boxSize) / 2f
                        val top = (size.height - boxSize) / 2f
                        val right = left + boxSize
                        val bottom = top + boxSize

                        // 바깥 영역(촬영 시 잘려 나가는 배경)을 어둡게 눌러 촬영 영역을 직관적으로 구분한다.
                        val scrim = VisionPalette.Backdrop.copy(alpha = 0.54f)
                        drawRect(color = scrim, topLeft = Offset.Zero, size = Size(size.width, top))
                        drawRect(color = scrim, topLeft = Offset(0f, bottom), size = Size(size.width, (size.height - bottom).coerceAtLeast(0f)))
                        drawRect(color = scrim, topLeft = Offset(0f, top), size = Size(left, boxSize))
                        drawRect(color = scrim, topLeft = Offset(right, top), size = Size((size.width - right).coerceAtLeast(0f), boxSize))

                        // 수평·수직 정렬용 연한 3×3 보조격자와 중앙 기준점
                        val gridColor = VisionPalette.OnBackdrop.copy(alpha = 0.24f)
                        val gridStroke = 1.dp.toPx()
                        val third = boxSize / 3f
                        for (i in 1..2) {
                            val x = left + third * i
                            val y = top + third * i
                            drawLine(gridColor, Offset(x, top), Offset(x, bottom), gridStroke)
                            drawLine(gridColor, Offset(left, y), Offset(right, y), gridStroke)
                        }
                        drawCircle(
                            color = VisionPalette.OnBackdrop.copy(alpha = 0.35f),
                            radius = 2.5.dp.toPx(),
                            center = Offset(left + boxSize / 2f, top + boxSize / 2f),
                        )

                        // 가이드 사각형 테두리
                        drawRect(
                            color = VisionPalette.Guide.copy(alpha = 0.85f),
                            topLeft = Offset(left, top),
                            size = Size(boxSize, boxSize),
                            style = Stroke(width = 2.dp.toPx()),
                        )

                        // 4개 귀(모서리) 강조 브래킷
                        val cornerLen = 28.dp.toPx()
                        val cornerStroke = 4.dp.toPx()
                        val gold = VisionPalette.GuideHighlight
                        // 좌상
                        drawLine(gold, Offset(left, top), Offset(left + cornerLen, top), cornerStroke, cap = StrokeCap.Round)
                        drawLine(gold, Offset(left, top), Offset(left, top + cornerLen), cornerStroke, cap = StrokeCap.Round)
                        // 우상
                        drawLine(gold, Offset(right, top), Offset(right - cornerLen, top), cornerStroke, cap = StrokeCap.Round)
                        drawLine(gold, Offset(right, top), Offset(right, top + cornerLen), cornerStroke, cap = StrokeCap.Round)
                        // 좌하
                        drawLine(gold, Offset(left, bottom), Offset(left + cornerLen, bottom), cornerStroke, cap = StrokeCap.Round)
                        drawLine(gold, Offset(left, bottom), Offset(left, bottom - cornerLen), cornerStroke, cap = StrokeCap.Round)
                        // 우하
                        drawLine(gold, Offset(right, bottom), Offset(right - cornerLen, bottom), cornerStroke, cap = StrokeCap.Round)
                        drawLine(gold, Offset(right, bottom), Offset(right, bottom - cornerLen), cornerStroke, cap = StrokeCap.Round)

                        // 탭 초점 피드백 링
                        focusIndicator?.let { tap ->
                            drawCircle(
                                color = VisionPalette.GuideHighlight.copy(alpha = 0.9f),
                                radius = 26.dp.toPx(),
                                center = tap,
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        }
                    }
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

            failure?.let { message ->
                Text(
                    text = message,
                    color = VisionPalette.OnBackdrop,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = AppSpacing.Space12)
                        .background(VisionPalette.Backdrop.copy(alpha = 0.78f), RoundedCornerShape(AppRadius.Corner8))
                        .clickable { failure = null }
                        .padding(horizontal = AppSpacing.Space12, vertical = AppSpacing.Space8),
                )
            }
        }

        // 3. 하단 조작 패널 (갤러리 버튼, 촬영 셔터 버튼)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = AppSpacing.Space20),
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

            // 셔터 촬영 버튼
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(VisionPalette.OnBackdrop.copy(alpha = 0.3f))
                    .padding(AppSpacing.Space6)
                    .clip(CircleShape)
                    .background(if (isCapturing) VisionPalette.ShutterBusy else VisionPalette.OnBackdrop)
                    .clickable(enabled = hasCameraPermission && !isCapturing) { capture() },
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

            // 우측 여백 균형용 빈 공간
            Spacer(modifier = Modifier.width(64.dp))
        }
    }
}

/** 세로 4:3 프리뷰 비율(가로 ÷ 세로). CameraX `RATIO_4_3` 세로 스트림과 1:1로 맞춘다. */
private const val PreviewAspectRatio = 3f / 4f

private const val FocusIndicatorMillis = 850L

/** 화면이 붙잡은 카메라 — 떠날 때 놓으려고, 탭 초점 제어에 쓰려고 든다. */
private class BoundCamera {
    var provider: ProcessCameraProvider? = null
    var control: CameraControl? = null
    var previewView: PreviewView? = null
    var disposed: Boolean = false
}

internal fun Bitmap.rotate(degrees: Int): Bitmap {
    if (degrees == 0) return this
    val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
}
