# Engine

작성일: 2026-06-17
성격: 엔진 특성·탐색 방식·레벨 정책을 한 화면에서 보기 위한 상위 요약 문서. 상세 운영 규칙과 근거는 `ENGINE_API_CALL_POLICY.md`(2026-08-29 기준 637줄)에 그대로 있으며, 이 문서는 그것을 압축한 진입점이다.

## 한 줄 결론

대국 중 모든 판단(AI 착수, 사람 착수 리뷰, Top Moves 표시)은 같은 개념의 `TurnAnalysis`를 쓴다. UI는 엔진을 직접 호출하지 않고, `ARCHITECTURE.md`의 3계층(Extended API/Service — `EngineSessionClient`가 위치한 계층. 2026-07-30 재정의 이전에는 "4계층 Middleware"로 불렸다)이 목적별 분석 예산을 정해 `EngineSessionClient.analyzePosition(state, limit, searchMode)` 뒤로 숨긴다.

## 엔진 탐색 방식 2가지

엔진을 호출하는 방식은 `EngineSearchMode`로 정책화되어 있다(`shared/enginecontract/EngineSearchMode.kt`).

| 모드 | 정체 | 장점 | 비용 |
| --- | --- | --- | --- |
| `GtpStatefulFast` | 대국 GTP 엔진의 `kata-search_analyze_cancellable`을 쓰는 빠른 경로 — 취소하면 곧바로 멈춘다 | 엔진을 하나 더 띄우지 않고, 16방문에서 더 빠르다 | position-scoped가 아니라서 원격 서버 호환이 어렵고, 여러 후보를 안정적으로 받기 어려움 |
| `JsonPositionAnalysis` | 매 요청마다 `moves`/`maxVisits`/`overrideSettings.maxTime`을 명시하는 KataGo Analysis Engine JSON query | 후보군을 안정적으로 받음, 원격 서버와 호환되는 요청 형태, 캐시하기 좋음 | 엔진(신경망 약 0.5GB)을 하나 더 띄운다. 16방문에서는 GTP보다 느리다 |

### 실측: B16은 GTP가 빠르고, B32/B64는 역전된다

2026-06-13 맥북/폰 벤치마크에서 같은 포지션으로 두 모드를 비교했다(원본 로드맵 문서 `refactoring/ENGINE_SEARCH_MODE_ROADMAP_2026-06-13.md`는 2026-08-17 문서 보존 정책 전환으로 저장소에서 제거됐다 — 결론인 아래 표가 그 문서를 대체하며, 원문은 `git log --all --diff-filter=D -- '**/ENGINE_SEARCH_MODE_ROADMAP*'`로 복원할 수 있다). raw 데이터는 `measurements/engine-benchmark/search-mode-{mac,phone}-20260613/`에 남아 있다.

**폰 실기기 (`SM-S908N`, Eigen CPU backend, time cap 10000ms)**

| Visits | GTP 평균 | JSON 평균 | JSON/GTP |
| ---: | ---: | ---: | ---: |
| 16 (B16) | 3815ms | 4760ms | 1.25x (GTP가 빠름) |
| 32 (B32) | 7603ms | 3067ms | 0.40x (JSON이 훨씬 빠름) |
| 64 (B64) | 10168ms | 4995ms | 0.49x (JSON이 빠름) |

즉 B16에서는 GTP fast가 더 빠르지만, B32/B64로 올라가면 GTP가 오히려 더 느려지고 JSON position analysis가 역전해서 더 빨라진다. 이 결과 때문에 레벨별로 모드를 다르게 매핑한다(아래 표).

## 레벨별 매핑 — 엔진 서비스가 자동 선택

게임 도메인(5계층)에서 AI 캐릭터/레벨을 정할 때, 그 레벨에 맞는 탐색 모드가 자동으로 정해져 **엔진 서비스(3계층 Extended API/Service)** 로 내려간다. 사용자는 모드를 직접 선택하지 않는다.

⚠️ 이 자리는 2026-09-23 이전까지 *"미들웨어(4계층)"* 로 적혀 있었는데, 이 문서 「한 줄 결론」이 이미 정정해 둔 것과 정면으로 모순됐다. `ARCHITECTURE.md`의 4계층은 External Integration(외부 SDK 연동)이고, `EngineSessionClient`는 3계층이다. 정책 함수 자체는 `PlayLevelSetting.aiMoveSearchMode()`이며, 이를 호출해 3계층에 넘기는 쪽은 `match/MatchTurnOrchestration.kt`와 `application/autoai/AutoAiPolicyApplication.kt`다.

코드: `shared/policy/EngineAnalysisPolicy.kt`의 `PlayLevelSetting.aiMoveSearchMode()`

```kotlin
fun PlayLevelSetting.aiMoveSearchMode(): EngineSearchMode =
    if (group == PlayLevelGroup.FastBeginner) GtpStatefulFast else JsonPositionAnalysis
```

| 레벨 그룹 | 탐색 모드 | visits | 그룹 내부 기본 `timeMillis` | 후보 상한 |
| --- | --- | ---: | ---: | ---: |
| 빠른 초급 (1~5단계: 초보/하수/중수/고수/초고수) | `GtpStatefulFast` | 16 | 1000ms | 8 |
| 초급 (1~7단계) | `JsonPositionAnalysis` | 32 | 2000ms | 16 |
| 중급 (1~5단계) | `JsonPositionAnalysis` | 64 | 3000ms | 20 |
| 고급 (1~5단계) | `JsonPositionAnalysis` | 160 | 1000ms | 24 |

⚠️ **네 번째 열은 사용자가 고르는 값이 아니다**(2026-09-23 기준). `shared/policy/PlayLevel.kt`의 `PlayLevelGroup` enum이 들고 있는 **내부 기본값**이고, `PlayLevelSetting.analysisLimitWith()`가 `SearchTimeSettings.applyTo()`를 태우는 순간 **전역 탐색 시간 하나로 통째로 덮인다.** 즉 실제 대국에서 엔진에 내려가는 `timeMillis`는 레벨과 무관하게 사용자가 고른 **단일 `SearchTimeLimit`** 값이다(자세한 것은 `ENGINE_API_CALL_POLICY.md`의 `Search Time` 절). 이 열은 그 전역 설정을 태우지 않고 `analysisLimit`을 그대로 쓰는 경로에서만 보인다.

`빠른 초급`은 느린 기기에서도 쾌적한 대국 체감을 우선하는 모드이고, `초급` 이상은 후보군 안정성과 레벨링 정확도를 우선하는 모드다.

⚠️ **위 표는 코드에 정의된 4그룹 전부지만, 지금 사용자에게 실제로 노출되는 것은 `빠른 초급` 하나뿐이다**(2026-08-18~, 2026-08-29 확인). `ui/setup/PlayerSetupPanel.kt`는 `PlayLevelGroup.FastBeginner`만 참조하며, AI 선택 UI가 1뎁스로 간소화되면서 `초급`/`중급`/`고급`은 **코드는 보존한 채 UI에서 숨겨졌다**(커밋 `5bf3526`). 세 그룹의 정책 값은 위 표 그대로 유효하니 다시 켤 때 이 표를 쓰면 된다.

**구현 완료(2026-08-18)**: `빠른 초급`을 후보 분류(최적수/중급수/최하수) 기반 5단계(`초보`~`초고수`)로 재정립하는 계획이 승인·구현·배포됐다 — `FAST_BEGINNER_TIER_DESIGN.md`(11절이 최종 설계), 커밋 `5bf3526`. `PlayLevelGroup.FastBeginner.maxLevel = 5`이며 위 표는 이를 반영해 갱신됐다. 마이그레이션은 없었다.

> 이 문단은 2026-08-29까지 "검토 중 · 승인 대기 · 앱 미반영"으로 남아 있었다 — 계획서 쪽은 같은 날 "구현 완료"로 갱신됐는데 이 요약 문서가 따라가지 않아, 같은 저장소의 두 문서가 11일간 정면으로 모순됐다. **요약 문서(`ENGINE.md`)와 딥다이브/계획서는 같은 스레드에서 함께 갱신한다.**

## `candidateCount`가 뜻하는 것

`candidateCount`는 "엔진이 그 개수만큼 깊게 평가하라"는 강제값이 아니라 "앱이 응답 후보를 최대 몇 개까지 파싱/표시/레벨링에 쓸지"의 상한이다. 실제 scored 후보 수는 `maxVisits`/`maxTime`이 얼마나 채워졌는지에 달려 있다. 자세한 운영표(요청 10개 중 실제 1개/2개/3개/4개 이상일 때 레벨링 방식)는 `ENGINE_API_CALL_POLICY.md` → `candidateCount 의미` 섹션을 따른다.

**Top Moves 보드 표시**: `application/analysis/AnalysisSession.kt`의 `LightweightTopMoveCandidateCount = 5`. 2026-06-17 기준 최적수 보드 표시는 최대 5개 후보를 요청하며, `GoBoard.kt`의 `drawCandidateMoves()`가 1순위는 큰 원, 나머지는 작은 원으로 그린다. 이 분석은 명시적 search mode를 넘기지 않으므로 `EngineSessionClient.analyzePosition()`의 기본값인 `GtpStatefulFast`를 사용한다. 그리고 `topMovesAnalysisLimitFor()`가 `visits`를 `SearchTimeProfile.B16.visits`(16)로 **고정**하므로, Top Moves는 **상대 AI 레벨과 무관하게 항상 B16** 경량 분석이다(2026-09-23 기준).

## Visit과 강도의 관계 — 핵심만

- `visits`를 늘리면 평균적으로 더 좋은 수를 찾을 가능성은 높아지지만, 개선폭은 sublinear하게 줄어든다. B16→B32가 항상 "2배 강해짐"을 뜻하지 않는다.
- 낮은 visits에서는 신경망 policy prior가 높은 후보 위주로만 검색되어, prior가 낮은 후보는 의미 있게 평가되지 않을 수 있다.
- AI 착수 순위는 KataGo가 매긴 `moveInfos.order`를 신뢰한다. `pointLoss`는 순위를 뒤집는 기준이 아니라 표시/학습용 annotation이다.
- 전체 이론적 배경(MCTS exploration, `wideRootNoise`, playouts vs visits 차이)은 `ENGINE_API_CALL_POLICY.md` → `Visit의 의미와 탐색 원리` 섹션에 있다.

## AI vs AI 자동대국의 격리

`GtpStatefulFast`(빠른 초급)는 두 진영이 한 엔진의 **신경망 평가 캐시**를 나눠 쓰므로, AI vs AI 자동대국에서는 착수 분석 직전 `clearSearchCache()`를 호출해 앞 진영의 계산이 다음 진영에 섞이지 않게 막는다. 탐색 트리는 판을 세울 때마다 버려지므로 턴 사이에 이어지지 않는다(2026-12-27 확인 — 예전 문서의 「트리 재사용」은 사실이 아니었다). `JsonPositionAnalysis`(초급 이상)는 매 요청이 position-scoped라 이 격리가 필요 없다.

## 더 깊은 문서

| 문서 | 다룰 내용 |
| --- | --- |
| `engine/ENGINE_CONSTRAINTS.md` | **동시 처리가 되는가, 무엇이 막는가** — GTP·JSON·프로세스·iOS·메모리 제약과 실측 |
| `ENGINE_API_CALL_POLICY.md` | 호출 우선순위, candidateCount 운영표, visit 이론, 종국 GTP cap 정책, 진단 로그 수집, 캐시 품질/origin 전체 규칙, **search tree 재사용/격리 정책과 그 다음 실험** |
| `engine/ENGINE_STRENGTH_RESEARCH.md` | B16/B32/B64 실제 대국 강도 검증 결과 |
| `engine/ENGINE_STRENGTH_RESEARCH.md` | 레벨링용 후보수 확장 검토 — `refinePolicyMoves`가 엔진 어댑터에 이미 구현돼 있지만 AI 착수 경로에서는 항상 0으로 꺼져 있다는 점, 그 기능을 켰을 때의 후보수/latency 실측, 방향 권장안(아직 미반영) |
| `measurements/engine-benchmark/`, `measurements/engine-match/` | raw 벤치마크/대국 로그 |
