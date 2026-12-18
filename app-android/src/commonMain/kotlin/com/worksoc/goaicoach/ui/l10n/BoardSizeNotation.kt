package com.worksoc.goaicoach.ui.l10n

import com.worksoc.goaicoach.shared.domain.BoardSize

/**
 * 화면에 적는 판 크기 — 앱 전체가 **「19×19」(곱셈 기호) 하나로** 적는다.
 * 사용자 결정(2026-12-19, 한국어 문구 감사 `work/qa/261218_KO_WORDING_AUDIT.md` ①ⓑ 「앱 전체 ×로」).
 *
 * ⚠️ 영문 x(`19x19`)나 한국어 「19줄」을 새로 쓰지 말 것 — 버튼 · 기록 행 · 안내문 · 이어하기 · 사진 인식 칩이
 * 서로 다르게 적혀 있던 것을 이 함수 하나로 모았다. 일본어 · 중국어의 「19路」는 그 언어의 바둑 표기라 보류 중이다.
 */
internal fun boardSizeNotation(size: Int): String = "$size×$size"

internal fun boardSizeNotation(size: BoardSize): String = boardSizeNotation(size.value)
