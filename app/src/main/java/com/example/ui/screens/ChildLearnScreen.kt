package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.AcademyRoadmapItem
import com.example.data.AcademyStatus
import com.example.data.ChildMissionPlan
import com.example.data.ChildMissionSelector
import com.example.data.CommunicationCurriculum
import com.example.data.CurriculumLevelId
import com.example.data.CurriculumStageConfig
import com.example.data.LearnerProfile
import com.example.data.SkillDomainId
import com.example.data.StorytellingAcademyCatalog
import com.example.data.StorytellingActivity
import com.example.ui.designsystem.MeebaAgeTheme
import com.example.ui.designsystem.MeebaDesignTokens
import com.example.ui.designsystem.MeebaMascotPose
import com.example.ui.designsystem.MeebaSectionHeader
import com.example.ui.designsystem.MeebaSkillCard
import com.example.ui.designsystem.MeebaStickerBadge
import com.example.ui.designsystem.MeebaStickerKind
import com.example.ui.designsystem.MeebaTypography

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import com.example.data.FoundationCurriculumBatch1
import com.example.data.FoundationLesson
import com.example.data.FoundationWeekSummary

private data class SkillModuleUi(
    val id: String,
    val domain: SkillDomainId,
    val title: String,
    val description: String,
    val sticker: MeebaStickerKind,
    val ctaLabel: String,
    val coachTopic: String,
    val preferredRole: AIRoleId?,
    val cardColor: Color,
    val accentColor: Color,
    @DrawableRes val thumbnailRes: Int? = null
)

/**
 * Age-adaptive Child Learn Screen.
 * Prioritizes core public-speaking & communication skill categories first,
 * integrates Batch 1 Weeks 1–4 structured lessons for Little Speakers (4–6) & Young Speakers (7–10),
 * keeps Storytelling / Story World as a secondary supporting adventure module,
 * and preserves all existing testTags and navigation callbacks.
 */
@Composable
fun ChildLearnScreen(
    learner: LearnerProfile,
    onLaunchMission: (ChildMissionPlan) -> Unit,
    onOpenCoachWithTopic: (String) -> Unit,
    currentLevel: CurriculumLevelId = CurriculumLevelId.L1_SPEAK_FREELY,
    onOpenRole: ((AIRoleId, String, String, SkillDomainId) -> Unit)? = null,
    onOpenStoryWorld: ((String?) -> Unit)? = null,
    onOpenCoachLesson: ((FoundationLesson) -> Unit)? = null
) {
    val stage = CurriculumStageConfig.stageForBand(learner.ageBand)
    val stageSpec = MeebaAgeTheme.rememberSpec(stage)
    val isLittle = stageSpec.isLittleSpeaker
    val isYoung = stageSpec.isYoungSpeaker

    val skillModules = remember(stage) { buildStageSkillModules(stage) }
    val supportsFoundationBatch1 = remember(stage) { FoundationCurriculumBatch1.supportsStage(stage) }
    var selectedWeek by remember(stage) { mutableIntStateOf(1) }
    val weekSummary = remember(stage, selectedWeek) {
        FoundationCurriculumBatch1.weekSummary(stage, selectedWeek)
    }
    val weekLessons = remember(stage, selectedWeek) {
        FoundationCurriculumBatch1.lessonsForStageAndWeek(stage, selectedWeek)
    }
    val stageActivities = remember(stage) {
        StorytellingAcademyCatalog.activitiesForStage(stage)
    }
    val allOtherAcademies = remember {
        StorytellingAcademyCatalog.roadmap.filter { it.id != "AC-STORY" }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(stageSpec.screenBackground),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .testTag("child_learn_list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header — Public Speaking & Communication First
            item(key = "learn_header") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = if (isLittle) MeebaDesignTokens.Lavender else MeebaDesignTokens.SoftBlueSoft,
                        shape = RoundedCornerShape(100.dp)
                    ) {
                        Text(
                            text = "${stage.title} • Ages ${stage.displayRange}",
                            style = MeebaTypography.supporting(stage, stage.title),
                            color = if (isLittle) MeebaDesignTokens.PlayfulPurpleDeep else MeebaDesignTokens.SoftBlueDeep,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = if (stageSpec.isMatureMode) "Communication Skill Tracks"
                        else "Let's Build Your Speaking Skills!",
                        style = MeebaTypography.mainHeading(stage),
                        color = MeebaDesignTokens.MainText
                    )
                    Text(
                        text = if (isLittle) "Pick a fun speaking game and use your voice!"
                        else "Learn something new. Practise it. Use your voice.",
                        style = MeebaTypography.body(stage),
                        color = MeebaDesignTokens.MutedText
                    )
                }
            }

            // Speaking Skills hero illustration card (playful stages only)
            if (stageSpec.isPlayfulChildMode) {
                item(key = "learn_skills_banner") {
                    Surface(
                        shape = RoundedCornerShape(stageSpec.heroCornerRadius),
                        color = Color.Transparent,
                        border = BorderStroke(1.5.dp, stageSpec.cardBorder),
                        shadowElevation = 3.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(MeebaDesignTokens.Lavender, MeebaDesignTokens.SoftWhite)
                                    )
                                )
                                .padding(10.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.img_meeba_skills_banner_1797682536761),
                                contentDescription = "Public speaking skills illustration",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (isLittle) 176.dp else 156.dp)
                                    .clip(RoundedCornerShape(stageSpec.heroCornerRadius - 6.dp))
                            )
                        }
                    }
                }
            }

            // Primary Section: Age-appropriate Communication Skill Modules
            item(key = "learn_skills_header") {
                MeebaSectionHeader(
                    title = if (isLittle) "My Speaking Games" else "Core Speaking Skills",
                    subtitle = "${skillModules.size} skill tracks ready to practise",
                    stageSpec = stageSpec
                )
            }

            items(skillModules, key = { it.id }) { module ->
                val roleAvailable = module.preferredRole != null &&
                    onOpenRole != null &&
                    AIRoleRegistry.isRoleAvailableForStage(module.preferredRole, stage)
                MeebaSkillCard(
                    title = module.title,
                    description = module.description,
                    sticker = module.sticker,
                    stageSpec = stageSpec,
                    ctaLabel = module.ctaLabel,
                    enabled = true,
                    badgeLabel = if (isLittle) null else module.domain.code,
                    cardColor = if (stageSpec.isPlayfulChildMode) module.cardColor else stageSpec.cardBackground,
                    borderTint = if (stageSpec.isPlayfulChildMode) MeebaDesignTokens.SoftWhite else stageSpec.cardBorder,
                    accentTint = module.accentColor,
                    thumbnailRes = module.thumbnailRes,
                    onClick = {
                        if (roleAvailable && module.preferredRole != null && onOpenRole != null) {
                            onOpenRole(
                                module.preferredRole,
                                module.coachTopic,
                                module.description,
                                module.domain
                            )
                        } else {
                            onOpenCoachWithTopic(module.coachTopic)
                        }
                    },
                    modifier = Modifier.testTag("learn_skill_${module.domain.code.lowercase()}")
                )
            }

            // Foundation Curriculum Batch 1 (Weeks 1–4) for Little Speakers (4–6) and Young Speakers (7–10)
            if (supportsFoundationBatch1 && weekSummary != null) {
                item(key = "learn_foundation_header") {
                    Spacer(Modifier.height(6.dp))
                    MeebaSectionHeader(
                        title = if (isLittle) "Weeks 1–4 Speaking Lessons" else "24-Week Foundation • Weeks 1–4",
                        subtitle = "English, हिंदी & Hinglish • ${stage.durationLabel} per lesson",
                        stageSpec = stageSpec
                    )
                }

                item(key = "learn_foundation_weeks") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        (1..4).forEach { week ->
                            val selected = selectedWeek == week
                            FilterChip(
                                selected = selected,
                                onClick = { selectedWeek = week },
                                label = {
                                    Text(
                                        text = "Week $week",
                                        style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = stageSpec.accentPrimary,
                                    selectedLabelColor = MeebaDesignTokens.SoftWhite
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("learn_week_chip_$week")
                            )
                        }
                    }
                }

                item(key = "learn_foundation_week_summary") {
                    FoundationWeekBannerCard(
                        summary = weekSummary,
                        stageSpec = stageSpec
                    )
                }

                items(weekLessons, key = { it.lessonId }) { lesson ->
                    FoundationLessonCard(
                        lesson = lesson,
                        learnerPreferredLanguage = learner.preferredLanguage,
                        stageSpec = stageSpec,
                        onLaunchMission = {
                            onLaunchMission(FoundationCurriculumBatch1.toChildMissionPlan(lesson, learner))
                        },
                        onPracticeWithCoach = {
                            if (onOpenCoachLesson != null) {
                                onOpenCoachLesson(lesson)
                            } else {
                                onOpenCoachWithTopic("${lesson.lessonId}: ${lesson.title}")
                            }
                        }
                    )
                }
            }

            // Guided Speaking Activities (preserves existing StorytellingAcademyCatalog activities & testTags)
            item(key = "learn_activities_header") {
                Spacer(Modifier.height(6.dp))
                MeebaSectionHeader(
                    title = if (isLittle) "Say & Tell Activities" else "Guided Speaking Activities",
                    subtitle = "${stageActivities.size} bilingual missions ready now",
                    stageSpec = stageSpec
                )
            }

            items(stageActivities, key = { it.id }) { activity ->
                SpeakingActivityRowCard(
                    activity = activity,
                    stageSpec = stageSpec,
                    onClick = {
                        val plan = ChildMissionSelector.fromStorytellingActivity(activity, learner, stage)
                        onLaunchMission(plan)
                    }
                )
            }

            // Secondary Section: Story World placed AFTER core communication skills
            if (onOpenStoryWorld != null) {
                item(key = "learn_story_world_header") {
                    Spacer(Modifier.height(6.dp))
                    MeebaSectionHeader(
                        title = "Explore More Speaking Adventures",
                        subtitle = "Supporting Story World module",
                        stageSpec = stageSpec
                    )
                }
                item(key = "learn_story_world_card") {
                    Surface(
                        onClick = { onOpenStoryWorld(null) },
                        color = stageSpec.cardBackground,
                        shape = RoundedCornerShape(stageSpec.cardCornerRadius),
                        border = BorderStroke(1.dp, stageSpec.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("learn_open_story_world_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.img_story_little_bird_1797675498334),
                                contentDescription = "Meeba Story World",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(if (isLittle) 82.dp else 72.dp)
                                    .clip(RoundedCornerShape(18.dp))
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(
                                    color = MeebaDesignTokens.Lavender,
                                    shape = RoundedCornerShape(100.dp)
                                ) {
                                    Text(
                                        text = "STORY WORLD",
                                        style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                        color = MeebaDesignTokens.PlayfulPurpleDeep,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = "Meeba Story World",
                                    style = MeebaTypography.cardHeading(stage).copy(
                                        fontSize = MeebaTypography.body(stage).fontSize * 1.04f
                                    ),
                                    color = MeebaDesignTokens.MainText
                                )
                                Text(
                                    text = "Listen, retell & discuss bilingual stories",
                                    style = MeebaTypography.supporting(stage),
                                    color = MeebaDesignTokens.MutedText
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Open Story World",
                                tint = stageSpec.accentHighlight
                            )
                        }
                    }
                }
            }

            // AI Role-Play Studio (only age-appropriate enabled roles)
            if (onOpenRole != null) {
                item(key = "learn_roles_header") {
                    Spacer(Modifier.height(6.dp))
                    MeebaSectionHeader(
                        title = if (isLittle) "Speaking Friends" else "AI Role-Play Studio",
                        subtitle = "Simulated partners matched to ${stage.title}",
                        stageSpec = stageSpec
                    )
                }
                val visibleRoles = if (isLittle) {
                    AIRoleRegistry.roles.filter { AIRoleRegistry.isRoleAvailableForStage(it.id, stage) }
                } else {
                    AIRoleRegistry.roles
                }
                items(visibleRoles, key = { "role_${it.id.code}" }) { role ->
                    val enabled = AIRoleRegistry.isRoleAvailableForStage(role.id, stage)
                    val isPrimaryCoach = role.id == AIRoleId.COACH
                    val roleThumbnail = when (role.id) {
                        AIRoleId.COACH -> MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.LISTENING)
                        AIRoleId.INTERVIEWER, AIRoleId.TEACHER -> MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.THINKING)
                        AIRoleId.AUDIENCE, AIRoleId.DEBATE_PARTNER -> MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.SPEAKING_STAGE)
                        else -> MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.CONVERSATION_ICON)
                    }
                    MeebaSkillCard(
                        title = role.title,
                        description = if (enabled) role.tagline else "Available in a higher age stage",
                        sticker = stickerForRole(role.id),
                        stageSpec = stageSpec,
                        ctaLabel = "Practise (${role.defaultDurationMinutes} min)",
                        enabled = enabled,
                        badgeLabel = if (isPrimaryCoach) "Primary Mentor" else null,
                        cardColor = if (isPrimaryCoach && stageSpec.isPlayfulChildMode) {
                            MeebaDesignTokens.MeebaTealSoft
                        } else {
                            stageSpec.cardBackground
                        },
                        borderTint = if (isPrimaryCoach) stageSpec.accentPrimary else stageSpec.cardBorder,
                        accentTint = if (isPrimaryCoach) MeebaDesignTokens.MeebaTealDeep else stageSpec.accentPrimary,
                        thumbnailRes = roleThumbnail,
                        onClick = {
                            if (enabled) {
                                onOpenRole(
                                    role.id,
                                    role.starterTopics.first(),
                                    role.learningObjective,
                                    role.primarySkillDomains.first()
                                )
                            }
                        },
                        modifier = Modifier.testTag("learn_role_${role.id.code.lowercase()}")
                    )
                }
            }

            // More Academies & Honest Roadmap (hidden from Little Speakers to prevent clutter)
            if (!isLittle) {
                item(key = "learn_academies_header") {
                    Spacer(Modifier.height(6.dp))
                    MeebaSectionHeader(
                        title = "More Meeba Academies",
                        subtitle = "Use Coach now or preview upcoming tracks",
                        stageSpec = stageSpec
                    )
                }
                items(allOtherAcademies, key = { it.id }) { item ->
                    AcademyRoadmapCard(
                        item = item,
                        stageSpec = stageSpec,
                        onLaunchCoach = { onOpenCoachWithTopic(item.name) }
                    )
                }
            }

            // 6-Level Communication Path (for Young Speakers+)
            if (!isLittle) {
                item(key = "learn_levels_header") {
                    Spacer(Modifier.height(6.dp))
                    MeebaSectionHeader(
                        title = "6-Level Communication Path",
                        subtitle = "Unlocks through real speaking evidence",
                        stageSpec = stageSpec
                    )
                }
                items(CommunicationCurriculum.levels, key = { "lvl_${it.id.code}" }) { lvl ->
                    val unlocked = lvl.id.number <= currentLevel.number
                    Surface(
                        color = if (unlocked) MeebaDesignTokens.MintSoft else stageSpec.cardBackground,
                        shape = RoundedCornerShape(stageSpec.cardCornerRadius - 4.dp),
                        border = BorderStroke(
                            1.dp,
                            if (unlocked) MeebaDesignTokens.MeebaTeal.copy(alpha = 0.5f) else stageSpec.cardBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "${lvl.id.code}: ${lvl.id.title} • ${lvl.id.titleHindi}",
                                style = MeebaTypography.supporting(stage, lvl.id.titleHindi).copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (unlocked) MeebaDesignTokens.MintDeep else MeebaDesignTokens.MainText
                            )
                            Text(
                                text = lvl.learningObjectives.first(),
                                style = MeebaTypography.supporting(stage),
                                color = MeebaDesignTokens.MutedText
                            )
                            Text(
                                text = if (unlocked) "Unlocked" else lvl.masteryEvidenceRequirements,
                                style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                color = if (unlocked) MeebaDesignTokens.MintDeep else MeebaDesignTokens.MutedText
                            )
                        }
                    }
                }
            }

            item(key = "learn_bottom_spacer") { Spacer(Modifier.height(20.dp)) }
        }
    }
}

private fun buildStageSkillModules(stage: CurriculumStageConfig.CurriculumStage): List<SkillModuleUi> =
    when (stage) {
        CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> listOf(
            SkillModuleUi(
                id = "mod_ee_first_words",
                domain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
                title = "My First Words",
                description = "Say simple, clear words about things around you.",
                sticker = MeebaStickerKind.MICROPHONE,
                ctaLabel = "Start game",
                coachTopic = "Name three things you see around you right now",
                preferredRole = AIRoleId.COACH,
                cardColor = MeebaDesignTokens.MeebaTealSoft,
                accentColor = MeebaDesignTokens.MeebaTealDeep,
                thumbnailRes = R.drawable.meeba_microphone_hero_1797685455395
            ),
            SkillModuleUi(
                id = "mod_ee_describe",
                domain = SkillDomainId.S03_EXPRESSION,
                title = "Describe a Picture",
                description = "Look around and tell its colour, shape, and feeling.",
                sticker = MeebaStickerKind.EXPRESSION,
                ctaLabel = "Try it",
                coachTopic = "Describe your favourite toy or fruit",
                preferredRole = AIRoleId.FRIEND,
                cardColor = MeebaDesignTokens.WarmCoralSoft,
                accentColor = MeebaDesignTokens.WarmCoralDeep,
                thumbnailRes = R.drawable.img_meeba_speaking_hero_1797682536963
            ),
            SkillModuleUi(
                id = "mod_ee_listen_answer",
                domain = SkillDomainId.S07_CONVERSATION,
                title = "Listen and Answer",
                description = "Hear one fun question and reply in your own words.",
                sticker = MeebaStickerKind.CONVERSATION,
                ctaLabel = "Let's chat",
                coachTopic = "Tell me about something fun you did today",
                preferredRole = AIRoleId.MUMMY_QUESTIONER,
                cardColor = MeebaDesignTokens.Lavender,
                accentColor = MeebaDesignTokens.PlayfulPurpleDeep,
                thumbnailRes = R.drawable.meeba_mascot_listening_1797685455598
            ),
            SkillModuleUi(
                id = "mod_ee_tell_story",
                domain = SkillDomainId.S05_STORYTELLING,
                title = "Let's Tell a Story",
                description = "Say what happened first, next, and at the end.",
                sticker = MeebaStickerKind.BOOK,
                ctaLabel = "Tell a story",
                coachTopic = "Tell a 3-line story about a happy puppy",
                preferredRole = AIRoleId.STORYTELLING_COACH,
                cardColor = MeebaDesignTokens.SunshineYellowSoft,
                accentColor = MeebaDesignTokens.SunshineYellowDeep,
                thumbnailRes = R.drawable.meeba_skill_conversation_1797685455273
            )
        )

        CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS -> listOf(
            SkillModuleUi(
                id = "mod_ys_speak_clearly",
                domain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
                title = "Speak Clearly",
                description = "Use a calm voice and complete sentences.",
                sticker = MeebaStickerKind.MICROPHONE,
                ctaLabel = "Practise now",
                coachTopic = "Introduce yourself in 4 clear sentences",
                preferredRole = AIRoleId.COACH,
                cardColor = MeebaDesignTokens.MeebaTealSoft,
                accentColor = MeebaDesignTokens.MeebaTealDeep,
                thumbnailRes = R.drawable.meeba_microphone_hero_1797685455395
            ),
            SkillModuleUi(
                id = "mod_ys_fluency",
                domain = SkillDomainId.S02_FLUENCY,
                title = "Smooth Speaking & Fluency",
                description = "Keep speaking steadily with natural pauses.",
                sticker = MeebaStickerKind.EXPRESSION,
                ctaLabel = "Practise now",
                coachTopic = "Explain your morning routine smoothly",
                preferredRole = AIRoleId.COACH,
                cardColor = MeebaDesignTokens.SoftBlueSoft,
                accentColor = MeebaDesignTokens.SoftBlueDeep,
                thumbnailRes = R.drawable.meeba_mascot_listening_1797685455598
            ),
            SkillModuleUi(
                id = "mod_ys_show_tell",
                domain = SkillDomainId.S08_PUBLIC_SPEAKING,
                title = "Show and Tell",
                description = "Present something you love to a friendly listener.",
                sticker = MeebaStickerKind.STAGE,
                ctaLabel = "Open stage",
                coachTopic = "Show and tell your favourite school project or hobby",
                preferredRole = AIRoleId.AUDIENCE,
                cardColor = MeebaDesignTokens.WarmCoralSoft,
                accentColor = MeebaDesignTokens.WarmCoralDeep,
                thumbnailRes = R.drawable.img_meeba_speaking_hero_1797682536963
            ),
            SkillModuleUi(
                id = "mod_ys_opinion",
                domain = SkillDomainId.S06_THINKING,
                title = "Express Your Opinion",
                description = "Share what you think and add one clear reason.",
                sticker = MeebaStickerKind.LIGHTBULB,
                ctaLabel = "Share ideas",
                coachTopic = "Should school have longer outdoor play time? Why?",
                preferredRole = AIRoleId.TEACHER,
                cardColor = MeebaDesignTokens.SunshineYellowSoft,
                accentColor = MeebaDesignTokens.SunshineYellowDeep,
                thumbnailRes = R.drawable.meeba_mascot_thinking_1797685454889
            ),
            SkillModuleUi(
                id = "mod_ys_ask_answer",
                domain = SkillDomainId.S07_CONVERSATION,
                title = "Ask and Answer",
                description = "Listen carefully, answer clearly, and ask back.",
                sticker = MeebaStickerKind.CONVERSATION,
                ctaLabel = "Start chat",
                coachTopic = "Have a friendly conversation about your favourite game",
                preferredRole = AIRoleId.FRIEND,
                cardColor = MeebaDesignTokens.MintSoft,
                accentColor = MeebaDesignTokens.MintDeep,
                thumbnailRes = R.drawable.meeba_skill_conversation_1797685455273
            ),
            SkillModuleUi(
                id = "mod_ys_story",
                domain = SkillDomainId.S05_STORYTELLING,
                title = "Tell a Story",
                description = "Organise beginning, middle, and ending smoothly.",
                sticker = MeebaStickerKind.BOOK,
                ctaLabel = "Start story",
                coachTopic = "Tell a story about a surprise rainy day",
                preferredRole = AIRoleId.STORYTELLING_COACH,
                cardColor = MeebaDesignTokens.Lavender,
                accentColor = MeebaDesignTokens.PlayfulPurpleDeep
            )
        )

        CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS,
        CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS -> listOf(
            SkillModuleUi(
                id = "mod_adv_fundamentals",
                domain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
                title = "Clarity & Vocal Presence",
                description = "Articulate crisp ideas with confident pacing.",
                sticker = MeebaStickerKind.MICROPHONE,
                ctaLabel = "Practise",
                coachTopic = "Deliver a crisp 60-second self-introduction",
                preferredRole = AIRoleId.COACH,
                cardColor = MeebaDesignTokens.MatureCard,
                accentColor = MeebaDesignTokens.MatureAccent
            ),
            SkillModuleUi(
                id = "mod_adv_public",
                domain = SkillDomainId.S08_PUBLIC_SPEAKING,
                title = "Public Speaking & Presentations",
                description = "Build a hook, key points, and strong closing.",
                sticker = MeebaStickerKind.STAGE,
                ctaLabel = "Enter stage",
                coachTopic = "Present one idea to improve your school or community",
                preferredRole = AIRoleId.AUDIENCE,
                cardColor = MeebaDesignTokens.MatureCard,
                accentColor = MeebaDesignTokens.WarmCoralDeep
            ),
            SkillModuleUi(
                id = "mod_adv_persuasion",
                domain = SkillDomainId.S09_PERSUASION,
                title = "Persuasion & Debate",
                description = "Defend a viewpoint using reasons and respectful counterpoints.",
                sticker = MeebaStickerKind.THINKING,
                ctaLabel = "Start debate",
                coachTopic = "Are books better than videos for learning deeply?",
                preferredRole = AIRoleId.DEBATE_PARTNER,
                cardColor = MeebaDesignTokens.MatureCard,
                accentColor = MeebaDesignTokens.SoftBlueDeep
            ),
            SkillModuleUi(
                id = "mod_adv_conversation",
                domain = SkillDomainId.S07_CONVERSATION,
                title = "Interviews & Dialogue",
                description = "Answer spontaneous follow-ups thoughtfully.",
                sticker = MeebaStickerKind.CONVERSATION,
                ctaLabel = "Start interview",
                coachTopic = "Mock school council or college interview warm-up",
                preferredRole = AIRoleId.INTERVIEWER,
                cardColor = MeebaDesignTokens.MatureCard,
                accentColor = MeebaDesignTokens.PlayfulPurpleDeep
            ),
            SkillModuleUi(
                id = "mod_adv_audience",
                domain = SkillDomainId.S04_AUDIENCE_CONNECTION,
                title = "Audience Connection",
                description = "Adapt examples and tone so listeners stay engaged.",
                sticker = MeebaStickerKind.AUDIENCE,
                ctaLabel = "Practise",
                coachTopic = "Explain a science idea to a younger sibling",
                preferredRole = AIRoleId.TEACHER,
                cardColor = MeebaDesignTokens.MatureCard,
                accentColor = MeebaDesignTokens.MintDeep
            ),
            SkillModuleUi(
                id = "mod_adv_leadership",
                domain = SkillDomainId.S10_LEADERSHIP,
                title = "Leadership Communication",
                description = "Balance viewpoints and motivate collaborative action.",
                sticker = MeebaStickerKind.LIGHTBULB,
                ctaLabel = "Coach session",
                coachTopic = "Facilitate a team discussion when two members disagree",
                preferredRole = AIRoleId.COACH,
                cardColor = MeebaDesignTokens.MatureCard,
                accentColor = MeebaDesignTokens.SunshineYellowDeep
            )
        )
    }

private fun stickerForRole(roleId: AIRoleId): MeebaStickerKind = when (roleId) {
    AIRoleId.COACH -> MeebaStickerKind.MICROPHONE
    AIRoleId.STORYTELLING_COACH -> MeebaStickerKind.BOOK
    AIRoleId.FRIEND -> MeebaStickerKind.CONVERSATION
    AIRoleId.TEACHER -> MeebaStickerKind.LIGHTBULB
    AIRoleId.INTERVIEWER -> MeebaStickerKind.THINKING
    AIRoleId.AUDIENCE -> MeebaStickerKind.AUDIENCE
    AIRoleId.DEBATE_PARTNER -> MeebaStickerKind.STAGE
    AIRoleId.PAPA_LISTENER, AIRoleId.MUMMY_QUESTIONER -> MeebaStickerKind.SPEECH_BUBBLE
}

@Composable
private fun SpeakingActivityRowCard(
    activity: StorytellingActivity,
    stageSpec: com.example.ui.designsystem.MeebaAgeVisualSpec,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (stageSpec.isPlayfulChildMode) MeebaDesignTokens.SoftWhite else stageSpec.cardBackground,
        shape = RoundedCornerShape(stageSpec.cardCornerRadius),
        border = BorderStroke(
            width = if (stageSpec.isPlayfulChildMode) 1.5.dp else 1.dp,
            color = if (stageSpec.isPlayfulChildMode) MeebaDesignTokens.WarmCoralSoft else stageSpec.cardBorder
        ),
        shadowElevation = if (stageSpec.isPlayfulChildMode) 2.5.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("story_activity_${activity.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(stageSpec.cardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            MeebaStickerBadge(
                kind = MeebaStickerKind.SPEECH_BUBBLE,
                size = if (stageSpec.isLittleSpeaker) 52.dp else 46.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = activity.title,
                    style = MeebaTypography.body(stageSpec.stage, activity.title).copy(fontWeight = FontWeight.Bold),
                    color = MeebaDesignTokens.MainText
                )
                Text(
                    text = activity.titleHindi,
                    style = MeebaTypography.supporting(stageSpec.stage, activity.titleHindi),
                    color = stageSpec.accentHighlight
                )
                Text(
                    text = activity.shortDescription,
                    style = MeebaTypography.supporting(stageSpec.stage, activity.shortDescription),
                    color = MeebaDesignTokens.MutedText,
                    maxLines = 2
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = MeebaDesignTokens.MutedText,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "${activity.estimatedMinutes} min • ${activity.targetSkill}",
                        style = MeebaTypography.supporting(stageSpec.stage),
                        color = MeebaDesignTokens.MutedText
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Start ${activity.title}",
                tint = stageSpec.accentPrimary
            )
        }
    }
}

@Composable
private fun AcademyRoadmapCard(
    item: AcademyRoadmapItem,
    stageSpec: com.example.ui.designsystem.MeebaAgeVisualSpec,
    onLaunchCoach: () -> Unit
) {
    val isInteractive = item.status == AcademyStatus.STUDIO_LINKED
    MeebaSkillCard(
        title = item.name,
        description = item.summary,
        sticker = if (isInteractive) MeebaStickerKind.SPARK else MeebaStickerKind.LIGHTBULB,
        stageSpec = stageSpec,
        ctaLabel = "Practise in Coach",
        enabled = isInteractive,
        badgeLabel = item.status.label,
        onClick = { if (isInteractive) onLaunchCoach() }
    )
}

@Composable
private fun FoundationWeekBannerCard(
    summary: FoundationWeekSummary,
    stageSpec: com.example.ui.designsystem.MeebaAgeVisualSpec
) {
    val stage = stageSpec.stage
    Surface(
        color = if (stageSpec.isLittleSpeaker) MeebaDesignTokens.Lavender else MeebaDesignTokens.SoftBlueSoft,
        shape = RoundedCornerShape(stageSpec.cardCornerRadius),
        border = BorderStroke(1.dp, stageSpec.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("learn_week_summary_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Week ${summary.weekNumber}: ${summary.themeTitle}",
                style = MeebaTypography.body(stage, summary.themeTitle).copy(fontWeight = FontWeight.Bold),
                color = MeebaDesignTokens.MainText
            )
            Text(
                text = summary.themeTitleHindi,
                style = MeebaTypography.supporting(stage, summary.themeTitleHindi).copy(fontWeight = FontWeight.SemiBold),
                color = stageSpec.accentHighlight
            )
            Text(
                text = summary.milestoneNote,
                style = MeebaTypography.supporting(stage),
                color = MeebaDesignTokens.MainText
            )
            Text(
                text = summary.completionIsNotMasteryNote,
                style = MeebaTypography.supporting(stage),
                color = MeebaDesignTokens.MutedText
            )
        }
    }
}

@Composable
private fun FoundationLessonCard(
    lesson: FoundationLesson,
    learnerPreferredLanguage: String,
    stageSpec: com.example.ui.designsystem.MeebaAgeVisualSpec,
    onLaunchMission: () -> Unit,
    onPracticeWithCoach: () -> Unit
) {
    val stage = stageSpec.stage
    val prefersHinglish = learnerPreferredLanguage.contains("Bilingual", ignoreCase = true) ||
        learnerPreferredLanguage.contains("Hinglish", ignoreCase = true)
    val prefersHindi = learnerPreferredLanguage.contains("Hindi", ignoreCase = true) && !prefersHinglish
    val previewLine = when {
        prefersHindi -> lesson.coachOpening.hindi
        prefersHinglish -> lesson.coachOpening.hinglish
        else -> lesson.coachOpening.english
    }
    Surface(
        color = MeebaDesignTokens.SoftWhite,
        shape = RoundedCornerShape(stageSpec.cardCornerRadius),
        border = BorderStroke(1.2.dp, stageSpec.cardBorder),
        shadowElevation = if (stageSpec.isPlayfulChildMode) 2.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("foundation_lesson_${lesson.lessonId}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(stageSpec.cardPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (lesson.isWeeklyReviewOrShowcase) {
                        MeebaDesignTokens.SunshineYellowSoft
                    } else {
                        MeebaDesignTokens.MeebaTealSoft
                    },
                    shape = RoundedCornerShape(100.dp)
                ) {
                    Text(
                        text = "${lesson.lessonId} • ${lesson.estimatedMinutes} min",
                        style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                        color = if (lesson.isWeeklyReviewOrShowcase) {
                            MeebaDesignTokens.SunshineYellowDeep
                        } else {
                            MeebaDesignTokens.MeebaTealDeep
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = lesson.targetSkillLabel,
                    style = MeebaTypography.supporting(stage),
                    color = stageSpec.accentHighlight
                )
            }
            Text(
                text = lesson.title,
                style = MeebaTypography.cardHeading(stage, lesson.title).copy(
                    fontSize = MeebaTypography.body(stage).fontSize * 1.06f
                ),
                color = MeebaDesignTokens.MainText
            )
            Text(
                text = lesson.titleHindi,
                style = MeebaTypography.supporting(stage, lesson.titleHindi).copy(fontWeight = FontWeight.SemiBold),
                color = stageSpec.accentHighlight
            )
            Text(
                text = lesson.objective,
                style = MeebaTypography.supporting(stage),
                color = MeebaDesignTokens.MainText
            )
            Text(
                text = "“$previewLine”",
                style = MeebaTypography.supporting(stage, previewLine),
                color = MeebaDesignTokens.MutedText,
                maxLines = 2
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onLaunchMission,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("foundation_launch_${lesson.lessonId}")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Practise")
                }
                OutlinedButton(
                    onClick = onPracticeWithCoach,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("foundation_coach_${lesson.lessonId}")
                ) {
                    Text("Coach")
                }
            }
        }
    }
}
