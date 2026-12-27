package com.worksoc.goaicoach.application.engine.operation

internal data class EngineOperationLifecycleState(
    val activeOperations: Map<String, EngineOperationRequest> = emptyMap(),
    // "이번 차례 대기가 (결과와 무관하게) 끝났다"는 확정적 신호로 UI 쪽에서 관찰하기 위한 값.
    // AI 착수(AutoAiTurn), 사람 착수 뒤 동기화(HumanMoveSync — 양패스 이후 계가 처리도 이
    // 종류로 실행된다), AI 쪽 종국 처리(AutoAiEndgame)가 성공/실패/폐기(discard) 중 무엇으로
    // 끝나든 매번 증가한다. activityIndicator 자체를 관찰하면 실패 직후 즉시 재시도가 붙는
    // 경우 Compose 리컴포지션이 Thinking→null→Thinking 전이를 건너뛸 수 있어(같은 프레임 내
    // 연속 변경) 신뢰할 수 없다.
    val engineTurnWaitCompletionSeq: Int = 0,
) {
    // 세 함수 모두 currentSessionGeneration을 받아 그 세대의 작업만 센다 — 예를 들어 기권
    // 직후 사용자가 곧바로 새 대국을 시작하면, 기권을 엔진에 동기화하던 이전 세대의
    // human_move_sync가 아직 끝나지 않은 채로 activeOperations에 남아 있을 수 있다.
    // activeOperations.isNotEmpty()처럼 세대를 무시하고 세면, 그 작업이 뒤늦게 끝날 때까지
    // 새 대국의 isEngineBusy가 계속 true로 잡혀 AI 턴 예약이 조용히 취소되는 경쟁 상태가
    // 생긴다(실제 발생 사례로 확인됨).
    //
    // **엔진을 켜는 일(EngineStartup)은 바쁨이 아니다** — 「아직 준비 안 됨」이고, 엔진이 있어야 하는 문은 `isEngineReady`가 지킨다.
    // 바쁨으로 세면 엔진 없이도 두는 판(사람끼리)까지 다 켜질 때까지, 모델을 못 받은 동안은 끝없이 막힌다. 어느 판의 일도 아니라
    // 표시(「준비 중」)는 세대와 무관하게 남는다.
    private fun operationsFor(currentSessionGeneration: Long): List<EngineOperationRequest> =
        activeOperations.values.filter {
            it.sessionGeneration == currentSessionGeneration && it.kind != EngineOperationKind.EngineStartup
        }

    fun isEngineBusy(currentSessionGeneration: Long): Boolean =
        operationsFor(currentSessionGeneration).isNotEmpty()

    fun isBlockingBusy(currentSessionGeneration: Long): Boolean =
        operationsFor(currentSessionGeneration).any { it.kind.isBlocking }

    fun activityIndicator(currentSessionGeneration: Long): EngineActivityIndicator? {
        val current = operationsFor(currentSessionGeneration)
        return when {
            current.any { it.kind == EngineOperationKind.EngineNewGame } -> EngineActivityIndicator.PreparingNewGame
            activeOperations.values.any { it.kind == EngineOperationKind.EngineStartup } -> EngineActivityIndicator.StartingUp
            current.any { it.kind == EngineOperationKind.AutoAiTurn } -> EngineActivityIndicator.Thinking
            current.any { it.kind == EngineOperationKind.TopMoves } -> EngineActivityIndicator.Recommending
            current.any { it.kind == EngineOperationKind.PositionCacheOptimization } -> EngineActivityIndicator.Optimizing
            else -> null
        }
    }
}

/** 표시 문구는 언어별로 다르므로 UI 레이어(`UiStrings`)에서 라벨링한다 — 여기서는 상태값만 든다. */
enum class EngineActivityIndicator {
    /** 앱을 켜며 엔진을 띄우는 중. 판 위에는 **이어한 판이나 되살린 끝난 판**이 있을 수 있어 「새 대국」이라고 말하지 않는다. */
    StartingUp,

    /** 새 판을 준비하는 중 — 판을 덮는 막은 이때만 뜬다. */
    PreparingNewGame,
    Recommending,
    Thinking,
    Optimizing,
}

// 엔진 응답 지연 와치독 팝업이 "이번 차례 대기"로 취급하는 작업 종류. AI 착수(AutoAiTurn) 외에도
// 사람의 착수(양패스로 계가에 들어가는 경우 포함) 뒤 엔진 동기화(HumanMoveSync)와 AI 쪽 종국
// 처리(AutoAiEndgame)도 같은 대기의 일부이므로 여기서 끝나야 팝업이 닫힌다.
private val TurnWaitOperationKinds = setOf(
    EngineOperationKind.AutoAiTurn,
    EngineOperationKind.HumanMoveSync,
    EngineOperationKind.AutoAiEndgame,
)

// ⚠️ **무르기 직후 버튼 넷(형세보기·추천 수·기권·통과)이 함께 잠깐 꺼졌다 켜지는 것은 여기서 나온다**
// (refactor backlog #104). 무르기 뒤 엔진 재동기화([EngineOperationKind.PostUndoSync])가 blocking이라
// 그동안 착수 버튼(기권·통과 — `MatchPolicy`의 `canAcceptBoardInput`)이 닫히고, 엔진이 busy라 코칭 버튼
// (형세·추천 수 — `GameScreenState`의 `coachingGateOpen`)도 닫힌다. 사용자 실기(2026-09-26) 판정:
// **오류가 아니고 직관적이라 고치지 않는다.** 이 깜빡임을 없애고 싶어지면 여기서 시작한다 — 예: 짧은
// busy에는 버튼을 끄지 않도록 UI에서 늦춰 보여 주기. ⚠️ 코칭 버튼은 *"요청이 받아들여질 때만 눌린다"*
// 규칙(`coachingGateOpen` KDoc)을 지켜야 한다 — 버튼만 열면 그 틈에 1회권만 나간다.
internal val EngineOperationKind.isBlocking: Boolean
    get() = when (this) {
        EngineOperationKind.TopMoves,
        EngineOperationKind.ScoreEstimate,
        EngineOperationKind.PositionCacheOptimization -> false
        else -> true
    }

internal sealed class EngineOperationLifecycleTransition {
    data class Started(
        val request: EngineOperationRequest,
    ) : EngineOperationLifecycleTransition()

    data class Completed(
        val operationId: String,
    ) : EngineOperationLifecycleTransition()

    data object Reset : EngineOperationLifecycleTransition()
}

/**
 * Single reducer for UI-visible engine busy transitions.
 *
 * Keeping operation ids in the lifecycle model lets local and future remote
 * engine calls overlap without one late completion incorrectly hiding another
 * active engine operation.
 */
internal fun applyEngineOperationLifecycleTransition(
    state: EngineOperationLifecycleState,
    transition: EngineOperationLifecycleTransition,
): EngineOperationLifecycleState =
    when (transition) {
        is EngineOperationLifecycleTransition.Started ->
            state.copy(activeOperations = state.activeOperations + (transition.request.operationId to transition.request))

        is EngineOperationLifecycleTransition.Completed -> {
            val completedKind = state.activeOperations[transition.operationId]?.kind
            state.copy(
                activeOperations = state.activeOperations - transition.operationId,
                engineTurnWaitCompletionSeq = if (completedKind in TurnWaitOperationKinds) {
                    state.engineTurnWaitCompletionSeq + 1
                } else {
                    state.engineTurnWaitCompletionSeq
                },
            )
        }

        EngineOperationLifecycleTransition.Reset ->
            EngineOperationLifecycleState()
    }
