package com.worksoc.goaicoach.vision

import com.worksoc.goaicoach.shared.vision.BoardCornerPoints
import com.worksoc.goaicoach.shared.vision.PointF2D
import com.worksoc.goaicoach.ui.vision.LiveBoardAnalyzer
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * 라이브 카메라는 프레임을 긴 변 [LiveBoardAnalyzer.LiveMaxDim]px로 줄여 판을 찾고 품질 게이트([BoardSteadiness.isAcceptable])를 통과시킨다
 * (백로그 #263 · 고도화). 그 크기에서 기준 이미지 5종을 정확히 찾고 품질 게이트까지 통과하는가 확인한다.
 *
 * 라이브에서는 사용자가 판으로 화면을 채운다 — 그래서 기준 이미지를 **판 둘레로 잘라**(판이 폭·높이의 약 75%) 줄인다.
 */
class LiveLocateScaleTest {

    @Test
    fun boardsAreFoundAtLiveResolutionAndPassQualityGate() {
        val failures = mutableListOf<String>()
        var anyImage = false
        val targetDim = LiveBoardAnalyzer.LiveMaxDim.toFloat()
        BoardPhotoFixture.all().forEach { f ->
            val img = f.image ?: return@forEach
            anyImage = true
            // 판 둘레로 자른다 — 판이 잘린 사진의 약 75%가 되게(사방으로 판 폭의 1/6씩), 사진 밖은 판 밖 회색으로.
            val xs = f.corners.toList().map { it.x }
            val ys = f.corners.toList().map { it.y }
            val margin = maxOf(xs.max() - xs.min(), ys.max() - ys.min()) / 6f
            val left = xs.min() - margin
            val top = ys.min() - margin
            val cropW = xs.max() - xs.min() + 2 * margin
            val cropH = ys.max() - ys.min() + 2 * margin
            val factor = targetDim / max(cropW, cropH)
            val w = (cropW * factor).roundToInt()
            val h = (cropH * factor).roundToInt()
            val small = ArrayPixelSource(w, h, IntArray(w * h) { i ->
                val sx = left + (i % w + 0.5f) / factor
                val sy = top + (i / w + 0.5f) / factor
                if (sx < 0 || sy < 0 || sx > img.width - 1 || sy > img.height - 1) 0xFF8A8A8A.toInt() else BoardWarp.sampleBilinear(img, sx - 0.5f, sy - 0.5f)
            })
            val located = BoardLocator.locate(small)
            fun moved(p: PointF2D) = PointF2D((p.x - left) * factor, (p.y - top) * factor)
            val answer = BoardCornerPoints(moved(f.corners.topLeft), moved(f.corners.topRight), moved(f.corners.bottomRight), moved(f.corners.bottomLeft))
            val cell = hypot(answer.topRight.x - answer.topLeft.x, answer.topRight.y - answer.topLeft.y) / (f.boardSize.value - 1)
            val error = located?.corners?.toList()?.zip(answer.toList())?.maxOf { (p, q) -> hypot(p.x - q.x, p.y - q.y) }?.div(cell)
            val candidate = located?.let { board ->
                BoardSteadiness.Candidate(
                    corners = board.corners.toList().map { PointF2D(it.x / small.width, it.y / small.height) },
                    boardSize = board.boardSize.value,
                    confidence = board.confidence,
                    continuation = BoardLocator.continuation(small, board.corners, board.boardSize),
                    hasMargin = ScanStability.showsMarginAllAround(board.corners, board.boardSize, small.width, small.height),
                )
            }
            println(
                "${f.key} ${w}x$h: " + if (located == null || candidate == null) {
                    "못 찾음"
                } else {
                    "모서리 오차 ${"%.2f".format(error)}칸 · ${located.boardSize.value}줄 · " +
                        "conf=${"%.2f".format(candidate.confidence)} cont=${"%.2f".format(candidate.continuation)} " +
                        "margin=${candidate.hasMargin} ok=${BoardSteadiness.isAcceptable(candidate)} hq=${BoardSteadiness.isHighQuality(candidate)}"
                },
            )
            if (located == null || candidate == null || located.boardSize != f.boardSize || error!! > 0.75f || !BoardSteadiness.isAcceptable(candidate)) {
                failures += "${f.key} ${LiveBoardAnalyzer.LiveMaxDim}px에서 판 인식 또는 품질 게이트 실패"
            }
        }
        assumeTrue("기준 이미지가 없다 — scripts/fetch-board-photo-fixtures.sh", anyImage)
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}
