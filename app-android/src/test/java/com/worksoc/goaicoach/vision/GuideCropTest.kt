package com.worksoc.goaicoach.vision

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 카메라 가이드선 영역 크롭 좌표 계산(`GuideCrop`) 검증. */
class GuideCropTest {

    @Test
    fun cropsStandard3By4PortraitPhotoToCenteredSquareWithProtectiveMargin() {
        // 3:4 세로 사진 (1500×2000) — 가이드 폭 0.86 + 사방 5% 여백 → 한 변 0.86 × 1.10 = 0.946 × 1500 = 1419px
        val rect = GuideCrop.computeCropRect(imageWidth = 1500, imageHeight = 2000, previewAspectRatio = 3f / 4f)
        assertEquals("크롭 결과는 정사각형이어야 한다", rect.width, rect.height)
        assertEquals(1419, rect.width)
        // 좌우·상하 중심 정렬 확인
        assertTrue(abs((rect.left + rect.width / 2f) - 750f) <= 1f)
        assertTrue(abs((rect.top + rect.height / 2f) - 1000f) <= 1f)
        // 상하 불필요한 배경이 크게 제거됐는지 확인 (2000px 중 약 581px 제거)
        assertTrue("상하 배경이 잘려야 한다", rect.top >= 280)
    }

    @Test
    fun inverseMapsFillCenterWhenCapturedSensorAspectIsTallerThanPreview() {
        // 희귀 기기에서 촬영본이 9:16(1080×1920)이고 프리뷰는 3:4일 때도 프리뷰에 보인 중앙 정사각형을 정확히 자른다.
        val rect = GuideCrop.computeCropRect(imageWidth = 1080, imageHeight = 1920, previewAspectRatio = 3f / 4f)
        assertEquals(rect.width, rect.height)
        // 가로폭 1080 기준 0.86 × 1.10 = 1022px, 세로 중심 960 기준
        assertEquals(1022, rect.width)
        assertTrue(abs((rect.left + rect.width / 2f) - 540f) <= 1f)
        assertTrue(abs((rect.top + rect.height / 2f) - 960f) <= 1f)
    }

    @Test
    fun clampsSafelyInsideBoundsEvenWhenGuidePlusMarginExceedsFullWidth() {
        val rect = GuideCrop.computeCropRect(
            imageWidth = 1200,
            imageHeight = 1600,
            previewAspectRatio = 3f / 4f,
            guideWidthFraction = 0.98f,
            protectiveMarginFraction = 0.10f,
        )
        assertEquals(0, rect.left)
        assertEquals(1200, rect.width)
        assertEquals(1200, rect.height)
        assertTrue(rect.top >= 0 && rect.top + rect.height <= 1600)
    }
}
