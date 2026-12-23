package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.storytelling.BedtimeProfile
import com.example.storytelling.DirectedStoryScript
import com.example.storytelling.NarrationSegment
import com.example.storytelling.NarratorPersonalityId
import com.example.storytelling.PlaybackStatus
import com.example.storytelling.SpeakerType
import com.example.storytelling.StoryPlayerUiState
import com.example.storytelling.TtsCapabilityDisclosure
import com.example.ui.theme.BilingualBlueBg
import com.example.ui.theme.BilingualBlueFg
import com.example.ui.theme.SoftLavenderBg
import com.example.ui.theme.SoftLavenderFg
import com.example.ui.theme.UnknownAmberBg
import com.example.ui.theme.UnknownAmberFg
import com.example.ui.theme.VerifiedGreenBg
import com.example.ui.theme.VerifiedGreenFg
import com.example.ui.theme.WarmNightBackground
import com.example.ui.theme.WarmNightOnBackground
import com.example.ui.theme.WarmNightOnSurfaceVariant
import com.example.ui.theme.SurfaceContainerDark
import com.example.ui.theme.SurfaceHighDark
import com.example.ui.theme.DarkLagoonPrimary
import kotlin.math.roundToInt

/**
 * Palette wrapper keeping Bedtime Mode soft and warm-dimmed without hardcoding colors inside widgets.
 */
data class StoryPlayerPalette(
    val container: Color,
    val highlightedSegment: Color,
    val onContainer: Color,
    val onContainerMuted: Color,
    val accent: Color,
    val borderAccent: Color
) {
    companion object {
        @Composable
        fun forMode(bedtime: Boolean): StoryPlayerPalette = if (bedtime) {
            StoryPlayerPalette(
                container = SurfaceContainerDark,
                highlightedSegment = SurfaceHighDark,
                onContainer = WarmNightOnBackground,
                onContainerMuted = WarmNightOnSurfaceVariant,
                accent = DarkLagoonPrimary,
                borderAccent = DarkLagoonPrimary.copy(alpha = 0.65f)
            )
        } else {
            StoryPlayerPalette(
                container = MaterialTheme.colorScheme.surfaceContainerLow,
                highlightedSegment = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                onContainer = MaterialTheme.colorScheme.onSurface,
                onContainerMuted = MaterialTheme.colorScheme.onSurfaceVariant,
                accent = MaterialTheme.colorScheme.primary,
                borderAccent = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun NarratorSelectorCard(
    selectedNarrator: NarratorPersonalityId,
    language: String,
    bedtimeMode: Boolean,
    palette: StoryPlayerPalette,
    onSelectNarrator: (NarratorPersonalityId) -> Unit
) {
    val isHindi = language == "Hindi"
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.container),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("story_narrator_selector")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.RecordVoiceOver,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = if (isHindi) "कथावाचक चुनें (काल्पनिक AI शैली)" else "Choose Your AI Storyteller",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.onContainer
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NarratorPersonalityId.entries.forEach { narrator ->
                    val selected = narrator == selectedNarrator
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectNarrator(narrator) },
                        label = {
                            Text(
                                text = if (isHindi) narrator.displayNameHindi else narrator.displayName,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("narrator_chip_${narrator.code.lowercase()}")
                    )
                }
            }

            Text(
                text = if (isHindi) selectedNarrator.shortTaglineHindi else "${selectedNarrator.shortTagline} • Best for ages ${selectedNarrator.bestForAges}",
                style = MaterialTheme.typography.bodySmall,
                color = palette.onContainerMuted
            )

            Surface(
                color = if (bedtimeMode) WarmNightBackground else SoftLavenderBg.copy(alpha = 0.7f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isHindi) NarratorPersonalityId.AI_PERSONA_DISCLOSURE_HI
                    else NarratorPersonalityId.AI_PERSONA_DISCLOSURE,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (bedtimeMode) WarmNightOnSurfaceVariant else SoftLavenderFg,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
fun VoiceEngineStatusBadge(
    disclosure: TtsCapabilityDisclosure,
    bedtimeMode: Boolean,
    activeSegmentNeural: Boolean = false,
    lastLatencyMs: Long = 0L,
    lastServedFromCache: Boolean = false,
    fallbackReason: String? = null
) {
    var expanded by remember { mutableStateOf(false) }
    val showingCloudLive = disclosure.isNeuralExpressive && activeSegmentNeural
    val bg = when {
        bedtimeMode -> SurfaceContainerDark
        showingCloudLive -> VerifiedGreenBg.copy(alpha = 0.8f)
        else -> UnknownAmberBg.copy(alpha = 0.78f)
    }
    val fg = when {
        bedtimeMode -> WarmNightOnSurfaceVariant
        showingCloudLive -> VerifiedGreenFg
        else -> UnknownAmberFg
    }

    val statusText = when {
        showingCloudLive && lastServedFromCache -> "${disclosure.badgeLabel} (Cached)"
        showingCloudLive && lastLatencyMs > 0L -> "${disclosure.badgeLabel} (${lastLatencyMs} ms)"
        !activeSegmentNeural && disclosure.isNeuralExpressive && fallbackReason != null -> "On-Device Fallback TTS (Cloud unavailable)"
        else -> disclosure.badgeLabel
    }

    Surface(
        onClick = { expanded = !expanded },
        color = bg,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("story_voice_engine_badge")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (showingCloudLive) Icons.Rounded.AutoAwesome else Icons.Rounded.Info,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = fg,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (expanded) "Hide" else "Details",
                    style = MaterialTheme.typography.labelSmall,
                    color = fg
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = disclosure.honestExplanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = fg.copy(alpha = 0.92f)
                    )
                    if (!fallbackReason.isNullOrBlank()) {
                        Text(
                            text = "Reason: $fallbackReason",
                            style = MaterialTheme.typography.labelSmall,
                            color = fg.copy(alpha = 0.86f)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DirectedStoryTranscriptCard(
    script: DirectedStoryScript,
    activeSegmentIndex: Int,
    language: String,
    bedtimeMode: Boolean,
    palette: StoryPlayerPalette,
    onJumpToSegment: (Int) -> Unit
) {
    val isHindi = language == "Hindi"
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.container),
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("story_directed_transcript")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isHindi) "कहानी साथ-साथ पढ़ें" else "Follow Along",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.onContainer
                )
                val totalSecs = script.estimatedDurationSeconds.coerceAtLeast(1)
                val durationLabel = if (totalSecs >= 60) {
                    val m = totalSecs / 60
                    val s = totalSecs % 60
                    if (s > 0) "~${m}m ${s}s" else "~${m}m"
                } else "~${totalSecs}s"
                Text(
                    text = "${script.segments.size} parts • $durationLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.onContainerMuted
                )
            }

            if (script.characterCast.isNotEmpty() && !bedtimeMode) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    script.characterCast.take(4).forEach { member ->
                        Surface(
                            color = BilingualBlueBg.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = member.characterName,
                                style = MaterialTheme.typography.labelSmall,
                                color = BilingualBlueFg,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            var lastSceneShown = -1
            script.segments.forEach { segment ->
                if (segment.sceneNumber != lastSceneShown && segment.sceneTitle.isNotBlank()) {
                    lastSceneShown = segment.sceneNumber
                    Text(
                        text = "Scene ${segment.sceneNumber} · ${segment.sceneTitle}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.accent,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                    )
                }
                SegmentRowItem(
                    segment = segment,
                    isActive = segment.segmentIndex == activeSegmentIndex,
                    isHindi = isHindi,
                    bedtimeMode = bedtimeMode,
                    palette = palette,
                    onClick = { onJumpToSegment(segment.segmentIndex) }
                )
            }
        }
    }
}

@Composable
private fun SegmentRowItem(
    segment: NarrationSegment,
    isActive: Boolean,
    isHindi: Boolean,
    bedtimeMode: Boolean,
    palette: StoryPlayerPalette,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (isActive) palette.highlightedSegment else Color.Transparent,
        border = if (isActive) BorderStroke(1.5.dp, palette.borderAccent) else null,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("story_segment_${segment.segmentIndex}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val isDialogue = segment.speakerType == SpeakerType.CHARACTER
                Surface(
                    color = when {
                        bedtimeMode -> WarmNightBackground
                        isDialogue -> BilingualBlueBg
                        else -> SoftLavenderBg
                    },
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = segment.speakerName,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            bedtimeMode -> palette.accent
                            isDialogue -> BilingualBlueFg
                            else -> SoftLavenderFg
                        },
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = if (isHindi) segment.emotion.labelHindi else segment.emotion.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.onContainerMuted
                )
            }
            Text(
                text = if (segment.speakerType == SpeakerType.CHARACTER) "“${segment.text}”" else segment.text,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                color = palette.onContainer
            )
        }
    }
}

@Composable
fun StoryTransportControlCard(
    playerState: StoryPlayerUiState,
    palette: StoryPlayerPalette,
    onPlayPause: () -> Unit,
    onRestart: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onVolumeChange: (Float) -> Unit
) {
    val isBedtime = playerState.isBedtimeActive
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.container),
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("story_transport_controls")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (playerState.status) {
                        PlaybackStatus.LOADING -> "Preparing narration…"
                        PlaybackStatus.PLAYING -> "Playing • ${playerState.narratorId.displayName}"
                        PlaybackStatus.PAUSED -> "Paused"
                        PlaybackStatus.COMPLETED -> "Story finished"
                        PlaybackStatus.SLEEP_TIMER_PAUSED -> "Sleep timer paused gently"
                        PlaybackStatus.ERROR -> "Playback paused"
                        PlaybackStatus.IDLE -> "Ready to listen"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.onContainer
                )
                Text(
                    text = "${(playerState.activeSegmentIndex + 1).coerceAtMost(playerState.totalSegments.coerceAtLeast(1))} / ${playerState.totalSegments.coerceAtLeast(1)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.onContainerMuted
                )
            }

            LinearProgressIndicator(
                progress = { playerState.progressFraction },
                color = palette.accent,
                trackColor = palette.onContainerMuted.copy(alpha = 0.22f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
            )

            playerState.lastError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isBedtime) WarmNightOnSurfaceVariant else MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = onPrevious,
                    enabled = playerState.activeSegmentIndex > 0,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (isBedtime) WarmNightBackground else MaterialTheme.colorScheme.secondaryContainer
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("story_prev_segment_button")
                ) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous part")
                }

                Button(
                    onClick = onPlayPause,
                    colors = if (isBedtime) {
                        ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = WarmNightBackground
                        )
                    } else ButtonDefaults.buttonColors(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("story_listen_tts_button")
                ) {
                    Icon(
                        imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            playerState.isPlaying -> "Pause"
                            playerState.status == PlaybackStatus.PAUSED -> "Resume"
                            playerState.status == PlaybackStatus.COMPLETED -> "Listen Again"
                            else -> "Play Story"
                        }
                    )
                }

                FilledTonalIconButton(
                    onClick = onNext,
                    enabled = playerState.activeSegmentIndex < (playerState.totalSegments - 1),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (isBedtime) WarmNightBackground else MaterialTheme.colorScheme.secondaryContainer
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("story_next_segment_button")
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next part")
                }

                FilledTonalIconButton(
                    onClick = onRestart,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (isBedtime) WarmNightBackground else MaterialTheme.colorScheme.secondaryContainer
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("story_restart_button")
                ) {
                    Icon(Icons.Rounded.Replay, contentDescription = "Restart story")
                }
            }

            // Speed controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pace",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onContainerMuted
                )
                val speeds = if (isBedtime) listOf(0.75f, 0.85f, 0.92f) else listOf(0.8f, 0.9f, 1.0f, 1.15f)
                speeds.forEach { spd ->
                    FilterChip(
                        selected = kotlin.math.abs(playerState.playbackSpeed - spd) < 0.03f,
                        onClick = { onSpeedChange(spd) },
                        label = { Text("${spd}×") },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }

            // Volume slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = "Story volume",
                    tint = palette.onContainerMuted,
                    modifier = Modifier.size(20.dp)
                )
                Slider(
                    value = playerState.volume,
                    onValueChange = onVolumeChange,
                    valueRange = if (isBedtime) 0.1f..0.72f else 0.1f..1.0f,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("story_volume_slider")
                )
                Text(
                    text = "${(playerState.volume * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.onContainerMuted
                )
            }
        }
    }
}

@Composable
fun BedtimeModeCard(
    profile: BedtimeProfile,
    remainingSeconds: Int?,
    palette: StoryPlayerPalette,
    onToggleBedtime: (Boolean) -> Unit,
    onSelectTimerMinutes: (Int) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.container),
        border = if (profile.enabled) BorderStroke(1.dp, palette.borderAccent) else null,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("story_bedtime_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = "Bedtime Calm Mode",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = palette.onContainer
                        )
                        Text(
                            text = "Soft voice • No quizzes, mic, or autoplay",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.onContainerMuted
                        )
                    }
                }
                Switch(
                    checked = profile.enabled,
                    onCheckedChange = onToggleBedtime,
                    modifier = Modifier.testTag("story_bedtime_toggle")
                )
            }

            AnimatedVisibility(visible = profile.enabled) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        val countdownText = remainingSeconds?.let { sec ->
                            val m = sec / 60
                            val s = sec % 60
                            "Sleep timer: ${m}:${s.toString().padStart(2, '0')} left"
                        } ?: "Parent sleep timer: ${profile.sleepTimerMinutes} min"
                        Text(
                            text = countdownText,
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.onContainer
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BedtimeProfile.AVAILABLE_TIMERS_MINUTES.forEach { mins ->
                            FilterChip(
                                selected = profile.sleepTimerMinutes == mins,
                                onClick = { onSelectTimerMinutes(mins) },
                                label = { Text("${mins}m") },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("bedtime_timer_$mins")
                            )
                        }
                    }
                    Text(
                        text = "Calm bedtime listening is never tracked for scores, streaks, or mastery.",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.onContainerMuted
                    )
                }
            }
        }
    }
}
