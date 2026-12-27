package com.worksoc.goaicoach.engine.android

import com.worksoc.goaicoach.shared.enginecontract.EngineBoardLostException

/**
 * 어댑터의 판 거울(`playedMoves` 등)이 **어느 GTP 프로세스 위에 실제로 올라가 있는가** — 판의 행방을 아는 단 한 곳이다.
 *
 * 프로세스가 내려가면 다음 명령이 새 프로세스를 조용히 띄우고, 그 판은 비어 있다. 거울만 보면 알 수 없다. 예전에는 그
 * 빈 판의 형세가 그대로 답으로 나갔다 — 종국 판정이 사석 조회의 시간 초과를 삼킨 뒤 빈 판의 형세(0집 근처)를 최종 점수로
 * 골라, 크게 이긴 판이 진 판으로 기록될 수 있었다.
 *
 * ⚠️ 3계층의 오퍼레이션 락 안에서만 읽고 쓴다(판 거울과 같다).
 */
internal class EngineBoardSeat {
    /** 판이 온전히 올라가 있는 프로세스. `null`이면 아직 세운 적이 없거나([everPlaced] 거짓) 세우다·바꾸다 끊겼다. */
    private var process: EngineProcessHandle? = null
    private var everPlaced = false

    /** 판을 세우거나 바꾸기 시작한다 — 끝났다고 [placedOn]이 말할 때까지 판은 「모름」이다. */
    fun unsettle() {
        everPlaced = true
        process = null
    }

    fun placedOn(handle: EngineProcessHandle) {
        everPlaced = true
        process = handle
    }

    /** 판을 세우다·바꾸다 끊긴 채면 던진다 — 거울 자체를 믿을 수 없다(JSON 분석은 거울을 실어 보낸다). */
    fun requireSettled(operation: String) {
        if (everPlaced && process == null) {
            throw EngineBoardLostException("KataGo board is unknown: it was interrupted while being set before `$operation`")
        }
    }

    /** [current]에 이 판이 올라가 있지 않으면 던진다. 판을 한 번도 세우지 않았으면 갓 뜬 엔진의 빈 판이 곧 거울이다. */
    fun requireOn(current: EngineProcessHandle, operation: String) {
        requireSettled(operation)
        val owner = process ?: return
        if (owner !== current) {
            throw EngineBoardLostException(
                "KataGo board was lost: it was set on $owner (${owner.retireReason}), not on $current, before `$operation`",
            )
        }
    }
}
