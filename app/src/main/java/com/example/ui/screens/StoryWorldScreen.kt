package com.example.ui.screens

import android.content.Context
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AIRoleId
import com.example.data.CurriculumStageConfig
import com.example.data.LearnerProfile
import com.example.data.SkillDomainId
import com.example.data.StoryCategory
import com.example.data.StoryLearningEngine
import com.example.data.StoryLearningMode
import com.example.data.StoryProgressState
import com.example.data.StoryRecord
import com.example.data.StoryWorldCatalog
import com.example.data.StoryWorldRepository
import com.example.storytelling.AndroidStoryPlaybackBackend
import com.example.storytelling.ExpressiveTtsRouter
import com.example.storytelling.NarratorPersonalityId
import com.example.storytelling.StoryAudioCacheManager
import com.example.storytelling.StoryDirectorEngine
import com.example.storytelling.StoryNarrationPlayerController
import com.example.ui.designsystem.MeebaAgeTheme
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

/**
 * Dedicated Meeba Story World browser & expressive 5-mode Story Player
 * with Dadi/Nani/Story Master/Magic Storyteller AI personalities and Bedtime Calm Mode.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StoryWorldScreen(
    learner: LearnerProfile,
    catalog: StoryWorldCatalog,
    initialStoryId: String? = null,
    exploredStoryIds: Set<String> = emptySet(),
    aiConsentGranted: Boolean = false,
    onBack: () -> Unit,
    onLaunchRoleForStory: (AIRoleId, String, String, SkillDomainId) -> Unit,
    onOpenClassroomChallenge: (String) -> Unit,
    onLaunchRoleForStoryWithLanguage: ((AIRoleId, String, String, SkillDomainId, String) -> Unit)? = null
) {
    val stage = CurriculumStageConfig.stageForBand(learner.ageBand)
    val isEarly = stage == CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS
    val isTeen = stage == CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS

    var selectedCategory by remember { mutableStateOf<StoryCategory?>(null) }
    var selectedStory by remember(initialStoryId, catalog) {
        mutableStateOf(
            initialStoryId?.let { id -> catalog.stories.firstOrNull { it.storyId == id } }
        )
    }
    var selectedLanguage by remember(learner.preferredLanguage) {
        mutableStateOf(
            when {
                learner.preferredLanguage.contains("Hindi", true) &&
                    !learner.preferredLanguage.contains("English", true) -> "Hindi"
                learner.preferredLanguage.contains("Hinglish", true) -> "Hinglish"
                learner.preferredLanguage.contains("Bilingual", true) -> "Bilingual"
                else -> "English"
            }
        )
    }
    var selectedNarrator by remember(stage) {
        mutableStateOf(NarratorPersonalityId.defaultForStage(stage))
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val storyDirector = remember { StoryDirectorEngine() }
    val storyCacheManager = remember(context) { StoryAudioCacheManager(context) }
    val playerController = remember(context, learner.id) {
        val router = com.example.storytelling.TtsRoutingConfig().buildRouter(
            language = selectedLanguage,
            cacheManager = storyCacheManager
        )
        val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val prefs = context.getSharedPreferences("meeba_story_progress", Context.MODE_PRIVATE)
        val progressStore = object : com.example.storytelling.StoryPlaybackProgressStore {
            private fun key(storyId: String, lang: String) = "${learner.id}|$storyId|${lang.trim().lowercase()}"
            override fun getSavedSegmentIndex(storyId: String, language: String): Int? =
                if (prefs.contains(key(storyId, language))) prefs.getInt(key(storyId, language), 0) else null
            override fun saveSegmentIndex(storyId: String, language: String, segmentIndex: Int) {
                prefs.edit().putInt(key(storyId, language), segmentIndex).apply()
            }
            override fun clear(storyId: String, language: String) {
                prefs.edit().remove(key(storyId, language)).apply()
            }
        }
        val tokenProvider: suspend () -> String? = {
            runCatching {
                val user = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                if (user != null) {
                    kotlinx.coroutines.suspendCancellableCoroutine<String?> { cont ->
                        user.getIdToken(false)
                            .addOnSuccessListener { result ->
                                if (cont.isActive) cont.resumeWith(Result.success(result.token))
                            }
                            .addOnFailureListener {
                                if (cont.isActive) cont.resumeWith(Result.success(null))
                            }
                    }
                } else null
            }.getOrNull()
        }
        StoryNarrationPlayerController(
            ttsRouter = router,
            playbackBackend = AndroidStoryPlaybackBackend(context),
            audioManager = audioMgr,
            authTokenProvider = tokenProvider,
            progressStore = progressStore,
            learnerId = learner.id.takeIf { it.isNotBlank() }
        )
    }

    val remoteConfigSnapshot by com.example.config.RemoteAppConfigStore.snapshotFlow.collectAsStateWithLifecycle()
    LaunchedEffect(
        selectedLanguage,
        remoteConfigSnapshot.storyTts,
        remoteConfigSnapshot.featureFlags.enableStoryCloudTts
    ) {
        playerController.updateRouter(
            com.example.storytelling.TtsRoutingConfig(
                remoteCloudEnabled = remoteConfigSnapshot.featureFlags.enableStoryCloudTts ?: true
            ).buildRouter(
                language = selectedLanguage,
                cacheManager = storyCacheManager
            )
        )
    }

    LaunchedEffect(aiConsentGranted) {
        playerController.updateAiConsent(aiConsentGranted)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) playerController.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            playerController.release()
        }
    }

    val currentStory = selectedStory
    BackHandler {
        playerController.stop()
        if (currentStory != null && initialStoryId == null) {
            selectedStory = null
        } else {
            onBack()
        }
    }

    if (currentStory != null) {
        StoryPlayerView(
            learner = learner,
            stage = stage,
            story = currentStory,
            language = selectedLanguage,
            narratorId = selectedNarrator,
            aiConsentGranted = aiConsentGranted,
            storyDirector = storyDirector,
            playerController = playerController,
            onLanguageChange = { selectedLanguage = it },
            onNarratorChange = { selectedNarrator = it },
            onBack = {
                playerController.stop()
                if (initialStoryId != null) onBack() else selectedStory = null
            },
            onLaunchRole = { roleId, topic, objective, domain ->
                playerController.stop()
                if (onLaunchRoleForStoryWithLanguage != null) {
                    onLaunchRoleForStoryWithLanguage(roleId, topic, objective, domain, selectedLanguage)
                } else {
                    onLaunchRoleForStory(roleId, topic, objective, domain)
                }
            },
            onOpenClassroomChallenge = {
                playerController.stop()
                onOpenClassroomChallenge(currentStory.title)
            }
        )
        return
    }

    val stories = remember(catalog, stage, selectedCategory) {
        StoryWorldRepository.storiesForStage(catalog, stage, selectedCategory)
    }
    val allStageStories = remember(catalog, stage) {
        StoryWorldRepository.storiesForStage(catalog, stage, null)
    }
    val availableCategories = remember(allStageStories) {
        allStageStories.map { it.category }.distinct()
    }

    val stageSpec = MeebaAgeTheme.rememberSpec(stage)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (isEarly) "Story World" else "Meeba Story World",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${stage.title} (${stage.displayRange}) • ${allStageStories.size} stories",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("story_world_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = stageSpec.screenBackground)
            )
        },
        containerColor = stageSpec.screenBackground
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(if (isEarly) 16.dp else 14.dp)
            ) {
                // Language pills
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("English", "Hindi", "Hinglish", "Bilingual").forEach { lang ->
                            FilterChip(
                                selected = selectedLanguage == lang,
                                onClick = { selectedLanguage = lang },
                                label = { Text(lang) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("story_lang_${lang.lowercase()}")
                            )
                        }
                    }
                }

                // Category filter chips
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("All (${allStageStories.size})") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                        availableCategories.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = {
                                    Text(if (selectedLanguage == "Hindi") cat.labelHindi else cat.label)
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("story_cat_${cat.code.lowercase()}")
                            )
                        }
                    }
                }

                if (stories.isEmpty()) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Rounded.AutoStories, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("No stories match this filter yet.", style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                } else {
                    items(stories, key = { it.storyId }) { story ->
                        val explored = story.storyId in exploredStoryIds
                        Card(
                            onClick = { selectedStory = story },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            shape = RoundedCornerShape(if (isEarly) 24.dp else 20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("story_card_${story.storyId}")
                        ) {
                            Column {
                                Image(
                                    painter = painterResource(
                                        StoryWorldRepository.drawableResFor(story.illustrationAssets.firstOrNull())
                                    ),
                                    contentDescription = story.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (isTeen) 128.dp else if (isEarly) 176.dp else 150.dp)
                                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                                )
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            color = if (story.isLearnExplainTeach) BilingualBlueBg else SoftLavenderBg,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = if (story.isLearnExplainTeach) "Learn • Explain • Teach"
                                                else story.category.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (story.isLearnExplainTeach) BilingualBlueFg else SoftLavenderFg,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                        if (explored) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.CheckCircle,
                                                    contentDescription = "Explored",
                                                    tint = VerifiedGreenFg,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text("Explored", style = MaterialTheme.typography.labelSmall, color = VerifiedGreenFg)
                                            }
                                        }
                                    }
                                    Text(
                                        text = if (selectedLanguage == "Hindi") story.titleHindi else story.title,
                                        style = if (isEarly) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (selectedLanguage == "Hindi") story.descriptionHindi else story.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            text = "${story.estimatedDurationMinutes} min • Ages ${story.ageMin}–${story.ageMax} • ${story.difficulty}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun StoryPlayerView(
    learner: LearnerProfile,
    stage: CurriculumStageConfig.CurriculumStage,
    story: StoryRecord,
    language: String,
    narratorId: NarratorPersonalityId,
    aiConsentGranted: Boolean,
    storyDirector: StoryDirectorEngine,
    playerController: StoryNarrationPlayerController,
    onLanguageChange: (String) -> Unit,
    onNarratorChange: (NarratorPersonalityId) -> Unit,
    onBack: () -> Unit,
    onLaunchRole: (AIRoleId, String, String, SkillDomainId) -> Unit,
    onOpenClassroomChallenge: () -> Unit
) {
    val playerState by playerController.uiState.collectAsStateWithLifecycle()
    val bedtimeMode = playerState.isBedtimeActive
    val palette = StoryPlayerPalette.forMode(bedtimeMode)

    var progressState by remember(story.storyId) {
        mutableStateOf(StoryProgressState(storyId = story.storyId))
    }
    var activeMode by remember(story.storyId) { mutableStateOf(StoryLearningMode.LISTEN) }
    var showHint by remember(story.storyId, activeMode) { mutableStateOf(false) }

    // Synchronously prepare a safe deterministic directed script so text & controls appear immediately.
    val initialScript = remember(story.storyId, language, narratorId, learner.ageBand, bedtimeMode) {
        storyDirector.directDeterministically(
            story = story,
            language = language,
            narratorId = narratorId,
            ageBand = learner.ageBand,
            bedtimeMode = bedtimeMode
        )
    }

    LaunchedEffect(initialScript) {
        playerController.loadScript(initialScript, preservePosition = false)
    }

    // Optional AI Story Director enrichment only when explicit guardian AI consent is granted.
    LaunchedEffect(story.storyId, language, narratorId, bedtimeMode, aiConsentGranted) {
        if (aiConsentGranted) {
            val directed = storyDirector.directWithAiOrFallback(
                story = story,
                language = language,
                narratorId = narratorId,
                ageBand = learner.ageBand,
                bedtimeMode = bedtimeMode,
                aiConsentGranted = true
            )
            if (directed.scriptSource == com.example.storytelling.ScriptSource.AI_DIRECTOR &&
                !playerController.uiState.value.isPlaying
            ) {
                playerController.loadScript(directed, preservePosition = true)
            }
        }
    }

    val letSteps = remember(story.storyId, stage) {
        if (story.isLearnExplainTeach) StoryLearningEngine.buildLearnExplainTeachPlan(story, stage) else emptyList()
    }

    val currentScript = playerState.script ?: initialScript
    val activeIllustrationKey = currentScript.segments
        .getOrNull(playerState.activeSegmentIndex)
        ?.illustrationAssetKey
        ?: story.illustrationAssets.firstOrNull()

    val screenBackground = if (bedtimeMode) WarmNightBackground else MaterialTheme.colorScheme.background
    val titleColor = if (bedtimeMode) WarmNightOnBackground else MaterialTheme.colorScheme.onBackground
    val subtitleColor = if (bedtimeMode) {
        WarmNightOnSurfaceVariant
    } else if (progressState.isSpeakingActivityComplete) {
        VerifiedGreenFg
    } else {
        MaterialTheme.colorScheme.primary
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (language == "Hindi") story.titleHindi else story.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = titleColor,
                            maxLines = 1
                        )
                        Text(
                            text = if (bedtimeMode) "Bedtime Calm Listening • Not tracked for scores"
                            else progressState.completionLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = subtitleColor
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("story_player_back")) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Story World",
                            tint = titleColor
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = screenBackground)
            )
        },
        containerColor = screenBackground
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Image(
                        painter = painterResource(
                            StoryWorldRepository.drawableResFor(activeIllustrationKey)
                        ),
                        contentDescription = story.title,
                        contentScale = ContentScale.Crop,
                        alpha = if (bedtimeMode) 0.72f else 1.0f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(24.dp))
                    )
                }

                // When Bedtime Calm Mode is active, keep the Bedtime control card right at the top.
                if (bedtimeMode) {
                    item {
                        BedtimeModeCard(
                            profile = playerState.bedtimeProfile,
                            remainingSeconds = playerState.sleepTimerRemainingSeconds,
                            palette = palette,
                            onToggleBedtime = { enabled ->
                                playerController.setBedtimeMode(enabled)
                            },
                            onSelectTimerMinutes = { mins ->
                                playerController.setSleepTimerMinutes(mins)
                            }
                        )
                    }
                }

                // 5 Story Learning Modes — hidden completely in Bedtime Mode (no quizzes/AI interruptions)
                if (!bedtimeMode) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StoryLearningMode.entries.forEach { mode ->
                                val done = mode in progressState.completedModes
                                FilterChip(
                                    selected = activeMode == mode,
                                    onClick = { activeMode = mode },
                                    label = {
                                        Text(if (language == "Hindi") mode.labelHindi else mode.label)
                                    },
                                    leadingIcon = if (done) {
                                        { Icon(Icons.Rounded.CheckCircle, contentDescription = "Done", modifier = Modifier.size(16.dp)) }
                                    } else null,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("story_mode_${mode.name.lowercase()}")
                                )
                            }
                        }
                    }

                    // Honest reminder: listening alone never completes the learning activity
                    if (!progressState.isSpeakingActivityComplete) {
                        item {
                            Surface(
                                color = UnknownAmberBg.copy(alpha = 0.78f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("story_listening_honesty_banner")
                            ) {
                                Text(
                                    text = "Listening is just the start! Complete Retell, Discuss, or Present in your own words to finish this story activity.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = UnknownAmberFg,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    // Parent-controlled Bedtime Calm Mode toggle
                    item {
                        BedtimeModeCard(
                            profile = playerState.bedtimeProfile,
                            remainingSeconds = playerState.sleepTimerRemainingSeconds,
                            palette = palette,
                            onToggleBedtime = { enabled ->
                                playerController.setBedtimeMode(enabled)
                                if (enabled) {
                                    activeMode = StoryLearningMode.LISTEN
                                    onNarratorChange(NarratorPersonalityId.NANI)
                                }
                            },
                            onSelectTimerMinutes = { mins ->
                                playerController.setSleepTimerMinutes(mins)
                            }
                        )
                    }
                }

                when (if (bedtimeMode) StoryLearningMode.LISTEN else activeMode) {
                    StoryLearningMode.LISTEN -> {
                        item {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("English", "Hindi", "Hinglish", "Bilingual").forEach { lang ->
                                    FilterChip(
                                        selected = language == lang,
                                        onClick = { onLanguageChange(lang) },
                                        label = { Text(lang) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }
                        }
                        item {
                            NarratorSelectorCard(
                                selectedNarrator = narratorId,
                                language = language,
                                bedtimeMode = bedtimeMode,
                                palette = palette,
                                onSelectNarrator = { chosen ->
                                    onNarratorChange(chosen)
                                }
                            )
                        }
                        item {
                            VoiceEngineStatusBadge(
                                disclosure = playerState.capabilityDisclosure,
                                bedtimeMode = bedtimeMode,
                                activeSegmentNeural = playerState.activeSegmentNeural,
                                lastLatencyMs = playerState.lastLatencyMs,
                                lastServedFromCache = playerState.lastServedFromCache,
                                fallbackReason = playerState.fallbackReason
                            )
                        }
                        item {
                            StoryTransportControlCard(
                                playerState = playerState,
                                palette = palette,
                                onPlayPause = {
                                    if (playerState.isPlaying) {
                                        playerController.pause()
                                    } else {
                                        playerController.play()
                                        if (!bedtimeMode) {
                                            progressState = StoryLearningEngine.markModeCompleted(
                                                progressState,
                                                StoryLearningMode.LISTEN
                                            )
                                        }
                                    }
                                },
                                onRestart = { playerController.restart() },
                                onPrevious = { playerController.previousSegment() },
                                onNext = { playerController.nextSegment() },
                                onSpeedChange = { playerController.setPlaybackSpeed(it) },
                                onVolumeChange = { playerController.setVolume(it) }
                            )
                        }
                        item {
                            DirectedStoryTranscriptCard(
                                script = currentScript,
                                activeSegmentIndex = playerState.activeSegmentIndex,
                                language = language,
                                bedtimeMode = bedtimeMode,
                                palette = palette,
                                onJumpToSegment = { idx -> playerController.jumpToSegment(idx) }
                            )
                        }
                        if (!bedtimeMode) {
                            item {
                                OutlinedButton(
                                    onClick = {
                                        progressState = StoryLearningEngine.markModeCompleted(
                                            progressState,
                                            StoryLearningMode.LISTEN
                                        )
                                        activeMode = StoryLearningMode.UNDERSTAND
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 50.dp)
                                ) {
                                    Text("Next: Quick Check →")
                                }
                            }
                        }
                    }

                    StoryLearningMode.UNDERSTAND -> {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text("Quick Check", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    story.comprehensionQuestions.forEachIndexed { idx, q ->
                                        Surface(
                                            color = BilingualBlueBg.copy(alpha = 0.55f),
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(
                                                    text = "${idx + 1}. ${if (language == "Hindi") q.questionHindi else q.question}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = BilingualBlueFg
                                                )
                                                AnimatedVisibility(visible = showHint) {
                                                    Text(
                                                        text = "Hint: ${q.answerHint}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = BilingualBlueFg.copy(alpha = 0.85f)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedButton(
                                            onClick = { showHint = !showHint },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (showHint) "Hide Hints" else "Show Hints")
                                        }
                                        Button(
                                            onClick = {
                                                progressState = StoryLearningEngine.markModeCompleted(progressState, StoryLearningMode.UNDERSTAND)
                                                activeMode = StoryLearningMode.RETELL
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("story_understand_next")
                                        ) {
                                            Text("Now Retell →")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    StoryLearningMode.RETELL, StoryLearningMode.DISCUSS, StoryLearningMode.PRESENT -> {
                        val (recommendedRole, objective, domain) =
                            StoryLearningEngine.roleLaunchForMode(story, activeMode, stage)
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = when (activeMode) {
                                            StoryLearningMode.RETELL -> "Retell in Your Own Words"
                                            StoryLearningMode.DISCUSS -> "Discuss with AI Role-Play"
                                            else -> "Present to a Friendly Audience"
                                        },
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = objective,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    if (activeMode == StoryLearningMode.RETELL && story.retellingPrompts.isNotEmpty()) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(
                                                text = "Starter: ${story.retellingPrompts.first()}",
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            progressState = StoryLearningEngine.markModeCompleted(progressState, activeMode, recommendedRole)
                                            onLaunchRole(
                                                recommendedRole,
                                                StoryLearningEngine.encodeStoryTag(story, activeMode),
                                                objective,
                                                domain
                                            )
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp)
                                            .testTag("story_launch_role_button")
                                    ) {
                                        Icon(
                                            imageVector = if (activeMode == StoryLearningMode.PRESENT) Icons.Rounded.Groups else Icons.Rounded.RecordVoiceOver,
                                            contentDescription = null
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Practise with ${recommendedRole.shortBadge}")
                                    }
                                }
                            }
                        }

                        // Extra non-repeating role choices from story templates (age-stage filtered)
                        val eligibleTemplates = story.roleActivityTemplates.filter {
                            com.example.data.AIRoleRegistry.isRoleAvailableForStage(it.roleId, stage)
                        }
                        if (eligibleTemplates.size > 1) {
                            item {
                                Text(
                                    text = "Or try another angle on this same story:",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            items(eligibleTemplates, key = { "${story.storyId}_${it.roleId.code}" }) { tpl ->
                                Surface(
                                    onClick = {
                                        progressState = StoryLearningEngine.markModeCompleted(progressState, StoryLearningMode.DISCUSS, tpl.roleId)
                                        onLaunchRole(
                                            tpl.roleId,
                                            StoryLearningEngine.encodeStoryTag(story, StoryLearningMode.DISCUSS),
                                            tpl.prompt,
                                            SkillDomainId.S05_STORYTELLING
                                        )
                                    },
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(roleIconFor(tpl.roleId), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(tpl.roleId.displayName, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                            Text(tpl.prompt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Start", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }

                // Learn -> Explain -> Teach pathway and Real-World Challenge hidden strictly during Bedtime Mode
                if (!bedtimeMode) {
                    if (letSteps.isNotEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Learn → Explain → Teach Path",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    letSteps.forEach { step ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(26.dp)
                                                    .clip(CircleShape)
                                                    .background(BilingualBlueBg),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("${step.stepNumber}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = BilingualBlueFg)
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(step.phaseLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                                Text(step.instruction, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Optional Real-World Offline Challenge
                    item {
                        Surface(
                            color = VerifiedGreenBg.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Optional Real-World Challenge",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = VerifiedGreenFg
                                )
                                Text(
                                    text = story.offlineChallenge,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = VerifiedGreenFg
                                )
                                OutlinedButton(
                                    onClick = onOpenClassroomChallenge,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("story_open_classroom_mission")
                                ) {
                                    Text("Open Speak in Real Life")
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}
