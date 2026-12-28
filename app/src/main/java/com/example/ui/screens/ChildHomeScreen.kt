package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.config.RemoteAppConfigPolicy
import com.example.config.RemoteAppConfigStore
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.ChildFeedbackMapper
import com.example.data.ChildMissionPlan
import com.example.data.ChildMissionSelector
import com.example.data.CoachSession
import com.example.data.CurriculumStageConfig
import com.example.data.DailyMission
import com.example.data.DailyVoiceJourney
import com.example.data.JourneyStepType
import com.example.data.LearnerProfile
import com.example.data.SkillDomainId
import com.example.data.SpeechEvaluation
import com.example.data.UnifiedProgressReport
import com.example.ui.designsystem.MeebaAgeTheme
import com.example.ui.designsystem.MeebaDesignTokens
import com.example.ui.designsystem.MeebaIllustrationSticker
import com.example.ui.designsystem.MeebaMascotHeader
import com.example.ui.designsystem.MeebaMascotPose
import com.example.ui.designsystem.MeebaMissionHeroCard
import com.example.ui.designsystem.MeebaSectionHeader
import com.example.ui.designsystem.MeebaSpeakingActionCard
import com.example.ui.designsystem.MeebaStickerBadge
import com.example.ui.designsystem.MeebaStickerKind
import com.example.ui.designsystem.MeebaTypography

/**
 * Age-adaptive Child Home Screen powered by the Meeba Speak Design System:
 * - Little Speakers (4-6): Mascot-led, spacious, minimal text, big speaking CTA.
 * - Young Speakers (7-10): Fun speaking academy with skill shortcuts & progress preview.
 * - Confident Communicators (11-14) & Future Leaders (15-18): Clean, structured & mature.
 */
@Composable
fun ChildHomeScreen(
    learners: List<LearnerProfile>,
    activeLearner: LearnerProfile,
    missions: List<DailyMission>,
    evaluations: List<SpeechEvaluation>,
    coachSessions: List<CoachSession>,
    onSelectLearner: (String) -> Unit,
    onStartMission: (ChildMissionPlan) -> Unit,
    onOpenStudio: (ChildMissionPlan?) -> Unit,
    onOpenCoach: () -> Unit,
    onOpenLearn: () -> Unit,
    onOpenParentHub: () -> Unit,
    aiConsentGranted: Boolean = false,
    onOpenParentSafety: () -> Unit = onOpenParentHub,
    unifiedReport: UnifiedProgressReport? = null,
    onOpenRole: ((AIRoleId, String, String, SkillDomainId) -> Unit)? = null,
    dailyJourney: DailyVoiceJourney? = null,
    onOpenStoryWorld: ((String?) -> Unit)? = null,
    onOpenRealLife: ((String) -> Unit)? = null
) {
    val remoteSnapshot by RemoteAppConfigStore.snapshotFlow.collectAsStateWithLifecycle()
    val stage = CurriculumStageConfig.stageForBand(activeLearner.ageBand)
    val stageSpec = MeebaAgeTheme.rememberSpec(stage)
    val todayMission = remember(activeLearner.id, missions, evaluations.size) {
        ChildMissionSelector.selectTodayMission(activeLearner, missions, evaluations.size)
    }
    val progress = remember(activeLearner.id, missions, evaluations, coachSessions) {
        ChildFeedbackMapper.buildProgressSnapshot(activeLearner, missions, evaluations, coachSessions)
    }
    val rewards = remember(activeLearner.id, missions, evaluations, coachSessions) {
        ChildFeedbackMapper.buildRewardsSummary(activeLearner, missions, evaluations, coachSessions)
    }
    val latestBadge = rewards.badges.lastOrNull { it.unlocked }
    val showHindiHook = activeLearner.preferredLanguage.contains("Hindi", ignoreCase = true)

    val isLittle = stageSpec.isLittleSpeaker
    val isYoung = stageSpec.isYoungSpeaker
    val isMature = stageSpec.isMatureMode

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(stageSpec.screenBackground),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(stageSpec.sectionSpacing)
        ) {
            // Section 1 — Greeting Header with Mascot, Speaking Hook & Parent Hub Shield
            item(key = "home_header") {
                val hook = if (showHindiHook) stage.welcomeHookHindi else stage.welcomeHookEnglish
                MeebaMascotHeader(
                    learnerName = activeLearner.displayName,
                    stageSpec = stageSpec,
                    ageRangeLabel = stage.displayRange,
                    onOpenParentHub = onOpenParentHub,
                    subtitleHook = hook
                )
            }

            // Explicit consent notice when AI processing is paused (fail-closed UX)
            if (!aiConsentGranted) {
                item(key = "consent_banner") {
                    Surface(
                        color = MeebaDesignTokens.WarmCoralSoft,
                        shape = RoundedCornerShape(stageSpec.cardCornerRadius - 4.dp),
                        border = BorderStroke(1.dp, MeebaDesignTokens.WarmCoral.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = MeebaDesignTokens.WarmCoralDeep,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "AI feedback is paused",
                                    style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                    color = MeebaDesignTokens.MainText
                                )
                                Text(
                                    text = "You can still record and listen back. A parent can turn on AI feedback in Settings.",
                                    style = MeebaTypography.supporting(stage),
                                    color = MeebaDesignTokens.MutedText
                                )
                            }
                            TextButton(
                                onClick = onOpenParentSafety,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("child_home_parent_consent_button")
                            ) {
                                Text(
                                    text = "Parent",
                                    style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                    color = MeebaDesignTokens.WarmCoralDeep
                                )
                            }
                        }
                    }
                }
            }

            // Learner switcher when family has multiple profiles
            if (learners.size > 1) {
                item(key = "learner_switcher") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        learners.forEach { child ->
                            val selected = child.id == activeLearner.id
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectLearner(child.id) },
                                label = {
                                    Text(
                                        text = child.displayName,
                                        style = MeebaTypography.supporting(stage, child.displayName)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = stageSpec.accentHighlightSoft,
                                    selectedLabelColor = stageSpec.accentHighlight
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("switch_learner_${child.id}")
                            )
                        }
                    }
                }
            }

            // (Welcome hook integrated cleanly inside MeebaMascotHeader for compact visual focus)

            // Daily Voice Journey compact strip for Young Speakers+ (kept above mission for quick scanning)
            if (dailyJourney != null && !isLittle) {
                item(key = "daily_voice_journey") {
                    Surface(
                        color = stageSpec.cardBackground,
                        shape = RoundedCornerShape(stageSpec.cardCornerRadius),
                        border = BorderStroke(1.dp, stageSpec.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("daily_voice_journey_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val journeyHeading = if (showHindiHook) "आज की आवाज़ यात्रा" else "Daily Voice Journey"
                                Text(
                                    text = journeyHeading,
                                    style = MeebaTypography.supporting(stage, journeyHeading).copy(fontWeight = FontWeight.Bold),
                                    color = MeebaDesignTokens.MainText
                                )
                                Surface(
                                    color = MeebaDesignTokens.SoftBlueSoft,
                                    shape = RoundedCornerShape(100.dp)
                                ) {
                                    Text(
                                        text = "${dailyJourney.durationTarget.label} flexible",
                                        style = MeebaTypography.supporting(stage),
                                        color = MeebaDesignTokens.SoftBlueDeep,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                JourneyStepType.entries.forEach { step ->
                                    val isPrimary = step == JourneyStepType.SPEAK
                                    Surface(
                                        color = if (isPrimary) stageSpec.accentPrimary
                                        else MeebaDesignTokens.SurfaceMuted,
                                        shape = RoundedCornerShape(100.dp)
                                    ) {
                                        Text(
                                            text = step.label,
                                            style = MeebaTypography.supporting(stage),
                                            color = if (isPrimary) MeebaDesignTokens.SoftWhite
                                            else MeebaDesignTokens.MutedText,
                                            fontWeight = if (isPrimary) FontWeight.Bold else FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = dailyJourney.roleAssignment.rationale,
                                style = MeebaTypography.supporting(stage, dailyJourney.roleAssignment.rationale),
                                color = MeebaDesignTokens.MutedText
                            )
                        }
                    }
                }
            }

            // Section 2 — Today's Speaking Mission (Hero)
            item(key = "today_mission") {
                val missionProgress = if (progress.completedMissions > 0) {
                    (progress.weeklyActiveDays / 5f).coerceIn(0.15f, 1f)
                } else null
                MeebaMissionHeroCard(
                    badgeLabel = if (isMature) "TODAY'S BRIEF" else "TODAY'S MISSION",
                    title = todayMission.title,
                    instruction = todayMission.objective,
                    targetSkill = todayMission.targetSkill,
                    estimatedMinutes = todayMission.estimatedMinutes,
                    ctaLabel = stage.missionCtaLabel,
                    stageSpec = stageSpec,
                    heroImageRes = if (stageSpec.isPlayfulChildMode) {
                        R.drawable.img_meeba_speaking_hero_1797682536963
                    } else null,
                    onStartMission = { onStartMission(todayMission) },
                    onOpenMic = { onOpenStudio(todayMission) },
                    progressFraction = if (isYoung) missionProgress else null
                )
            }

            // Section 3 — Quick Speaking Activities (public speaking focused!)
            item(key = "quick_actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MeebaSectionHeader(
                        title = if (isLittle) "Let's Play & Speak" else "Quick Speaking Practice",
                        stageSpec = stageSpec
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MeebaSpeakingActionCard(
                            title = if (isLittle) "Speak Clearly" else "Speaking Studio",
                            subtitle = if (isLittle) "Talk with the mic" else "Record & feedback",
                            sticker = MeebaStickerKind.MICROPHONE,
                            backgroundColor = MeebaDesignTokens.MeebaTealSoft,
                            stageSpec = stageSpec,
                            thumbnailRes = MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.MICROPHONE_HERO),
                            onClick = { onOpenStudio(null) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_open_studio")
                        )
                        MeebaSpeakingActionCard(
                            title = if (isLittle) "Answer a Question" else "Speaking Coach",
                            subtitle = if (isLittle) "Chat with Meeba" else "1 question at a time",
                            sticker = MeebaStickerKind.SPEECH_BUBBLE,
                            backgroundColor = MeebaDesignTokens.Lavender,
                            stageSpec = stageSpec,
                            thumbnailRes = MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.CONVERSATION_ICON),
                            onClick = onOpenCoach,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_open_coach")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MeebaSpeakingActionCard(
                            title = if (isLittle) "Show & Tell" else "Speaking Skills",
                            subtitle = if (isLittle) "Fun speaking games" else "Guided categories",
                            sticker = MeebaStickerKind.STAGE,
                            backgroundColor = MeebaDesignTokens.WarmCoralSoft,
                            stageSpec = stageSpec,
                            thumbnailRes = R.drawable.img_meeba_skills_banner_1797682536761,
                            onClick = onOpenLearn,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_open_skills")
                        )
                        if (onOpenRealLife != null) {
                            MeebaSpeakingActionCard(
                                title = if (isLittle) "Speak About Yourself" else "Speak in Real Life",
                                subtitle = if (isLittle) "Share at home" else "Optional challenge",
                                sticker = MeebaStickerKind.AUDIENCE,
                                backgroundColor = MeebaDesignTokens.MintSoft,
                                stageSpec = stageSpec,
                                thumbnailRes = MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.SPEAKING_STAGE),
                                onClick = { onOpenRealLife(todayMission.title) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_open_real_life")
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            // Section 5 — Speaking Partners (age-filtered AI roles)
            if (onOpenRole != null) {
                item(key = "speaking_partners") {
                    val stageRoles = remember(stage, remoteSnapshot.roles) { AIRoleRegistry.rolesForStage(stage) }
                    val rotation = unifiedReport?.weeklyPlan?.rotationPlan
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MeebaSectionHeader(
                            title = if (isLittle) "Speaking Friends" else "AI Speaking Partners",
                            subtitle = "Simulated role-play • ${stageRoles.size} partners",
                            stageSpec = stageSpec
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            stageRoles.forEach { role ->
                                val isPrimaryMentor = role.id == AIRoleId.COACH
                                val rotatedStep = rotation?.steps?.firstOrNull { it.roleId == role.id }
                                val stickerKind = when (role.id) {
                                    AIRoleId.COACH, AIRoleId.STORYTELLING_COACH -> MeebaStickerKind.MICROPHONE
                                    AIRoleId.FRIEND -> MeebaStickerKind.CONVERSATION
                                    AIRoleId.TEACHER -> MeebaStickerKind.LIGHTBULB
                                    AIRoleId.INTERVIEWER -> MeebaStickerKind.THINKING
                                    AIRoleId.AUDIENCE -> MeebaStickerKind.AUDIENCE
                                    AIRoleId.DEBATE_PARTNER -> MeebaStickerKind.STAGE
                                    AIRoleId.PAPA_LISTENER, AIRoleId.MUMMY_QUESTIONER -> MeebaStickerKind.SPEECH_BUBBLE
                                }
                                val partnerPose = when (role.id) {
                                    AIRoleId.COACH -> MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.LISTENING)
                                    AIRoleId.INTERVIEWER, AIRoleId.TEACHER -> MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.THINKING)
                                    AIRoleId.AUDIENCE, AIRoleId.DEBATE_PARTNER -> MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.SPEAKING_STAGE)
                                    else -> MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.CONVERSATION_ICON)
                                }
                                Surface(
                                    onClick = {
                                        onOpenRole(
                                            role.id,
                                            rotation?.topic ?: role.starterTopics.first(),
                                            rotation?.learningObjective ?: role.learningObjective,
                                            rotation?.targetSkillDomain ?: role.primarySkillDomains.first()
                                        )
                                    },
                                    color = if (isPrimaryMentor) MeebaDesignTokens.MeebaTealSoft else stageSpec.cardBackground,
                                    shape = RoundedCornerShape(stageSpec.cardCornerRadius),
                                    border = BorderStroke(
                                        width = if (isPrimaryMentor || rotatedStep != null) 1.5.dp else 1.dp,
                                        color = when {
                                            isPrimaryMentor -> stageSpec.accentPrimary
                                            rotatedStep != null -> stageSpec.accentHighlight
                                            else -> stageSpec.cardBorder
                                        }
                                    ),
                                    shadowElevation = if (isPrimaryMentor && stageSpec.isPlayfulChildMode) 3.dp else 0.dp,
                                    modifier = Modifier
                                        .width(if (isLittle) 148.dp else 156.dp)
                                        .testTag("home_role_${role.id.code.lowercase()}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (stageSpec.isPlayfulChildMode) {
                                            MeebaIllustrationSticker(
                                                drawableRes = partnerPose,
                                                contentDescription = role.title,
                                                size = if (isPrimaryMentor) 52.dp else 44.dp,
                                                circular = true
                                            )
                                        } else {
                                            MeebaStickerBadge(
                                                kind = stickerKind,
                                                size = 42.dp,
                                                circular = true
                                            )
                                        }
                                        val badgeLabel = RemoteAppConfigPolicy.effectiveShortBadge(role.id, remoteSnapshot.roles[role.id])
                                        Text(
                                            text = badgeLabel,
                                            style = MeebaTypography.supporting(stage, badgeLabel).copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MeebaDesignTokens.MainText,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Surface(
                                            color = when {
                                                isPrimaryMentor -> stageSpec.accentPrimary
                                                rotatedStep != null -> stageSpec.accentHighlightSoft
                                                else -> MeebaDesignTokens.SurfaceMuted
                                            },
                                            shape = RoundedCornerShape(100.dp)
                                        ) {
                                            Text(
                                                text = when {
                                                    isPrimaryMentor -> "Primary Coach"
                                                    rotatedStep != null -> "This week"
                                                    else -> "AI Role-Play"
                                                },
                                                style = MeebaTypography.supporting(stage).copy(
                                                    fontSize = MeebaTypography.supporting(stage).fontSize * 0.9f
                                                ),
                                                color = when {
                                                    isPrimaryMentor -> MeebaDesignTokens.SoftWhite
                                                    rotatedStep != null -> stageSpec.accentHighlight
                                                    else -> MeebaDesignTokens.MutedText
                                                },
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Section 6 — Gentle Weekly Rhythm (no shaming or broken-streak pressure)
            item(key = "weekly_rhythm") {
                Surface(
                    color = stageSpec.cardBackground,
                    shape = RoundedCornerShape(stageSpec.cardCornerRadius),
                    border = BorderStroke(1.dp, stageSpec.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(stageSpec.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MeebaStickerBadge(
                                    kind = MeebaStickerKind.TROPHY,
                                    size = if (isLittle) 42.dp else 36.dp,
                                    circular = true
                                )
                                Text(
                                    text = if (isLittle) "My Speaking Stars" else "This Week's Rhythm",
                                    style = MeebaTypography.cardHeading(stage).copy(
                                        fontSize = MeebaTypography.body(stage).fontSize * 1.04f
                                    ),
                                    color = MeebaDesignTokens.MainText
                                )
                            }
                            Surface(
                                color = MeebaDesignTokens.MintSoft,
                                shape = RoundedCornerShape(100.dp)
                            ) {
                                Text(
                                    text = "${progress.weeklyActiveDays} active day(s)",
                                    style = MeebaTypography.supporting(stage),
                                    color = MeebaDesignTokens.MintDeep,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            repeat(7) { idx ->
                                val filled = idx < progress.weeklyActiveDays
                                Box(
                                    modifier = Modifier
                                        .size(if (isLittle) 38.dp else 34.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (filled) MeebaDesignTokens.SunshineYellow
                                            else MeebaDesignTokens.SurfaceMuted
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (filled) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Practised",
                                            tint = MeebaDesignTokens.SunshineYellowDeep,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (latestBadge != null) {
                            Text(
                                text = "Latest milestone: ${latestBadge.title} • ${rewards.totalStars} star(s)",
                                style = MeebaTypography.supporting(stage, latestBadge.title),
                                color = MeebaDesignTokens.MutedText
                            )
                        } else {
                            Text(
                                text = "Come back whenever you feel ready — there are never any missed-day backlogs.",
                                style = MeebaTypography.supporting(stage),
                                color = MeebaDesignTokens.MutedText
                            )
                        }
                    }
                }
            }

            // Section 7 — Supporting Story World (Little Speakers' "Share at Home" is already in Quick Speaking tiles above)

            if (onOpenStoryWorld != null) {
                item(key = "story_world_secondary") {
                    Surface(
                        onClick = { onOpenStoryWorld(null) },
                        color = stageSpec.cardBackground,
                        shape = RoundedCornerShape(stageSpec.cardCornerRadius),
                        border = BorderStroke(1.dp, stageSpec.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_open_story_world")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.img_story_little_bird_1797675498334),
                                contentDescription = "Meeba Story World",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(if (isMature) 56.dp else 66.dp)
                                    .clip(RoundedCornerShape(16.dp))
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Surface(
                                    color = MeebaDesignTokens.Lavender,
                                    shape = RoundedCornerShape(100.dp)
                                ) {
                                    Text(
                                        text = "BONUS ADVENTURE",
                                        style = MeebaTypography.supporting(stage).copy(
                                            fontSize = MeebaTypography.supporting(stage).fontSize * 0.85f
                                        ),
                                        color = MeebaDesignTokens.PlayfulPurpleDeep,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = "Story World",
                                    style = MeebaTypography.cardHeading(stage).copy(
                                        fontSize = MeebaTypography.body(stage).fontSize * 1.02f
                                    ),
                                    color = MeebaDesignTokens.MainText
                                )
                                Text(
                                    text = "Listen, retell & discuss bilingual stories",
                                    style = MeebaTypography.supporting(stage),
                                    color = MeebaDesignTokens.MutedText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            item(key = "bottom_spacer") { Spacer(Modifier.height(16.dp)) }
        }
    }
}
