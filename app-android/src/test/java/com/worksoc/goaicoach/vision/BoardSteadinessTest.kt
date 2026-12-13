package com.worksoc.goaicoach.vision

import com.worksoc.goaicoach.shared.vision.PointF2D
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 라이브 카메라의 품질 게이트·IoU 안정화·스무딩·고속 자동 촬영 판정(백로그 #263 고도화).
 */
class BoardSteadinessTest {
    private fun quad(dx: Float = 0f, dy: Float = 0f, scale: Float = 1f): List<PointF2D> {
        val cx = 0.5f + dx
        val cy = 0.5f + dy
        val hw = 0.4f * scale
        val hh = 0.3f * scale
        return listOf(
            PointF2D(cx - hw, cy - hh),
            PointF2D(cx + hw, cy - hh),
            PointF2D(cx + hw, cy + hh),
            PointF2D(cx - hw, cy + hh),
        )
    }

    private fun candidate(
        dx: Float = 0f,
        dy: Float = 0f,
        scale: Float = 1f,
        boardSize: Int = 19,
        confidence: Float = 0.65f,
        continuation: Float = 0.10f,
        hasMargin: Boolean = true,
    ) = BoardSteadiness.Candidate(
        corners = quad(dx = dx, dy = dy, scale = scale),
        boardSize = boardSize,
        confidence = confidence,
        continuation = continuation,
        hasMargin = hasMargin,
    )

    @Test
    fun highQualityBoardLocksFastWithoutEndlessWaiting() {
        val s = BoardSteadiness()
        val first = s.feed(candidate(), 0)
        assertEquals(BoardSteadiness.State.Found, first.state)
        assertTrue(first.highQuality)
        assertTrue(first.lockProgress in 0.15f..0.5f)

        val second = s.feed(candidate(dx = 0.01f), 220)
        assertEquals(BoardSteadiness.State.Found, second.state)
        assertTrue("진행도가 눈에 띄게 올라가야 한다", second.lockProgress > first.lockProgress)

        val third = s.feed(candidate(dx = 0.015f), 440)
        assertEquals(BoardSteadiness.State.Steady, third.state)
        assertEquals(1f, third.lockProgress, 1e-4f)
    }

    @Test
    fun singleCellEdgeJitterIsAbsorbedByIoUAndTriggersCapture() {
        // 19줄 판 폭 0.8 기준 1칸 = 0.044 — 기존 ±3% 규칙에서는 매번 리셋되던 진동을 흡수해야 한다.
        val s = BoardSteadiness()
        assertEquals(BoardSteadiness.State.Found, s.feed(candidate(dx = 0f), 0).state)
        assertEquals(BoardSteadiness.State.Found, s.feed(candidate(dx = 0.042f), 220).state)
        assertEquals(BoardSteadiness.State.Steady, s.feed(candidate(dx = 0.01f), 450).state)
    }

    @Test
    fun singleFrameDropWithinGraceDoesNotResetLockOrFlickerOverlay() {
        val s = BoardSteadiness()
        val first = s.feed(candidate(), 0)
        assertEquals(BoardSteadiness.State.Found, first.state)

        // AF 변동 등으로 1프레임 놓쳐도 표시 사각형을 유지하고 잠금을 초기화하지 않는다.
        val dropped = s.feed(null, 200)
        assertEquals(BoardSteadiness.State.Found, dropped.state)
        assertNotNull("1프레임 누락으로 오버레이가 깜빡이며 사라지면 안 된다", dropped.displayCorners)

        val recovered = s.feed(candidate(dx = 0.005f), 430)
        assertEquals(BoardSteadiness.State.Steady, recovered.state)
    }

    @Test
    fun prolongedDropsExpireGraceAndReturnToSearching() {
        val s = BoardSteadiness()
        assertEquals(BoardSteadiness.State.Found, s.feed(candidate(), 0).state)
        assertEquals(BoardSteadiness.State.Found, s.feed(null, 200).state)
        assertEquals(BoardSteadiness.State.Found, s.feed(null, 350).state)
        val expired = s.feed(null, 550)
        assertEquals(BoardSteadiness.State.Searching, expired.state)
        assertNull(expired.displayCorners)
        assertEquals(0f, expired.lockProgress, 1e-4f)
    }

    @Test
    fun singleOutlierJumpIsIgnoredWhileRealCameraPanSwitchesLock() {
        val s = BoardSteadiness()
        s.feed(candidate(), 0)
        s.feed(candidate(), 200)

        // 단발 이상치(판 크기 급변 또는 크게 튄 사각형)는 한 번 유예해 기존 오버레이를 지킨다.
        val glitch = s.feed(candidate(boardSize = 9, scale = 0.65f), 320)
        assertEquals(BoardSteadiness.State.Found, glitch.state)
        assertTrue("단발 이상치에 오버레이가 튀면 안 된다", BoardSteadiness.quadIoU(glitch.displayCorners!!, quad()) > 0.95f)

        // 바로 원래 자리로 돌아오면 잠금이 끊기지 않고 자동 촬영된다.
        val steady = s.feed(candidate(), 450)
        assertEquals(BoardSteadiness.State.Steady, steady.state)

        // 반대로 새 위치가 2프레임 연속 들어오면 실제 이동으로 보고 새 잠금으로 전환한다.
        s.reset()
        s.feed(candidate(dx = -0.08f), 0)
        s.feed(candidate(dx = -0.08f), 200)
        s.feed(candidate(dx = 0.08f), 320) // 1차 유예
        val moved = s.feed(candidate(dx = 0.08f), 500) // 2차 연속 → 새 잠금 시작
        assertEquals(BoardSteadiness.State.Found, moved.state)
        assertTrue(BoardSteadiness.quadIoU(moved.displayCorners!!, quad(dx = 0.08f)) > 0.95f)
    }

    @Test
    fun normalQualityWithoutMarginUsesStandardHoldBeforeCapture() {
        val s = BoardSteadiness()
        assertEquals(BoardSteadiness.State.Found, s.feed(candidate(hasMargin = false), 0).state)
        assertEquals(BoardSteadiness.State.Found, s.feed(candidate(hasMargin = false), 420).state)
        assertEquals(BoardSteadiness.State.Steady, s.feed(candidate(hasMargin = false), 800).state)
    }

    @Test
    fun twoQuickSightingsWithoutEnoughSpanAreNotEnough() {
        val s = BoardSteadiness()
        s.feed(candidate(), 0)
        assertEquals("아직 400ms 미만", BoardSteadiness.State.Found, s.feed(candidate(), 200).state)
    }

    @Test
    fun qualityGateRejectsPartialContinuationLowConfidenceSmallPatchAndBowtie() {
        assertTrue(BoardSteadiness.isAcceptable(candidate()))
        assertTrue(BoardSteadiness.isHighQuality(candidate()))

        // 19줄 판 안쪽의 9/13줄 조각처럼 바깥으로 선이 이어지면 차단
        assertFalse(BoardSteadiness.isAcceptable(candidate(continuation = 0.65f)))
        // 저신뢰 노이즈 차단
        assertFalse(BoardSteadiness.isAcceptable(candidate(confidence = 0.08f)))
        // 작은 타일/체크무늬 차단
        val tvPatch = listOf(PointF2D(0.6f, 0.3f), PointF2D(0.8f, 0.3f), PointF2D(0.8f, 0.5f), PointF2D(0.6f, 0.5f))
        assertEquals(0.48f, BoardSteadiness.areaOf(quad()), 1e-4f)
        assertTrue(BoardSteadiness.isLargeEnough(quad()))
        assertFalse(BoardSteadiness.isLargeEnough(tvPatch))
        // 비볼록(꼬인 나비넥타이) 사각형 차단
        val bowtie = listOf(PointF2D(0.1f, 0.2f), PointF2D(0.9f, 0.8f), PointF2D(0.9f, 0.2f), PointF2D(0.1f, 0.8f))
        assertFalse(BoardSteadiness.isWellFormedQuad(bowtie))
    }

    @Test
    fun emaSmoothingDampsRawJitter() {
        val s = BoardSteadiness()
        val first = s.feed(candidate(dx = 0f), 0)
        val second = s.feed(candidate(dx = 0.04f), 150)
        val movedX = second.displayCorners!![0].x - first.displayCorners!![0].x
        assertEquals(0.04f * BoardSteadiness.SmoothingAlpha, movedX, 1e-4f)
    }

    @Test
    fun convexQuadIoUComputesExactOverlap() {
        val a = quad(dx = 0f)
        assertEquals(1f, BoardSteadiness.quadIoU(a, a), 1e-4f)
        // 가로 폭 0.8 중 0.4만큼 이동 → 교집합 0.4×0.6=0.24, 합집합 0.72 → IoU = 1/3
        val halfShifted = quad(dx = 0.4f)
        assertEquals(1f / 3f, BoardSteadiness.quadIoU(a, halfShifted), 1e-3f)
        // 겹치지 않으면 0
        val disjoint = listOf(PointF2D(0.95f, 0.95f), PointF2D(0.99f, 0.95f), PointF2D(0.99f, 0.99f), PointF2D(0.95f, 0.99f))
        assertEquals(0f, BoardSteadiness.quadIoU(a, disjoint), 1e-4f)
    }
}
