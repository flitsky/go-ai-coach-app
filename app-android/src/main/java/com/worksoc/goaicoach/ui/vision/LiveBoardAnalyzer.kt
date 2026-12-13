package com.worksoc.goaicoach.ui.vision

import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.core.graphics.scale
import com.worksoc.goaicoach.BuildConfig
import com.worksoc.goaicoach.shared.vision.PointF2D
import com.worksoc.goaicoach.vision.ArrayPixelSource
import com.worksoc.goaicoach.vision.BoardLocator
import com.worksoc.goaicoach.vision.BoardSteadiness
import com.worksoc.goaicoach.vision.ScanStability
import kotlin.math.roundToInt

/**
 * 미리보기 프레임 하나에서 찾은 판 — 품질·위치 후보([candidate])와 화면 방향으로 돌린 분석 프레임 크기([frameWidth], [frameHeight]).
 */
internal class LiveSighting(
    val candidate: BoardSteadiness.Candidate,
    val frameWidth: Int,
    val frameHeight: Int,
)

/**
 * 라이브 카메라(백로그 #263 단계 4 · 고도화) — 미리보기와 같은 비율의 프레임에서 판을 찾고 품질 지표를 함께 잰다.
 *
 * 촬영본과 **같은 격자 찾기**([BoardLocator])를 쓰되, 라이브에서 격자가 1칸 이하로 무너지지 않도록 긴 변을 [LiveMaxDim]px로
 * 맞춘다(기존 360px에서는 세로 4:3 프레임 폭이 270px라 19줄 한 칸이 10px 아래로 떨어져 요동쳤다).
 * 원근 펴기(OpenCV)는 프레임마다 돌리기엔 무거워 찍은 뒤 정밀 인식에서 한다.
 * 찾은 판에 대해 격자 바깥 이어짐([BoardLocator.continuation])과 사방 여백([ScanStability.showsMarginAllAround])을 함께 재서
 * [BoardSteadiness] 품질 게이트가 부분 조각·오검출을 즉시 걸러내고 고품질 판은 빠르게 자동 촬영할 수 있게 한다.
 * 프레임이 밀리면 CameraX가 최신 것만 남긴다(`STRATEGY_KEEP_ONLY_LATEST`).
 */
internal class LiveBoardAnalyzer(private val onResult: (LiveSighting?) -> Unit) : ImageAnalysis.Analyzer {
    internal companion object {
        /**
         * 라이브 판 찾기 긴 변(px). 세로 4:3 분석 프레임(480×640)에서 360×480으로 줄어들어
         * 19줄 바둑판이 화면 폭의 65~80%를 차지할 때 한 칸이 13~16px로 유지된다.
         */
        const val LiveMaxDim = 480
    }

    /** 촬영 중에는 끈다 — 사진을 찍는 동안 CPU를 나눠 쓰지 않게. */
    @Volatile var enabled: Boolean = true

    override fun analyze(image: ImageProxy) {
        image.use { frame ->
            if (!enabled) return
            val started = SystemClock.elapsedRealtime()
            val upright = runCatching { frame.toBitmap().rotate(frame.imageInfo.rotationDegrees) }
                .onFailure { if (BuildConfig.DEBUG) Log.w("LiveBoard", "프레임을 비트맵으로 못 바꿨다(${frame.format} ${frame.width}x${frame.height})", it) }
                .getOrNull() ?: return
            val w = upright.width
            val h = upright.height
            // 라이브는 판의 자리·품질만 안정적으로 잡으면 된다 — 긴 변 [LiveMaxDim]px로 줄여 찾는다(정밀 인식은 찍은 사진으로 한다).
            val f = minOf(1f, LiveMaxDim.toFloat() / maxOf(w, h))
            val small = if (f < 1f) upright.scale((w * f).roundToInt(), (h * f).roundToInt()) else upright
            val pixels = ArrayPixelSource.fromBitmap(small)
            val located = runCatching { BoardLocator.locate(pixels) }.getOrNull()
            val sighting = located?.let { board ->
                val continuation = runCatching { BoardLocator.continuation(pixels, board.corners, board.boardSize) }.getOrDefault(1f)
                val hasMargin = ScanStability.showsMarginAllAround(board.corners, board.boardSize, small.width, small.height)
                val normalized = board.corners.toList().map { PointF2D(it.x / small.width, it.y / small.height) }
                val candidate = BoardSteadiness.Candidate(
                    corners = normalized,
                    boardSize = board.boardSize.value,
                    confidence = board.confidence,
                    continuation = continuation,
                    hasMargin = hasMargin,
                )
                LiveSighting(candidate = candidate, frameWidth = w, frameHeight = h)
            }
            // 속도는 에뮬레이터로 판단하지 않는다(함정 86) — 폰에서 이 줄로 잰다: adb logcat -s LiveBoard
            if (BuildConfig.DEBUG) {
                val elapsed = SystemClock.elapsedRealtime() - started
                val detail = sighting?.candidate?.let { c ->
                    "판 ${c.boardSize}줄 conf=${"%.2f".format(c.confidence)} cont=${"%.2f".format(c.continuation)} " +
                        "area=${"%.2f".format(BoardSteadiness.areaOf(c.corners))} margin=${c.hasMargin} " +
                        "ok=${BoardSteadiness.isAcceptable(c)} hq=${BoardSteadiness.isHighQuality(c)}"
                } ?: "없음"
                Log.d("LiveBoard", "${w}x$h->${small.width}x${small.height} $detail ${elapsed}ms")
            }
            onResult(sighting)
        }
    }
}
