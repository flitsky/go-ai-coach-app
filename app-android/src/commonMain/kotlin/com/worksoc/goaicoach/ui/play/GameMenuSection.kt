package com.worksoc.goaicoach.ui.play

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worksoc.goaicoach.match.hasDeepSearchingAi
import com.worksoc.goaicoach.match.isKeptOutOfRegularSettings
import com.worksoc.goaicoach.platform.appBuildInfo
import com.worksoc.goaicoach.presentation.GameActionButtonRole
import com.worksoc.goaicoach.presentation.GameScreenState
import com.worksoc.goaicoach.presentation.GameUiEvent
import com.worksoc.goaicoach.ui.designsystem.AppElevation
import com.worksoc.goaicoach.ui.designsystem.AppRadius
import com.worksoc.goaicoach.ui.designsystem.AppSpacing
import com.worksoc.goaicoach.ui.designsystem.AppTextSize
import com.worksoc.goaicoach.ui.foundation.LocalAppPlatform
import com.worksoc.goaicoach.ui.home.LocalRankMeasureUiState
import com.worksoc.goaicoach.ui.l10n.LocalUiStrings
import com.worksoc.goaicoach.ui.l10n.UiLanguage
import com.worksoc.goaicoach.ui.l10n.exitGameActionFor
import com.worksoc.goaicoach.ui.l10n.finishedGameHomeActionFor
import com.worksoc.goaicoach.ui.quickactions.AppQuickActions
import com.worksoc.goaicoach.ui.setup.CompactScoringAndBoardSettingsPanel
import com.worksoc.goaicoach.ui.setup.KaTrainUxMenuButton
import com.worksoc.goaicoach.ui.setup.KaTrainUxMenuPanel
import com.worksoc.goaicoach.ui.setup.PlayerSetupPanel
import com.worksoc.goaicoach.ui.setup.SearchTimeSettingsPanel



/**
 * 대국 화면 최상단. **두 줄로 나뉜다**(#35, 2026-08-30 사용자 지시).
 *
 * ```
 * [빌드시각]        수순 12수            [♪][☰]      ← 진행 중
 * [← 홈]            수순 12수            [♪][☰]      ← 끝난 판(QA-01, 2026-11-23 — [FinishedGameHomeButton])
 * 흑: 사람 / 백: KataGo 초고수
 * ```
 *
 * **왜 수순이 위로 올라왔는가**: 원래 `수순 N수`는 `GameStatusPanel`의 가운데 칸에서 `착수`
 * 버튼 바로 위에 있었다. 대국 중 계속 보게 되는 값인데 버튼 부속처럼 보였고, 무엇보다 그
 * 자리는 착수 모드 스위치가 쓸 자리다(#37). 그래서 헤더로 올리면서 **흑/백 정보가 쓰던
 * 글자 크기·색을 그대로 물려받아** 이 화면에서 가장 눈에 띄는 텍스트가 되게 했다.
 *
 * **왜 흑/백 정보는 아래로 내려갔는가**: 대국 시작 시 한 번 확인하면 되는 정보라 수순보다
 * 중요도가 낮다. 빌드시각 바로 위 수준(`labelSmall`, 흐린 색)으로 낮추되, **폭은 한 줄
 * 전체를 쓴다** — 이전에는 가중치 1:2:1의 가운데 칸(화면 폭의 절반)에 갇혀 배율 2.0배에서
 * 3줄이 필요했다(#30). 폭이 두 배가 되고 글자가 작아져 그 압박이 통째로 사라졌다.
 *
 * 엔진이 연산 중이라는 신호(primary 색 + 굵게)는 흑/백 줄에 그대로 남긴다 — 중요도를 낮춘
 * 것이지 없앤 것이 아니다.
 */
@Composable
internal fun GameHeaderSection(
    screenState: GameScreenState,
    isDisplayMenuExpanded: Boolean,
    onDisplayMenuExpandedChange: (Boolean) -> Unit,
    /** 끝난 판의 「← 홈」이 부른다 — 메뉴의 「대국 나가기」 · 뒤로 키와 **같은 길**(셸의 `onExitGame`: 끝난 판이면 곧바로 홈). */
    onExitGame: () -> Unit = {},
) {
    val strings = LocalUiStrings.current
    // 개발자 모드는 설정 화면에서만 바뀐다 — 그 사이 대국 화면은 컴포지션에서 빠졌다 돌아오므로 한 번 읽으면 된다.
    val platform = LocalAppPlatform.current
    val showsBuildLabel = remember(platform) { platform.stores.developerMode.isEnabled() }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Space2),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // [1] 좌측 끝: 끝난 판이면 「← 홈」, 아니면 빌드타임 [260717 15:33] — **개발자 모드일 때만**(QA-13, 사용자 2026-11-23 ⓓ):
            //   보통 사용자에게는 빈자리이고, 폰에서 어느 빌드인지 볼 때는 개발자 모드(설정의 빌드 정보 10탭)를 켠다. 칸(가중치)은 그대로 둬 수순이 움직이지 않는다.
            // ⚠️ **끝난 판에서는 가중치를 풀어 알약이 제 폭을 갖는다**(QA-01) — 1:2 칸(360dp에서 55dp쯤)에 넣으면 「← ホーム」 · 「← Home」이
            //   배율 1.3에서 옆 칸의 수순과 겹쳤다(에뮬레이터 확인). 남는 폭은 [2]가 모두 갖고, 모자라면 수순 글자가 줄어든다.
            // ⚠️ 새 판 준비 중은 끝난 판이 아니다(QA-06, 2026-11-23) — `isGameEnded`는 아직 참이지만 빌드 표기를 그린다(`showsFinishedGame`).
            Box(
                modifier = if (screenState.showsFinishedGame) Modifier else Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (screenState.showsFinishedGame) {
                    FinishedGameHomeButton(onClick = onExitGame)
                } else if (showsBuildLabel) {
                    // ⚠️ **이 칸 안에서** 글자를 줄인다(QA-13, 2026-11-23) — 칸 밖으로 그리던 때(#275)는 「크게」(1.3) + 360dp에서 이 칸이
                    //   53dp쯤이라 옆 칸의 「수순 0수」와 겹쳤다. 줄어드는 쪽은 비중이 낮은 이 표기다(수순은 그대로). 안드로이드 보통 크기에서는 9sp
                    //   그대로 끝자리까지 보인다(#275가 지킨 것) — iOS는 글꼴이 넓어 보통에서도 조금 줄 수 있다(잘리지는 않는다). `softWrap = false`는 넘침을 폭으로만 재게 한다(함정 100 — iOS 글꼴이 넓다).
                    BasicText(
                        text = formatBuildTime(appBuildInfo.buildTime),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f),
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        autoSize = TextAutoSize.StepBased(minFontSize = 5.sp, maxFontSize = 9.sp),
                    )
                }
            }

            // [2] 가운데: 수순. `bodyMedium` + secondary는 **흑/백 줄이 쓰던 그대로**다 —
            // 두 정보의 우선순위를 맞바꾼 것이 이 항목의 요지이므로 서식도 함께 바꿔 준다.
            Box(
                modifier = Modifier.weight(2f),
                contentAlignment = Alignment.Center,
            ) {
                // 한 줄. 진행 중에는 이 칸(남는 폭의 2/3)에 늘 들어간다. 끝난 판에서 「← 홈」이 폭을 더 가져가 모자라면
                // 글자를 줄인다(QA-01 — 일본어 · 영어 배율 1.3, 360dp). 잘라 「…」로 만들지 않는다 — 수가 사라진다.
                val moveCountStyle = MaterialTheme.typography.bodyMedium
                BasicText(
                    text = "${strings.moveCountPrefix} ${screenState.gameState.moves.size}${strings.moveCountSuffix}",
                    style = moveCountStyle.copy(color = MaterialTheme.colorScheme.secondary, textAlign = TextAlign.Center),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = moveCountStyle.fontSize),
                )
            }

            // [3] 우측 끝: [빠른 버튼 묶음][메뉴 버튼] — 묶음(#270)은 모든 화면의 윗줄 오른쪽 끝에 서는 그것이다.
            // ⚠️ **이 칸만 가중치 없이 제 폭을 가진다**(2026-10-19). 1:2:1의 넷째 칸은 폭 360dp 폰에서 82dp라 버튼 둘(48 + ☰ 60여)이
            //   들어가지 않는다. 남는 폭을 [1]·[2]가 1:2로 나누므로 수순은 화면 한가운데에서 20dp쯤 왼쪽에 선다 — 판을 깎지 않는 쪽을 골랐다.
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppQuickActions()
                KaTrainUxMenuButton(
                    menuExpanded = isDisplayMenuExpanded,
                    onMenuExpandedChange = onDisplayMenuExpandedChange,
                )
            }
        }

        // [4] 아랫줄: 흑/백 엔진 설정. 폭을 통째로 쓰되 비중은 빌드시각 바로 위 수준으로 낮춘다.
        Text(
            text = strings.setupSummary(screenState.playerSetup, screenState.engine.name),
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelSmall,
            color = if (screenState.engine.isBusy) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.secondary.copy(alpha = 0.75f)
            },
            // 색만으로 구분하면 색맹 사용자에게 안 보인다 — 굵기도 함께 바꿔 이중으로 신호한다.
            fontWeight = if (screenState.engine.isBusy) FontWeight.Bold else FontWeight.Normal,
            // 폭이 한 줄 전체가 되고 글자가 `labelSmall`로 작아져, 예전 4줄 상한(#30)이
            // 필요했던 압박이 사라졌다. 그래도 엔진 이름은 길이 상한이 없으므로 2줄에서
            // 끊되 잘렸다는 사실은 보이게 한다.
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}


/**
 * 끝난 판에서만 윗줄 왼쪽에 서는 「← 홈」(QA-01, 사용자 2026-11-23 — 두 안의 화면을 보고 ⓐ를 골랐다).
 *
 * - 판이 끝나면 아래 단추가 「재대국 · 복기하기 · 대국 설정」으로 바뀌는데 **홈으로 가는 길이 화면에 없었다** — 뒤로 키(iOS엔 없다)나
 *   ☰ 세 화면 아래의 「대국 나가기」뿐이었다.
 * - **진행 중에는 그리지 않는다** — #175(2026-09-18)가 「대국 화면 왼쪽 위 나가기」를 오터치 = 대국 이탈이라 물렸다. 끝난 판에는 잃을 것이 없다.
 * - 모양은 오른쪽 끝 ☰([KaTrainUxMenuButton] — 기본 `OutlinedButton`)과 마주 보는 같은 테두리 알약. 안쪽 여백만 줄였다.
 *   폭은 이 알약이 정하고(윗줄의 [1] 칸이 끝난 판에서 가중치를 푼다), 수순 칸이 남는 폭을 쓴다.
 */
@Composable
private fun FinishedGameHomeButton(onClick: () -> Unit) {
    val strings = LocalUiStrings.current
    OutlinedButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = AppSpacing.Space10),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(AppSpacing.Space4))
        Text(finishedGameHomeActionFor(strings.language), maxLines = 1, softWrap = false)
    }
}

@Composable
internal fun ExpandedGameMenuSection(
    screenState: GameScreenState,
    selectedLanguage: UiLanguage,
    onLanguageChange: (UiLanguage) -> Unit,
    onEvent: (GameUiEvent) -> Unit,
    /**
     * '대국 나가기'(백로그 #175).
     *
     * ⚠️ **`GameUiEvent`가 아니라 콜백인 이유**: 나가기는 대국 상태를 바꾸는 일이 아니라 **화면
     * 이동**이고, 목적지를 아는 것은 `GoCoachApp`뿐이다.
     */
    onExitGame: () -> Unit = {},
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Space8),
    ) {
        // ⚠️ **#76이 지웠던 대국 설정이 2026-09-10에 돌아왔다** — 이번에는 사문이 아니다.
        // 그때 지운 것은 `showSettings`라는 **한 번도 true가 된 적 없는 게이트** 뒤의 죽은
        // 블록이었고, 그 안에 `PlayerSetupPanel`과 룰/판 패널이 들어 있었다. 되살린 이유는
        // 두 설정 화면이 **언어 하나만 겹치고 나머지가 서로 배타적**이었기 때문이다 —
        // 대국 중에는 계가·덤도 못 바꿨다. 사용자 결정(2026-09-10): *"대국 중에는 대국에
        // 집중하도록 메인에서 설정하게 하고, 깜빡한 사용자는 대국 화면에서도 바꿀 수 있게."*
        //
        // ⚠️ **다만 대국 설정 네 칸은 여기서 항상 잠긴다**(2026-09-10 사용자 결정). 이 화면에서
        // 바꿀 수 있는 것은 **언어·표시 옵션·탐색 시간**이고, 계가·덤·판 크기·접바둑은 보여만 준다.
        // 하루 전 판단(*"판의 모양과 셈법은 뜻이 다르니 계가·덤은 열어 둔다"*)을 실사용이 뒤집었다:
        //   ⓐ 넷이 같은 베이지 칸이라 **활성/비활성이 글자 농도로만 구분돼** 넷 다 잠긴 것처럼
        //      보이는데 둘만 열렸다 — *"비활성 같은데 눌리고 값도 바뀐다"*(사용자 제보).
        //   ⓑ 0수에서는 넷이 다 열리고 **한 수 두는 순간 둘만 잠기는** 경계가 생겼다.
        //   ⓒ 덤을 바꾸면 이미 둔 판의 점수가 **소급해** 바뀐다 — 형세·승률·최종 판정이 함께 튄다.
        // 잘못 시작했으면 기권하고 다시 여는 비용이 낮다는 것이 사용자 판단이다.
        // ⚠️ 순서를 메인 설정과 **같게** 유지할 것(언어 → 대국 설정 → 표시 → 탐색 시간).

        LanguageSettingsPanel(
            selectedLanguage = selectedLanguage,
            onLanguageChange = onLanguageChange,
        )

        PlayerSetupPanel(
            state = screenState.playerSetupUi,
            // ⚠️ **엔진이 바빠도 잠그지 않는다**(2026-09-30) — AI 대 AI에서는 늘 바빠 「사람」으로 되돌릴 수 없었다.
            //   바꾼 좌석은 다음 수부터 적용된다(`buildPlayerSetupChangePlan`).
            // ⚠️ 승급 대국의 좌석은 잠근다(백로그 #219) — 상대를 캐릭터로 바꾸거나 AI에게 넘기면 그 판은 더는 기력을 재는 판이 아니다.
            //   그 기록을 일반 대국으로 이어 둔 판(#320)도 같다 — 급수 AI는 여기서 고르는 상대가 아니라, 바꾸면 되돌릴 길이 없다.
            enabled = !screenState.playerSetup.isKeptOutOfRegularSettings(),
            onPlayerSetupChange = { setup -> onEvent(GameUiEvent.ChangePlayerSetup(setup)) },
        )

        // ⚠️ 네 칸 모두 **지금 판**(`gameState`)에서 읽는다(#94) — 접바둑만 설정에서 읽으면 이어한 판의 메뉴에
        // 설정의 접바둑이 섞여 보인다(설정 3점 + 이어한 호선 판 → "3점").
        CompactScoringAndBoardSettingsPanel(
            ruleset = screenState.gameState.ruleset,
            boardSize = screenState.gameState.boardSize,
            handicapCount = screenState.gameState.handicapCount,
            komi = screenState.gameState.komi,
            onRulesetChange = { ruleset -> onEvent(GameUiEvent.ChangeScoringRule(ruleset)) },
            onBoardSizeChange = { size -> onEvent(GameUiEvent.ChangeBoardSize(size)) },
            onHandicapCountChange = { count -> onEvent(GameUiEvent.ChangeHandicapCount(count)) },
            onKomiChange = { komi -> onEvent(GameUiEvent.ChangeKomi(komi)) },
            // ⚠️ **여기서는 조건 없이 잠근다**(2026-09-10 사용자 결정). 이 화면에 있다는 것
            // 자체가 *"대국 중"* 이므로 둘 곳이 아니다 — 「둔 수가 있고 안 끝났나」로 판정하면
            // **0수(막 시작해 아직 안 둔 판)에서 넷이 열려**, 한 수 두는 순간 잠기는 이상한
            // 경계가 생긴다(사용자 제보: *"시작 직후엔 열리는데 한 수 두면 계가·덤만 열린다"*).
            // *"아직 안 둔 판은 다음 대국 준비"* 라는 허용은 대국 화면 밖의 이야기다 — 로비는 늘 열려 있고,
            // 그 판정(#75)을 쓰던 설정 화면의 사본은 #256에서 빠지며 판정과 함께 지웠다.
            canChangeMatchSetup = false,
        )

        KaTrainUxMenuPanel(
            options = screenState.uxOptions,
            onOptionsChange = { nextOptions -> onEvent(GameUiEvent.ChangeUxOptions(nextOptions)) },
            isTopMovesEveryMove = screenState.actionButtons
                .firstOrNull { it.role == GameActionButtonRole.TopMoves }?.isFilled == true,
            onEveryMoveDisplayChange = { display, enabled -> onEvent(GameUiEvent.ChangeEveryMoveDisplay(display, enabled)) },
        )

        SearchTimeSettingsPanel(
            settings = screenState.searchTimeSettings,
            // 사람 모델이 있는 기기에서는 초고수도 탐색하지 않는다(7단 프로필, 2026-10-06) — 「제한이 길수록 세게 둔다」는 안내는 예전 방식으로
            // 물러난 기기(사람 모델을 못 쓰는 엔진)에서만 참이다. 사람 모델이 있는지는 승급 대국의 가용성과 같은 답이다.
            showsDeepSearchHint = screenState.playerSetup.hasDeepSearchingAi() && !LocalRankMeasureUiState.current.isAvailable,
            // 엔진이 바빠도 열어 둔다(2026-08-30). 이 값은 다음 엔진 호출부터 적용되므로
            // 진행 중인 탐색을 흔들지 않는다. 막아 두면 **AI 대 AI 대국에서 영영 못 만진다** —
            // 그 모드에서는 엔진이 사실상 항상 바쁘다.
            enabled = true,
            onSettingsChange = { settings -> onEvent(GameUiEvent.ChangeSearchTimeSettings(settings)) },
        )

        // ⚠️ **'엔진 성능 측정'은 2026-09-10에 개발자 섹션으로 옮겼다**(사용자 결정) —
        // 1~3분이 걸리는 진단이고, 대국 중에 누를 일이 아니다.
        // ⚠️ **'진단 로그 복사'는 여기 남긴다.** 그쪽은 사용자가 **문제를 신고하는 경로**라,
        // 개발자 모드 뒤로 숨기면 고장을 만난 사용자가 보고할 방법을 잃는다. 옮기라고 하신
        // 둘 중 이것만 남긴 이유가 그것이다.
        GameMenuActionsPanel(
            onCopyLog = { onEvent(GameUiEvent.CopyDebugReport) },
        )

        // **대국 나가기 — 메뉴의 맨 아래**(백로그 #175, 2026-09-18 사용자).
        //
        // ⚠️ **좌상단 이모지 안을 물리쳤다**(사용자에게 근거를 대고 확정): 그 자리는 헤더 2행이
        // 이미 쓰고 있고, 판 옆 가장자리라 **오터치가 곧 대국 이탈**이 된다. 무엇보다 나가는 길은
        // **이미 있었다** — 뒤로가기(`GoCoachApp`의 `BackHandler`)다. 진짜 문제는 *"길이 없다"* 가
        // 아니라 ***"길이 안 보인다"*** 였고, 메뉴 한 줄이면 오터치 없이 보이게 만든다.
        //
        // ⚠️ **뒤로가기와 같은 창을 연다**(셸의 `onExitGame`) — 진행 중이면 「대국을 나갈까요? · 나가려면 기권해야 해요」(취소 · 기권),
        // 끝난 판이면 곧바로 홈. 2026-09-18에는 *"확인 팝업을 두지 않는다 — '이어 하기'로 돌아온다"* 였으나 2026-10-07부터 뒤로가기가
        // 기권과 같은 일을 하게 되며 바뀌었다(QA-04에서 이 주석이 그 반대를 말하고 있던 것을 고쳤다, 2026-11-23).
        //
        // ⚠️ **`KaTrainUxMenuPanel` 안에 넣지 말 것** — 그 패널은 **설정 화면과 공유**한다
        // (그 파일의 주석). 안에 넣으면 대국 중이 아닌 설정 화면에도 '대국 나가기'가 생긴다.
        TextButton(
            onClick = onExitGame,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(exitGameActionFor(LocalUiStrings.current.language))
        }
    }
}

@Composable
internal fun LanguageSettingsPanel(
    selectedLanguage: UiLanguage,
    onLanguageChange: (UiLanguage) -> Unit,
) {
    val strings = LocalUiStrings.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppRadius.Corner8),
        tonalElevation = AppElevation.Level1,
        shadowElevation = AppElevation.Level0,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppSpacing.Space12),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Space8),
        ) {
            // 나열형(당시의 `SettingChoiceRow`, #76이 삭제)이 아니라 드롭다운이다(#34) — 언어가 늘어도 한 줄이
            // 무너지지 않는다. 라벨과 컨트롤을 한 행에 놓아 다른 설정 항목과 결을 맞춘다.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = strings.languageLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                LanguageDropdownChip(
                    selectedLanguage = selectedLanguage,
                    onLanguageChange = onLanguageChange,
                )
            }
        }
    }
}

/**
 * 언어 선택 드롭다운. **원래 홈 우상단 칩이었는데 설정 화면 안으로 들어왔다**(#34,
 * 2026-08-30 사용자 지시).
 *
 * 설정에 이미 언어 절이 있었지만 `SettingChoiceRow`(나열형, #76이 삭제)로 **지원 언어를 전부
 * 나열**하는 방식이라,
 * 언어가 늘수록 한 줄이 감당이 안 된다. 드롭다운은 항목이 몇 개든 칩 하나로 접힌다 —
 * 그래서 나열형을 버리고 이쪽을 남겼다.
 */
@Composable
internal fun LanguageDropdownChip(
    selectedLanguage: UiLanguage,
    onLanguageChange: (UiLanguage) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(AppRadius.Corner18))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable { expanded = true }
                .padding(horizontal = AppSpacing.Space14, vertical = AppSpacing.Space8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space4),
        ) {
            Text(
                text = "🌐 ${selectedLanguage.menuLabel}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = AppTextSize.Text12,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "▾",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = AppTextSize.Text12,
                fontWeight = FontWeight.Bold,
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            UiLanguage.entries.forEach { lang ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = lang.menuLabel,
                            fontWeight = if (lang == selectedLanguage) FontWeight.Bold else FontWeight.Normal,
                            color = if (lang == selectedLanguage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    onClick = {
                        expanded = false
                        onLanguageChange(lang)
                    },
                )
            }
        }
    }
}
