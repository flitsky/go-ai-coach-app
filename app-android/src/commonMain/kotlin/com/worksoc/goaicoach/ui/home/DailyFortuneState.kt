package com.worksoc.goaicoach.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.worksoc.goaicoach.application.attendance.MillisPerUtcDay
import com.worksoc.goaicoach.application.attendance.utcDayIndex
import com.worksoc.goaicoach.application.dailyfortune.DailyFortuneProgress
import com.worksoc.goaicoach.application.dailyfortune.DailyFortuneStorePort
import com.worksoc.goaicoach.application.dailyfortune.drawDailyFortune
import com.worksoc.goaicoach.application.dailyfortune.refreshDailyFortune
import com.worksoc.goaicoach.application.premium.port.AdRewardFailureReason
import com.worksoc.goaicoach.application.premium.port.AdRewardOutcome
import com.worksoc.goaicoach.application.time.currentEpochMillis
import com.worksoc.goaicoach.ui.foundation.LocalAppPlatform
import com.worksoc.goaicoach.ui.l10n.DailyFortuneCatalog
import com.worksoc.goaicoach.ui.l10n.FortuneText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 「오늘의 운세」의 화면 상태 **하나**(백로그 #303) — 대국 페이지 맨 위의 운세 줄과 실험실의 운세 카드(#276)가 이것을 나눠 쓴다.
 * 한쪽에서 뽑거나 바꾸면 다른 쪽도 그대로 따라온다(전에는 카드가 저장소를 혼자 읽어, 두 자리가 생기면 서로 어긋났다).
 * 홈(`GoCoachHomeScreen`)이 [rememberDailyFortuneState]로 한 번 만들어 두 페이지에 넘긴다.
 *
 * 규칙(누른 순간으로 뽑기 · 하루 3번 갱신 · UTC 하루)은 shared `application/dailyfortune/DailyFortune.kt` 한 곳이고, 여기는 저장 · 광고 · 날 바뀜만 잇는다.
 * ⚠️ 시계는 `currentEpochMillis`를 직접 읽는다 — 출석과 같다(함정 12).
 */
@Stable
internal class DailyFortuneState(private val store: DailyFortuneStorePort) {
    var progress by mutableStateOf(store.load())
        private set

    /** 지금의 UTC 하루. 화면을 열어 둔 채 날이 바뀌면 [rememberDailyFortuneState]가 다시 읽는다 — 그때 운세 자리는 「뽑기」로 돌아간다. */
    var today by mutableLongStateOf(utcDayIndex(currentEpochMillis()))
        private set

    /** 광고를 보는 중 — 두 자리 모두 단추 대신 도는 표시를 그린다(한쪽에서 누른 사이 다른 쪽에서 또 누르지 않게). */
    var busy by mutableStateOf(false)
        private set

    private val standardPoolSize: Int get() = DailyFortuneCatalog.fortunes.size
    private val totalPoolSize: Int get() = DailyFortuneCatalog.allFortunes.size

    /** 오늘 본 운세들의 순번(#299) — 처음 뽑은 것부터, 새로 바꾼 운세가 맨 끝이다. 비어 있으면 아직 안 뽑았다. */
    val todays: List<Int> get() = progress.todaysIndices(today, totalPoolSize)

    /** 오늘 쓴 갱신 횟수(0 ~ 3) — 프리미엄 금빛 광택(shimmer) 트리거로도 쓴다. */
    val refreshesUsed: Int get() = progress.refreshesUsedOn(today)

    /** 순번에 해당하는 운세 글(일반 0..<368 · 프리미엄 368..<488). */
    fun fortuneAt(index: Int): FortuneText? = DailyFortuneCatalog.allFortunes.getOrNull(index)

    /** 지금의 운세 — 오늘 가장 나중에 뽑거나 바꾼 것. 아직 안 뽑았으면 `null`. */
    val current: FortuneText? get() = todays.lastOrNull()?.let(::fortuneAt)

    /** 지금 대국 페이지 상단에 보이는 운세가 광고/구독으로 바꾼 프리미엄 운세인가. */
    val isCurrentBoosted: Boolean get() = todays.isNotEmpty() && isPageBoosted(todays.lastIndex)

    /**
     * 실험실 페이저의 [page]가 광고/구독으로 바꾼 프리미엄 운세인가.
     * 새 갱신은 프리미엄 풀(`index >= standardPoolSize`)에서 나오며, 업데이트 당일 기존에 이미 갱신해 둔 사용자도
     * 첫 무료 운세(`page == 0`) 이후 쪽은 금박 스타일로 구별해 보여 준다.
     */
    fun isPageBoosted(page: Int): Boolean {
        val index = todays.getOrNull(page) ?: return false
        return index >= standardPoolSize || page > 0
    }

    /** 오늘 남은 갱신 횟수(0 ~ 3). */
    val refreshesLeft: Int get() = progress.refreshesLeftOn(today)

    /** 오늘의 첫 운세를 뽑는다 — **누른 순간**의 타임스탬프가 일반 풀에서 운세를 정한다(사용자 2026-10-23). 무료다. 이미 뽑았으면 아무 일도 없다. */
    fun draw() {
        val now = currentEpochMillis()
        val day = utcDayIndex(now)
        drawDailyFortune(
            progress = store.load(),
            today = day,
            timestampMillis = now,
            poolSize = totalPoolSize,
            drawPoolSize = standardPoolSize,
        )?.let { drawn -> commit(drawn) }
        today = day
    }

    /**
     * 운을 바꾼다 — 구독자가 아니면([withAd]) 보상형 광고를 끝까지 본 뒤에만. 광고가 없거나 끝까지 보지 않았으면 운은 그대로이고 [onAdFailed]로 알린다.
     * 광고를 본 뒤의 순간으로 **프리미엄 전용 풀**에서 다시 뽑는다 — 광고를 보는 사이 날이 바뀌었으면 갱신이 아니라 새 날의 뽑기가 남는다(shared 규칙).
     */
    suspend fun refresh(
        withAd: Boolean,
        showAd: suspend () -> AdRewardOutcome,
        onAdFailed: (AdRewardFailureReason) -> Unit,
    ) {
        if (busy) return
        busy = true
        try {
            val outcome = if (withAd) showAd() else null
            if (outcome is AdRewardOutcome.NotRewarded) {
                onAdFailed(outcome.reason)
                return
            }
            val now = currentEpochMillis()
            val day = utcDayIndex(now)
            refreshDailyFortune(
                progress = store.load(),
                today = day,
                timestampMillis = now,
                poolSize = totalPoolSize,
                boostedStartIndex = standardPoolSize,
            )?.let { refreshed -> commit(refreshed) }
            today = day
        } finally {
            busy = false
        }
    }

    /** 날이 바뀌었는지 다시 읽는다 — 바뀌었으면 운세 자리가 「열어보기」로 돌아간다(같은 날이면 아무것도 다시 그리지 않는다). */
    fun rereadToday() {
        today = utcDayIndex(currentEpochMillis())
    }

    private fun commit(next: DailyFortuneProgress) {
        store.save(next)
        progress = next
    }
}

/**
 * 홈에서 한 번 — 날이 바뀌면 지난 운세를 내리고 「열어보기」로 돌아간다(사용자 2026-12-21 제보: *"오늘의 운세가 갱신되지 않음"*).
 * - **다시 들어올 때**(다른 앱에서 돌아오기 · 잠금 풀기 · 오래 쉬었다 열기) 먼저 오늘을 다시 읽는다. 전에는 이 자리가 없어 지난 운세가 그대로 보였다.
 * - **앞에 있는 동안**은 다음 하루 경계까지 기다렸다가 다시 읽되, 한 번에 [DayRecheckMillis]보다 오래 기다리지 않는다 —
 *   `delay`는 기기가 잠든 시간을 세지 않아(안드로이드 `Handler` 문서), 하루치 기다림 하나로는 경계를 몇 시간씩 넘길 수 있었다.
 * 앞에서 내려가면(일시 정지) 기다림을 멈춘다 — 뒤에서는 돌지 않는다. 하루 경계 자체(UTC 자정 = 한국 오전 9시)는 그대로다(사용자 2026-12-21).
 */
@Composable
internal fun rememberDailyFortuneState(): DailyFortuneState {
    val platform = LocalAppPlatform.current
    val state = remember(platform) { DailyFortuneState(platform.stores.dailyFortune) }
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(state) {
        val watch = scope.launch {
            while (true) {
                state.rereadToday()
                delay(millisUntilDayRecheck(state.today, currentEpochMillis()))
            }
        }
        onPauseOrDispose { watch.cancel() }
    }
    return state
}

/** 다음에 오늘을 다시 읽을 때까지 — 하루 경계까지 남은 시간이되 1초 ~ [DayRecheckMillis] 사이(경계를 지났으면 1초 뒤 다시 읽는다). */
internal fun millisUntilDayRecheck(today: Long, nowMillis: Long): Long =
    ((today + 1) * MillisPerUtcDay - nowMillis).coerceIn(1_000L, DayRecheckMillis)

/** 앞에 있는 동안 오늘을 다시 읽는 가장 긴 간격 — 스레드가 정한 값(1분). 시계를 읽는 것뿐이라 날이 같으면 다시 그리지 않는다. */
internal const val DayRecheckMillis: Long = 60_000L
