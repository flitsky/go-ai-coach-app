package com.worksoc.goaicoach.vision

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 카메라 프리뷰의 정사각형 가이드선 영역을 촬영 원본 비트맵에서 잘라낸다.
 *
 * 프리뷰(`3:4` 세로 4:3 뷰포트)와 촬영본의 `FILL_CENTER` 매핑을 그대로 역산해 사용자가 가이드 안에 맞춘
 * 바둑판만 남기고 바깥 배경(책상·모니터 테두리·바닥 등)을 제거한다.
 * 단, 판 바깥 여백 검사(`ScanStability.showsMarginAllAround`)와 격자 끝 검출이 잘리지 않도록
 * 가이드 변 길이의 [ProtectiveMarginFraction]만큼 사방에 미세 안전 여백을 둔다.
 */
internal object GuideCrop {
    /** 프리뷰 짧은 변(3:4에서는 가로폭) 대비 가이드 사각형 한 변 비율. */
    const val GuideWidthFraction = 0.86f

    /** 가이드선 바로 바깥의 나무 테두리·여백이 잘리지 않도록 사방에 덧붙이는 안전 여백(가이드 한 변 대비). */
    const val ProtectiveMarginFraction = 0.05f

    /** 정수 픽셀 크롭 영역([left] 이상 [left]+[width] 미만, [top] 이상 [top]+[height] 미만). */
    data class CropRect(val left: Int, val top: Int, val width: Int, val height: Int)

    /**
     * [previewAspectRatio](가로÷세로, 3:4 세로 프리뷰는 `0.75f`) 뷰포트 가운데에 그려진 가이드 사각형과
     * 동일한 영역을 [imageWidth]×[imageHeight] 촬영본 좌표로 계산한다.
     */
    fun computeCropRect(
        imageWidth: Int,
        imageHeight: Int,
        previewAspectRatio: Float = 3f / 4f,
        guideWidthFraction: Float = GuideWidthFraction,
        protectiveMarginFraction: Float = ProtectiveMarginFraction,
    ): CropRect {
        if (imageWidth <= 0 || imageHeight <= 0) return CropRect(0, 0, max(0, imageWidth), max(0, imageHeight))

        // 정규화 프리뷰 공간: 폭 = previewAspectRatio, 높이 = 1f (3:4이면 0.75 × 1.0)
        val viewW = previewAspectRatio
        val viewH = 1f
        val guideSize = min(viewW, viewH) * guideWidthFraction
        val paddedSize = guideSize * (1f + 2f * protectiveMarginFraction)
        val cropViewLeft = (viewW - paddedSize) / 2f
        val cropViewTop = (viewH - paddedSize) / 2f

        // PreviewView.ScaleType.FILL_CENTER의 정방향 변환: bitmap -> preview
        val scale = max(viewW / imageWidth, viewH / imageHeight)
        val ox = (viewW - imageWidth * scale) / 2f
        val oy = (viewH - imageHeight * scale) / 2f

        // 역변환: preview -> bitmap 픽셀
        val rawLeft = ((cropViewLeft - ox) / scale).roundToInt()
        val rawTop = ((cropViewTop - oy) / scale).roundToInt()
        val rawRight = ((cropViewLeft + paddedSize - ox) / scale).roundToInt()
        val rawBottom = ((cropViewTop + paddedSize - oy) / scale).roundToInt()

        val clampedLeft = rawLeft.coerceIn(0, imageWidth - 1)
        val clampedTop = rawTop.coerceIn(0, imageHeight - 1)
        val clampedRight = rawRight.coerceIn(clampedLeft + 1, imageWidth)
        val clampedBottom = rawBottom.coerceIn(clampedTop + 1, imageHeight)

        // 정사각형 비율을 최대한 유지(경계 클램핑으로 한쪽이 줄었으면 중심 기준으로 맞춤)
        val w = clampedRight - clampedLeft
        val h = clampedBottom - clampedTop
        val side = min(w, h)
        val squareLeft = (clampedLeft + (w - side) / 2).coerceIn(0, imageWidth - side)
        val squareTop = (clampedTop + (h - side) / 2).coerceIn(0, imageHeight - side)
        return CropRect(left = squareLeft, top = squareTop, width = side, height = side)
    }

    /** 촬영된 정방향([source]) 비트맵에서 가이드 사각형 영역만 잘라 새 비트맵을 돌려준다. */
    fun crop(
        source: Bitmap,
        previewAspectRatio: Float = 3f / 4f,
        guideWidthFraction: Float = GuideWidthFraction,
        protectiveMarginFraction: Float = ProtectiveMarginFraction,
    ): Bitmap {
        val rect = computeCropRect(
            imageWidth = source.width,
            imageHeight = source.height,
            previewAspectRatio = previewAspectRatio,
            guideWidthFraction = guideWidthFraction,
            protectiveMarginFraction = protectiveMarginFraction,
        )
        if (rect.width <= 0 || rect.height <= 0 || (rect.left == 0 && rect.top == 0 && rect.width == source.width && rect.height == source.height)) {
            return source
        }
        return Bitmap.createBitmap(source, rect.left, rect.top, rect.width, rect.height)
    }
}
