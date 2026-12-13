package com.worksoc.goaicoach.vision

import com.worksoc.goaicoach.shared.vision.PointF2D
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * 라이브 카메라의 「판이 제대로 잡혀 안정됐는가」 판정 및 오버레이 스무딩 상태머신(백로그 #263 · 고도화).
 *
 * 기존 로직은 1프레임 누락(`null`) 시 즉시 초기화되고 모서리 8좌표가 0.9초 동안 모두 ±3% 안에 머물러야 해서
 * 저해상도 손떨림·1칸 경계 진동에서 무한 인식 루프에 빠졌다. 이를 해결하기 위해:
 * 1. **품질 게이트([isAcceptable] / [isHighQuality])**: 넓이·볼록성·대변 비율·대비 신뢰도·격자선 바깥 이어짐([Candidate.continuation])으로
 *    부분 조각(19줄 안의 9/13줄) 및 저신뢰 오검출을 사전에 차단한다.
 * 2. **다각형 IoU + 동일 판 크기 매칭([matches])**: 미세 손떨림·1칸 경계 흔들림을 흡수하되 실제 이동·판 크기 급변은 구분한다.
 * 3. **누락·이상치 유예([dropGraceMillis])**: AF 변동 등으로 1~2프레임 놓치거나 단발 오검출이 끼어도 즉시 초기화하지 않는다.
 * 4. **고품질 고속 자동 캡처([fastHoldMillis])**: 전체 판이 여백 포함 높은 품질로 연속 확인되면 빠르게 [State.Steady]로 전환한다.
 * 5. **EMA 스무딩([SmoothingAlpha])**: 화면에 그리는 테두리를 지수이동평균으로 보간해 격자 요동을 제거한다.
 */
internal class BoardSteadiness(
    private val holdMillis: Long = DefaultHoldMillis,
    private val fastHoldMillis: Long = DefaultFastHoldMillis,
    private val minSightings: Int = DefaultMinSightings,
    private val fastMinSightings: Int = DefaultFastMinSightings,
    private val dropGraceMillis: Long = DefaultDropGraceMillis,
    private val maxConsecutiveDrops: Int = DefaultMaxConsecutiveDrops,
    private val minMatchIoU: Float = DefaultMinMatchIoU,
    private val maxCornerDrift: Float = DefaultMaxCornerDrift,
    private val smoothingAlpha: Float = SmoothingAlpha,
) {
    enum class State { Searching, Found, Steady }

    /**
     * 미리보기 프레임 하나에서 검출된 바둑판 후보 — [corners]는 프레임 크기로 나눈 비율 좌표(TL, TR, BR, BL / 0~1).
     */
    data class Candidate(
        val corners: List<PointF2D>,
        val boardSize: Int,
        val confidence: Float,
        val continuation: Float,
        val hasMargin: Boolean,
    )

    /**
     * UI가 매 프레임 소비하는 안정화 스냅샷.
     * [displayCorners]는 스무딩된 표시 좌표, [lockProgress]는 자동 촬영까지의 진행도(0~1), [highQuality]는 고품질 고속 락온 여부.
     */
    data class Snapshot(
        val state: State,
        val displayCorners: List<PointF2D>?,
        val lockProgress: Float,
        val highQuality: Boolean,
    ) {
        companion object {
            val Empty = Snapshot(state = State.Searching, displayCorners = null, lockProgress = 0f, highQuality = false)
        }
    }

    companion object {
        /** 판이 프레임의 이만큼(넓이 비율)은 덮어야 판으로 친다 — 타일·체크무늬·키보드 오검출 차단. */
        const val MinAreaFraction = 0.20f

        /** 프레임 테두리 전체를 판으로 오인하는 비정상 사각형 차단. */
        const val MaxAreaFraction = 0.96f

        /** 사각형 대변 길이비 및 가로세로비 허용 구간 — 뒤틀린 사다리꼴·납작한 띠 차단. */
        const val MinSideRatio = 0.50f
        const val MaxSideRatio = 2.00f

        /** 유효 후보로 인정할 최소 격자 대비 신뢰도. */
        const val MinConfidence = 0.15f

        /** 판 밖으로 격자선이 이어지는 비율 상한 — 19줄 판 안의 9·13줄 조각 오검출 차단(정답 중앙값 0.07 · 최대 0.41, 조각 중앙값 0.60). */
        const val MaxContinuation = 0.50f

        /** 고속 자동 촬영([fastHoldMillis])을 허용할 고품질 기준. */
        const val HighQualityAreaFraction = 0.24f
        const val HighQualityConfidence = 0.30f
        const val HighQualityContinuation = 0.38f

        const val DefaultHoldMillis = 750L
        const val DefaultFastHoldMillis = 400L
        const val DefaultMinSightings = 3
        const val DefaultFastMinSightings = 2
        const val DefaultDropGraceMillis = 500L
        const val DefaultMaxConsecutiveDrops = 2
        const val DefaultMinMatchIoU = 0.84f
        const val DefaultMaxCornerDrift = 0.06f
        const val SmoothingAlpha = 0.35f

        private const val CornerBoundSlack = 0.02f
        private const val MinEdgeLength = 1e-3f

        /** 비율 좌표 사각형(TL TR BR BL)의 넓이 — 신발끈 공식. */
        fun areaOf(corners: List<PointF2D>): Float = abs(signedArea(corners))

        /** 판으로 칠 만큼 큰가. */
        fun isLargeEnough(corners: List<PointF2D>): Boolean = areaOf(corners) >= MinAreaFraction

        /** 네 모서리가 화면 범위 안의 정상적인 볼록 사각형인가(꼬임·납작함·발산 차단). */
        fun isWellFormedQuad(corners: List<PointF2D>): Boolean {
            if (corners.size != 4) return false
            if (corners.any { !it.x.isFinite() || !it.y.isFinite() }) return false
            if (corners.any { it.x < -CornerBoundSlack || it.x > 1f + CornerBoundSlack || it.y < -CornerBoundSlack || it.y > 1f + CornerBoundSlack }) {
                return false
            }
            var expectedSign = 0
            for (i in 0 until 4) {
                val a = corners[i]
                val b = corners[(i + 1) % 4]
                val c = corners[(i + 2) % 4]
                val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
                val sign = when {
                    cross > 1e-6f -> 1
                    cross < -1e-6f -> -1
                    else -> 0
                }
                if (sign == 0) return false
                if (expectedSign == 0) expectedSign = sign else if (sign != expectedSign) return false
            }
            val top = edgeLen(corners[0], corners[1])
            val right = edgeLen(corners[1], corners[2])
            val bottom = edgeLen(corners[2], corners[3])
            val left = edgeLen(corners[3], corners[0])
            if (minOf(top, right, bottom, left) < MinEdgeLength) return false
            val horizRatio = top / bottom
            val vertRatio = left / right
            val aspect = ((top + bottom) * 0.5f) / ((left + right) * 0.5f)
            return horizRatio in MinSideRatio..MaxSideRatio &&
                vertRatio in MinSideRatio..MaxSideRatio &&
                aspect in MinSideRatio..MaxSideRatio
        }

        /** 라이브 오버레이 및 안정화 추적에 쓸 수 있는 유효한 바둑판 후보인가. */
        fun isAcceptable(candidate: Candidate): Boolean {
            val area = areaOf(candidate.corners)
            return area in MinAreaFraction..MaxAreaFraction &&
                isWellFormedQuad(candidate.corners) &&
                candidate.confidence >= MinConfidence &&
                candidate.continuation <= MaxContinuation
        }

        /** 여백 포함 전체 판이 높은 품질로 잡혔는가 — 고속 자동 촬영 대상. */
        fun isHighQuality(candidate: Candidate): Boolean =
            isAcceptable(candidate) &&
                candidate.hasMargin &&
                areaOf(candidate.corners) >= HighQualityAreaFraction &&
                candidate.confidence >= HighQualityConfidence &&
                candidate.continuation <= HighQualityContinuation

        /**
         * 볼록 사각형 둘의 IoU(교집합 넓이 ÷ 합집합 넓이, 0~1) — Sutherland-Hodgman 클리핑.
         * 모서리 1칸 미세 흔들림은 0.88~0.95로 높게 유지하고, 판 이동·부분 조각 오검출은 크게 떨어진다.
         */
        fun quadIoU(a: List<PointF2D>, b: List<PointF2D>): Float {
            if (a.size != 4 || b.size != 4) return 0f
            val areaA = areaOf(a)
            val areaB = areaOf(b)
            if (areaA <= 1e-6f || areaB <= 1e-6f) return 0f
            val polyA = ensureCounterClockwise(a)
            val polyB = ensureCounterClockwise(b)
            val inter = clipConvexPolygon(polyA, polyB)
            if (inter.size < 3) return 0f
            val interArea = abs(signedArea(inter))
            val unionArea = areaA + areaB - interArea
            return if (unionArea <= 1e-6f) 0f else (interArea / unionArea).coerceIn(0f, 1f)
        }

        private fun edgeLen(a: PointF2D, b: PointF2D): Float =
            hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()

        private fun signedArea(poly: List<PointF2D>): Float {
            var twice = 0f
            for (i in poly.indices) {
                val a = poly[i]
                val b = poly[(i + 1) % poly.size]
                twice += a.x * b.y - b.x * a.y
            }
            return twice * 0.5f
        }

        private fun ensureCounterClockwise(poly: List<PointF2D>): List<PointF2D> =
            if (signedArea(poly) >= 0f) poly else poly.reversed()

        /** 볼록 다각형 [subject]를 반시계 방향 볼록 다각형 [clip]의 각 변으로 잘라 교집합을 구한다. */
        private fun clipConvexPolygon(subject: List<PointF2D>, clip: List<PointF2D>): List<PointF2D> {
            var output = subject
            for (i in clip.indices) {
                if (output.isEmpty()) return emptyList()
                val edgeStart = clip[i]
                val edgeEnd = clip[(i + 1) % clip.size]
                val input = output
                val next = ArrayList<PointF2D>(input.size + 2)
                var prev = input.last()
                var prevInside = isInsideEdge(prev, edgeStart, edgeEnd)
                for (curr in input) {
                    val currInside = isInsideEdge(curr, edgeStart, edgeEnd)
                    if (currInside) {
                        if (!prevInside) {
                            lineIntersection(prev, curr, edgeStart, edgeEnd)?.let { next.add(it) }
                        }
                        next.add(curr)
                    } else if (prevInside) {
                        lineIntersection(prev, curr, edgeStart, edgeEnd)?.let { next.add(it) }
                    }
                    prev = curr
                    prevInside = currInside
                }
                output = next
            }
            return output
        }

        private fun isInsideEdge(p: PointF2D, a: PointF2D, b: PointF2D): Boolean =
            (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x) >= -1e-6f

        private fun lineIntersection(p1: PointF2D, p2: PointF2D, a: PointF2D, b: PointF2D): PointF2D? {
            val d1x = p2.x - p1.x
            val d1y = p2.y - p1.y
            val d2x = b.x - a.x
            val d2y = b.y - a.y
            val denom = d1x * d2y - d1y * d2x
            if (abs(denom) < 1e-8f) return null
            val t = ((a.x - p1.x) * d2y - (a.y - p1.y) * d2x) / denom
            return PointF2D(p1.x + t * d1x, p1.y + t * d1y)
        }
    }

    private var smoothedCorners: List<PointF2D>? = null
    private var lockedBoardSize: Int = 0
    private var lockStartedAt: Long = 0L
    private var lastGoodAt: Long = 0L
    private var goodCount: Int = 0
    private var highQualityCount: Int = 0
    private var consecutiveDrops: Int = 0
    private var pendingOutlier: Candidate? = null
    private var lastHighQuality: Boolean = false

    /**
     * 프레임 하나의 품질·위치 후보를 먹여 현재 상태와 스무딩된 표시 좌표·진행도를 돌려준다.
     * 검출 실패 또는 품질 게이트 탈락 시 `null`을 넘긴다.
     */
    fun feed(candidate: Candidate?, nowMillis: Long): Snapshot {
        val valid = candidate?.takeIf { isAcceptable(it) }
        if (valid == null) {
            return handleDrop(nowMillis)
        }

        val current = smoothedCorners
        if (current == null) {
            return startNewLock(valid, nowMillis)
        }

        if (valid.boardSize == lockedBoardSize && matches(current, valid.corners)) {
            consecutiveDrops = 0
            pendingOutlier = null
            lastGoodAt = nowMillis
            goodCount += 1
            val hq = isHighQuality(valid)
            lastHighQuality = hq
            if (hq) highQualityCount += 1
            val blended = blend(current, valid.corners)
            smoothedCorners = blended
            return buildSnapshot(nowMillis, blended, hq)
        }

        // 이미 2프레임 이상 잠긴 상태에서 단발 튐(1프레임 이상치)이 오면 한 번 유예한다.
        // 다음 프레임도 새 위치로 일관되게 들어오면 실제 카메라 이동으로 보고 즉시 새 잠금으로 전환한다.
        val prevOutlier = pendingOutlier
        if (goodCount >= 2 && (nowMillis - lastGoodAt) <= dropGraceMillis && prevOutlier == null) {
            pendingOutlier = valid
            consecutiveDrops += 1
            return buildSnapshot(nowMillis, current, lastHighQuality, allowSteady = false)
        }
        return startNewLock(valid, nowMillis)
    }

    fun reset() {
        smoothedCorners = null
        lockedBoardSize = 0
        lockStartedAt = 0L
        lastGoodAt = 0L
        goodCount = 0
        highQualityCount = 0
        consecutiveDrops = 0
        pendingOutlier = null
        lastHighQuality = false
    }

    private fun handleDrop(nowMillis: Long): Snapshot {
        val current = smoothedCorners ?: return Snapshot.Empty
        val elapsedSinceGood = nowMillis - lastGoodAt
        if (consecutiveDrops < maxConsecutiveDrops && elapsedSinceGood <= dropGraceMillis) {
            consecutiveDrops += 1
            return buildSnapshot(nowMillis, current, lastHighQuality, allowSteady = false)
        }
        reset()
        return Snapshot.Empty
    }

    private fun startNewLock(candidate: Candidate, nowMillis: Long): Snapshot {
        val hq = isHighQuality(candidate)
        smoothedCorners = candidate.corners
        lockedBoardSize = candidate.boardSize
        lockStartedAt = nowMillis
        lastGoodAt = nowMillis
        goodCount = 1
        highQualityCount = if (hq) 1 else 0
        consecutiveDrops = 0
        pendingOutlier = null
        lastHighQuality = hq
        return buildSnapshot(nowMillis, candidate.corners, hq)
    }

    private fun buildSnapshot(
        nowMillis: Long,
        corners: List<PointF2D>,
        highQuality: Boolean,
        allowSteady: Boolean = true,
    ): Snapshot {
        val span = max(0L, nowMillis - lockStartedAt)
        val fastReady = allowSteady && highQuality && highQualityCount >= fastMinSightings && span >= fastHoldMillis
        val normalReady = allowSteady && goodCount >= minSightings && span >= holdMillis
        if (fastReady || normalReady) {
            return Snapshot(
                state = State.Steady,
                displayCorners = corners,
                lockProgress = 1f,
                highQuality = highQuality,
            )
        }
        val useFastScale = highQuality && highQualityCount >= 1
        val targetHold = if (useFastScale) fastHoldMillis else holdMillis
        val targetCount = if (useFastScale) fastMinSightings else minSightings
        val currentCount = if (useFastScale) highQualityCount else goodCount
        val timeRatio = if (targetHold <= 0L) 1f else span.toFloat() / targetHold
        val countRatio = if (targetCount <= 0) 1f else currentCount.toFloat() / targetCount
        // 첫 프레임부터 "잡혔다"는 최소 피드백(0.15)을 주고, 아직 조건 미달이면 0.95까지만 채운다.
        val progress = min(timeRatio, countRatio).coerceIn(0.15f, 0.95f)
        return Snapshot(
            state = State.Found,
            displayCorners = corners,
            lockProgress = progress,
            highQuality = highQuality,
        )
    }

    private fun matches(a: List<PointF2D>, b: List<PointF2D>): Boolean {
        if (quadIoU(a, b) < minMatchIoU) return false
        val maxDrift = a.indices.maxOf { i -> max(abs(a[i].x - b[i].x), abs(a[i].y - b[i].y)) }
        return maxDrift <= maxCornerDrift
    }

    private fun blend(prev: List<PointF2D>, next: List<PointF2D>): List<PointF2D> =
        prev.indices.map { i ->
            PointF2D(
                x = prev[i].x + (next[i].x - prev[i].x) * smoothingAlpha,
                y = prev[i].y + (next[i].y - prev[i].y) * smoothingAlpha,
            )
        }
}
