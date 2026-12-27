package com.worksoc.goaicoach.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.worksoc.goaicoach.application.gamehistory.GameHistoryEntry
import com.worksoc.goaicoach.application.gamehistory.GameReplayData
import com.worksoc.goaicoach.application.gamehistory.ScoreSwingHighlight
import com.worksoc.goaicoach.application.gamehistory.encodeRezenGoShareUrl
import com.worksoc.goaicoach.application.gamehistory.findBiggestScoreSwing
import com.worksoc.goaicoach.presentation.KaTrainUxOptions
import com.worksoc.goaicoach.shared.domain.GameState
import com.worksoc.goaicoach.ui.board.GoBoard
import com.worksoc.goaicoach.ui.designsystem.AppRadius
import com.worksoc.goaicoach.ui.designsystem.AppSpacing
import com.worksoc.goaicoach.ui.designsystem.ShareCardPalette
import com.worksoc.goaicoach.ui.designsystem.StonePalette
import com.worksoc.goaicoach.ui.foundation.LocalAppPlatform
import com.worksoc.goaicoach.ui.foundation.rememberExternalUrlLauncher
import com.worksoc.goaicoach.ui.foundation.rememberTextShareLauncher
import com.worksoc.goaicoach.ui.guide.GuideBlockingOverlays
import com.worksoc.goaicoach.ui.l10n.UiStrings
import com.worksoc.goaicoach.ui.l10n.boardSizeNotation
import com.worksoc.goaicoach.ui.l10n.gameReplayShareCaptionFor
import com.worksoc.goaicoach.ui.l10n.gameReplayShareCopiedNoticeFor
import com.worksoc.goaicoach.ui.l10n.gameReplayShareCopyCtaFor
import com.worksoc.goaicoach.ui.l10n.gameReplayShareDialogTitleFor
import com.worksoc.goaicoach.ui.l10n.gameReplayShareOpenWebCtaFor
import com.worksoc.goaicoach.ui.l10n.gameReplaySharePrimaryCtaFor
import com.worksoc.goaicoach.ui.l10n.gameReplayShareSwingLineFor
import com.worksoc.goaicoach.ui.l10n.seatLabelsWithRanksFor

/**
 * 포켓 바둑 코치 원탭 기보 공유 & 자랑 카드 다이얼로그(Android · iOS 공용).
 *
 * - 현재 보고 있는 국면과 전체 수순을 `https://rezen.dev/g/#v1:...` 서버리스 웹 기보 뷰어 링크로 직렬화한다.
 * - `GoCoachApp` 셸 상태를 건드리지 않고 [GameReplayScreen] 안에서만 열고 닫는다.
 */
@Composable
internal fun GameShareCardDialog(
    entry: GameHistoryEntry,
    replay: GameReplayData,
    currentState: GameState,
    moveNumber: Int,
    lastMoveNumber: Int,
    scoreSwings: List<ScoreSwingHighlight>,
    strings: UiStrings,
    onDismiss: () -> Unit,
) {
    val language = strings.language
    val platform = LocalAppPlatform.current
    val shareText = rememberTextShareLauncher()
    val openExternalUrl = rememberExternalUrlLauncher()
    var copiedNotice by remember { mutableStateOf(false) }

    val (blackName, whiteName) = remember(entry.playerSetup, language) {
        seatLabelsWithRanksFor(strings, entry.playerSetup)
    }
    val outcomeLabel = remember(entry.winner, entry.isResign, entry.margin, language) {
        strings.gameHistoryOutcomeLabel(entry.winner, entry.isResign, entry.margin)
    }
    val biggestSwing = remember(scoreSwings) { findBiggestScoreSwing(scoreSwings) }
    val swingLine = remember(biggestSwing, language) {
        biggestSwing?.let { gameReplayShareSwingLineFor(language, it.moveNumber, it.swing) }
    }
    val title = remember(entry.boardSize, blackName, whiteName) {
        "${boardSizeNotation(entry.boardSize)} $blackName vs $whiteName"
    }
    val shareUrl = remember(entry.id, replay.moves, moveNumber, title, blackName, whiteName, outcomeLabel) {
        encodeRezenGoShareUrl(
            entry = entry,
            moves = replay.moves,
            step = moveNumber,
            currentState = currentState,
            title = title,
            blackName = blackName,
            whiteName = whiteName,
            resultLabel = outcomeLabel,
        )
    }
    val shareCaption = remember(entry.boardSize, blackName, whiteName, outcomeLabel, lastMoveNumber, swingLine, shareUrl, language) {
        gameReplayShareCaptionFor(
            language = language,
            boardSize = entry.boardSize,
            blackName = blackName,
            whiteName = whiteName,
            outcomeLabel = outcomeLabel,
            moveCount = lastMoveNumber,
            swingLine = swingLine,
            shareUrl = shareUrl,
        )
    }
    val previewUxOptions = remember {
        KaTrainUxOptions(
            showMoveNumbers = false,
            showMoveReview = false,
            showOwnershipOverlay = false,
            isDirectPlayEnabled = false,
            isPlayHapticEnabled = false,
            isPlayEffectEnabled = false,
        )
    }

    // 이 팝업이 떠 있는 동안 첫돌이 가이드가 뒤에서 "봤음"으로 소진되지 않도록 알린다.
    GuideBlockingOverlays.TrackWhileShown()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(AppRadius.Corner16),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(AppSpacing.Space16),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Space12),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = gameReplayShareDialogTitleFor(language),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismiss) {
                        Text(text = strings.close)
                    }
                }

                // 프리미엄 자랑 카드 미리보기
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(AppRadius.Corner14))
                        .background(ShareCardPalette.Background)
                        .border(1.5.dp, ShareCardPalette.Border, RoundedCornerShape(AppRadius.Corner14))
                        .padding(AppSpacing.Space12),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.Space8),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(ShareCardPalette.BadgeBackground)
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = outcomeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = ShareCardPalette.BadgeInk,
                                maxLines = 1,
                            )
                        }
                        Text(
                            text = "rezen.dev/g/",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = ShareCardPalette.AccentInk,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(StonePalette.Black)
                                .border(1.dp, ShareCardPalette.MutedInk, CircleShape),
                        )
                        Text(
                            text = blackName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ShareCardPalette.PrimaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            text = "vs",
                            style = MaterialTheme.typography.labelMedium,
                            color = ShareCardPalette.MutedInk,
                        )
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(StonePalette.White),
                        )
                        Text(
                            text = whiteName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ShareCardPalette.PrimaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }

                    if (swingLine != null) {
                        Text(
                            text = swingLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = ShareCardPalette.AccentInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        GoBoard(
                            gameState = currentState,
                            candidateMoves = emptyList(),
                            moveReviews = emptyList(),
                            ownershipEstimate = null,
                            uxOptions = previewUxOptions,
                            inputEnabled = false,
                            engineActivityIndicator = null,
                            modifier = Modifier.fillMaxWidth(),
                            onCoordinateTap = {},
                            isGameEnded = moveNumber == lastMoveNumber,
                        )
                    }

                    Text(
                        text = "${boardSizeNotation(entry.boardSize)} · $moveNumber / $lastMoveNumber",
                        style = MaterialTheme.typography.labelSmall,
                        color = ShareCardPalette.MutedInk,
                    )
                }

                if (copiedNotice) {
                    Text(
                        text = gameReplayShareCopiedNoticeFor(language),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Button(
                    onClick = { shareText(title, shareCaption) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = gameReplaySharePrimaryCtaFor(language),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.Space8),
                ) {
                    val secondaryButtonPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    OutlinedButton(
                        onClick = {
                            copiedNotice = platform.clipboard.setText(label = title, text = shareUrl)
                        },
                        contentPadding = secondaryButtonPadding,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = gameReplayShareCopyCtaFor(language),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        onClick = { openExternalUrl(shareUrl) },
                        contentPadding = secondaryButtonPadding,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = gameReplayShareOpenWebCtaFor(language),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
