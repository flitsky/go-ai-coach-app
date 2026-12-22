package com.worksoc.goaicoach.application.premium.state

/**
 * 6계층 — 「이 수에 값을 냈는가」의 원장(백로그 #44)의 **순수 전이 규칙**. 화면은 이 값을 상태로 하나 들고 있을 뿐,
 * 판단은 전부 여기에 있다.
 *
 * ⚠️ **컴포저블에서 뺀 이유가 곧 이 타입의 존재 이유다.** 이 결함은 "켜기 → 끄기 → 켜기"라는
 * **순서**에서만 드러나 단발 검사로는 잡히지 않는데, 전이가 `@Composable` 안에 있으면 JVM
 * 단위 테스트로 그 순서를 재현할 수 없다. 여기로 빼 두면 순서를 그대로 적어 고정할 수 있다.
 *
 * @property paidAtMove 값을 낸 기능 → 낼 때의 수순. 표시를 꺼도 남는다.
 * @property hidden 원장에는 있지만 사용자가 직접 끈 기능.
 */
data class OneShotLedger(
    val paidAtMove: Map<FeatureId, Int> = emptyMap(),
    val hidden: Set<FeatureId> = emptySet(),
) {
    /** 지금 화면에 떠 있어야 할 것 = 값을 치른 것 중 끄지 않은 것. */
    val visible: Set<FeatureId> get() = paidAtMove.keys - hidden

    /** 켠다 — 원장에 적고, 껐던 것이면 다시 보이게 한다. */
    fun mark(featureId: FeatureId, moveCount: Int): OneShotLedger =
        copy(paidAtMove = paidAtMove + (featureId to moveCount), hidden = hidden - featureId)

    /** 끈다 — **표시만**. 원장을 지우면 다시 켤 때 또 차감된다(이 항목의 원인 그 자체다). */
    fun hide(featureId: FeatureId): OneShotLedger = copy(hidden = hidden + featureId)

    /**
     * 수순이 넘어갔을 때 정리한다. 표 한 장의 유효 범위는 한 수다.
     *
     * @return 정리된 원장과, **이번에 만료된 기능들**. 뒤엣것을 호출부가 받아야 만료되지 않은
     *   다른 기능까지 같이 끄지 않는다.
     */
    fun expireAtMove(moveCount: Int): Pair<OneShotLedger, Set<FeatureId>> {
        val expired = paidAtMove.filterValues { paidAt -> paidAt != moveCount }.keys
        if (expired.isEmpty()) return this to emptySet()
        return OneShotLedger(paidAtMove - expired, hidden - expired) to expired
    }
}
