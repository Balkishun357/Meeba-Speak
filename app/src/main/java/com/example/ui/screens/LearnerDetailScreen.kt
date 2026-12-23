package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.EvidenceEntry
import com.example.data.EvidenceSourceType
import com.example.data.IntelligenceReport
import com.example.data.LearnerProfile
import com.example.data.MeebaConstants
import com.example.data.MeebaCurriculum
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EditorialBadge
import com.example.ui.components.GuardrailStatusBanner
import com.example.ui.components.InlineErrorBanner
import com.example.ui.components.LearnerInitialBadge
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BilingualBlueBg
import com.example.ui.theme.BilingualBlueFg
import com.example.ui.theme.PracticeCoralBg
import com.example.ui.theme.PracticeCoralFg
import com.example.ui.theme.VerifiedGreenBg
import com.example.ui.theme.VerifiedGreenFg
import com.example.viewmodel.UiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LearnerDetailScreen(
    learner: LearnerProfile,
    evidenceState: UiState<List<EvidenceEntry>>,
    reportsState: UiState<List<IntelligenceReport>>,
    isSaving: Boolean,
    onBack: () -> Unit,
    onEditProfile: () -> Unit,
    onDeleteProfile: () -> Unit,
    onRunEngine: () -> Unit,
    onOpenCoach: () -> Unit = {},
    onOpenProgress: () -> Unit = {},
    onAddEvidence: (
        sourceType: EvidenceSourceType,
        title: String,
        context: String,
        languageUsed: String,
        observedFact: String,
        parentNote: String,
        activityDateLabel: String,
        onSaved: () -> Unit
    ) -> Unit,
    onDeleteEvidence: (EvidenceEntry) -> Unit,
    onOpenReport: (IntelligenceReport) -> Unit
) {
    BackHandler(onBack = onBack)

    var selectedTab by remember { mutableIntStateOf(0) }
    var showLogEvidenceSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val tabs = listOf("Overview", "Evidence", "Reports")

    if (showDeleteConfirm) {
        ConfirmDeleteDialog(
            title = "Delete ${learner.displayName}?",
            body = "This removes the learner profile along with all logged observations and saved reports.",
            confirmLabel = "Delete Profile",
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                showDeleteConfirm = false
                onDeleteProfile()
            }
        )
    }

    if (showLogEvidenceSheet) {
        LogEvidenceBottomSheet(
            learnerName = learner.displayName,
            ageBand = learner.ageBand,
            isSaving = isSaving,
            onDismiss = { showLogEvidenceSheet = false },
            onSubmit = { src, title, ctx, lang, fact, note, dateLabel ->
                onAddEvidence(src, title, ctx, lang, fact, note, dateLabel) {
                    showLogEvidenceSheet = false
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(learner.displayName, style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("learner_detail_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onEditProfile, modifier = Modifier.testTag("edit_learner_action")) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit profile")
                    }
                    IconButton(onClick = { showDeleteConfirm = true }, modifier = Modifier.testTag("delete_learner_action")) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete profile")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showLogEvidenceSheet = true },
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier.testTag("log_evidence_fab")
            ) {
                Icon(Icons.Outlined.NoteAdd, contentDescription = stringResource(R.string.log_evidence))
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                // Learner hero card
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LearnerInitialBadge(name = learner.displayName, ageBand = learner.ageBand)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${learner.grade} · Ages ${learner.ageBand}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = learner.preferredLanguage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (learner.latestRecommendedLevel.isNotBlank()) {
                                EditorialBadge(
                                    text = learner.latestRecommendedLevel,
                                    backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onRunEngine,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("detail_run_engine_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Run Engine")
                            }
                            OutlinedButton(
                                onClick = { showLogEvidenceSheet = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("detail_log_evidence_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Outlined.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Note")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onOpenCoach,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("detail_open_coach_button"),
                                shape = RoundedCornerShape(100.dp)
                            ) {
                                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Coach")
                            }
                            OutlinedButton(
                                onClick = onOpenProgress,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("detail_open_progress_button"),
                                shape = RoundedCornerShape(100.dp)
                            ) {
                                Icon(Icons.Rounded.AutoGraph, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Progress")
                            }
                        }
                    }
                }

                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.background
                ) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(title, fontWeight = if (selectedTab == index) FontWeight.SemiBold else FontWeight.Normal) }
                        )
                    }
                }

                when (selectedTab) {
                    0 -> OverviewTab(learner = learner)
                    1 -> EvidenceTab(
                        evidenceState = evidenceState,
                        onAddClick = { showLogEvidenceSheet = true },
                        onDelete = onDeleteEvidence
                    )
                    2 -> ReportsTab(
                        reportsState = reportsState,
                        onRunEngine = onRunEngine,
                        onOpenReport = onOpenReport
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewTab(learner: LearnerProfile) {
    val band = MeebaCurriculum.bandFor(learner.ageBand)
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            DetailInfoCard(
                label = "Curriculum Stage",
                value = learner.latestLearnerStage.ifBlank { band.stageName }
            )
        }
        item {
            DetailInfoCard(
                label = "Baseline Assessment (Observed Facts)",
                value = learner.baselineSummary.ifBlank { "Unknown — no baseline observation entered yet." }
            )
        }
        if (learner.bilingualBalanceNote.isNotBlank()) {
            item {
                DetailInfoCard(
                    label = "Hindi-English Context",
                    value = learner.bilingualBalanceNote
                )
            }
        }
        if (learner.baselineContexts.isNotBlank()) {
            item {
                DetailInfoCard(label = "Observed Contexts", value = learner.baselineContexts)
            }
        }
        if (learner.baselineListeningNote.isNotBlank()) {
            item {
                DetailInfoCard(label = "Listening Observations", value = learner.baselineListeningNote)
            }
        }
        if (learner.baselineComfortNote.isNotBlank()) {
            item {
                DetailInfoCard(label = "Comfortable Speaking Settings", value = learner.baselineComfortNote)
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                tonalElevation = 1.dp
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Interests",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    if (learner.interests.isEmpty()) {
                        Text(
                            text = "Unknown — add interests via Edit Profile to personalize learning activities.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            learner.interests.forEach { interest ->
                                EditorialBadge(
                                    text = interest,
                                    backgroundColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailInfoCard(label: String, value: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun EvidenceTab(
    evidenceState: UiState<List<EvidenceEntry>>,
    onAddClick: () -> Unit,
    onDelete: (EvidenceEntry) -> Unit
) {
    when (evidenceState) {
        is UiState.Loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is UiState.Error -> Box(Modifier.padding(20.dp)) {
            InlineErrorBanner(message = evidenceState.message)
        }
        is UiState.Success -> {
            val entries = evidenceState.data
            if (entries.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Outlined.NoteAdd,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp)
                    )
                    Text("No observations logged yet", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Add factual activity evidence or parent observations. Missing evidence stays honestly marked as unknown.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onAddClick, shape = RoundedCornerShape(12.dp)) {
                        Text(stringResource(R.string.log_evidence))
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        val src = EvidenceSourceType.fromRaw(entry.sourceType)
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            tonalElevation = 1.dp
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        EditorialBadge(
                                            text = src.label,
                                            backgroundColor = if (src == EvidenceSourceType.ACTIVITY_EVIDENCE) VerifiedGreenBg else PracticeCoralBg,
                                            contentColor = if (src == EvidenceSourceType.ACTIVITY_EVIDENCE) VerifiedGreenFg else PracticeCoralFg
                                        )
                                        EditorialBadge(
                                            text = entry.languageUsed,
                                            backgroundColor = BilingualBlueBg,
                                            contentColor = BilingualBlueFg
                                        )
                                    }
                                    IconButton(onClick = { onDelete(entry) }) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = "Remove observation",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Text(entry.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${entry.context} · ${entry.activityDateLabel.ifBlank { formatTimestamp(entry.createdAt) }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(entry.observedFact, style = MaterialTheme.typography.bodyMedium)
                                if (entry.parentNote.isNotBlank()) {
                                    Text(
                                        text = "Note: ${entry.parentNote}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportsTab(
    reportsState: UiState<List<IntelligenceReport>>,
    onRunEngine: () -> Unit,
    onOpenReport: (IntelligenceReport) -> Unit
) {
    when (reportsState) {
        is UiState.Loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is UiState.Error -> Box(Modifier.padding(20.dp)) {
            InlineErrorBanner(message = reportsState.message)
        }
        is UiState.Success -> {
            val reports = reportsState.data
            if (reports.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Outlined.Psychology,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp)
                    )
                    Text("No assessments yet", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Run the Learner Intelligence Engine to generate a validated JSON communication snapshot grounded strictly in this learner's own evidence.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onRunEngine, shape = RoundedCornerShape(12.dp)) {
                        Text(stringResource(R.string.run_engine))
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(reports, key = { it.id }) { report ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.large)
                                .clickable { onOpenReport(report) }
                                .testTag("report_card_${report.id}"),
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            tonalElevation = 1.dp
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${report.recommendedLevel} · ${report.learnerStage}",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "${formatTimestamp(report.createdAt)} · ${report.evidenceCountUsed} evidence entries",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowForwardIos,
                                        contentDescription = "Open report",
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = report.recommendedLevelLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                GuardrailStatusBanner(
                                    passed = report.guardrailPassed,
                                    checksCount = report.guardrailChecks.size
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LogEvidenceBottomSheet(
    learnerName: String,
    ageBand: String,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (
        sourceType: EvidenceSourceType,
        title: String,
        context: String,
        languageUsed: String,
        observedFact: String,
        parentNote: String,
        activityDateLabel: String
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var sourceType by remember { mutableStateOf(EvidenceSourceType.ACTIVITY_EVIDENCE) }
    var title by remember { mutableStateOf("") }
    var context by remember { mutableStateOf(MeebaConstants.EVIDENCE_CONTEXTS.first()) }
    var languageUsed by remember { mutableStateOf(MeebaConstants.EVIDENCE_LANGUAGES.first()) }
    var observedFact by remember { mutableStateOf("") }
    var parentNote by remember { mutableStateOf("") }
    var dateLabel by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val samplePrompt = MeebaCurriculum.bandFor(ageBand).sampleObservationPrompt

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Log Evidence for $learnerName",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "Write strictly what was observed or said. Avoid labels or assumptions about volume or personality.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (errorMsg != null) InlineErrorBanner(message = errorMsg.orEmpty())

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EvidenceSourceType.entries.forEach { src ->
                    FilterChip(
                        selected = sourceType == src,
                        onClick = { sourceType = src },
                        label = { Text(src.label) },
                        leadingIcon = if (sourceType == src) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null
                    )
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(120); errorMsg = null },
                label = { Text("Short title *") },
                placeholder = { Text("e.g., Storybook retell") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("evidence_title_input")
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Setting / Context", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MeebaConstants.EVIDENCE_CONTEXTS.forEach { ctx ->
                        FilterChip(
                            selected = context == ctx,
                            onClick = { context = ctx },
                            label = { Text(ctx) }
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Language Observed", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MeebaConstants.EVIDENCE_LANGUAGES.forEach { lang ->
                        FilterChip(
                            selected = languageUsed == lang,
                            onClick = { languageUsed = lang },
                            label = { Text(lang) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = observedFact,
                onValueChange = { observedFact = it.take(1500); errorMsg = null },
                label = { Text("Observed fact *") },
                placeholder = { Text(samplePrompt) },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth().testTag("evidence_fact_input")
            )

            OutlinedTextField(
                value = parentNote,
                onValueChange = { parentNote = it.take(800) },
                label = { Text("Optional context note") },
                minLines = 2,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = dateLabel,
                onValueChange = { dateLabel = it.take(60) },
                label = { Text("When observed (optional)") },
                placeholder = { Text("e.g., Dec 2026 or Term 2") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    when {
                        title.trim().length < 2 -> errorMsg = "Please add a short title (at least 2 characters)."
                        observedFact.trim().length < 5 -> errorMsg = "Please describe the observed fact (at least 5 characters)."
                        else -> onSubmit(sourceType, title, context, languageUsed, observedFact, parentNote, dateLabel)
                    }
                },
                enabled = !isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("submit_evidence_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Save Observation")
                }
            }
        }
    }
}
