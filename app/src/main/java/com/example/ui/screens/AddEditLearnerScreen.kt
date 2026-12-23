package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.LearnerProfile
import com.example.data.MeebaConstants
import com.example.data.MeebaCurriculum
import com.example.ui.components.InlineErrorBanner

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditLearnerScreen(
    existingLearner: LearnerProfile?,
    isSaving: Boolean,
    onBack: () -> Unit,
    onSave: (
        displayName: String,
        ageBand: String,
        grade: String,
        preferredLanguage: String,
        bilingualBalanceNote: String,
        interests: List<String>,
        baselineSummary: String,
        baselineContexts: String,
        baselineListeningNote: String,
        baselineComfortNote: String
    ) -> Unit
) {
    BackHandler(onBack = onBack)

    var displayName by remember(existingLearner?.id) { mutableStateOf(existingLearner?.displayName.orEmpty()) }
    var ageBand by remember(existingLearner?.id) { mutableStateOf(existingLearner?.ageBand ?: "7-9") }
    var grade by remember(existingLearner?.id) { mutableStateOf(existingLearner?.grade.orEmpty()) }
    var preferredLanguage by remember(existingLearner?.id) {
        mutableStateOf(existingLearner?.preferredLanguage ?: "Bilingual Hindi-English")
    }
    var bilingualBalanceNote by remember(existingLearner?.id) {
        mutableStateOf(existingLearner?.bilingualBalanceNote.orEmpty())
    }
    val selectedInterests = remember(existingLearner?.id) {
        mutableStateListOf<String>().apply {
            addAll(existingLearner?.interests.orEmpty())
        }
    }
    var customInterest by remember { mutableStateOf("") }
    var baselineSummary by remember(existingLearner?.id) { mutableStateOf(existingLearner?.baselineSummary.orEmpty()) }
    var baselineContexts by remember(existingLearner?.id) { mutableStateOf(existingLearner?.baselineContexts.orEmpty()) }
    var baselineListeningNote by remember(existingLearner?.id) { mutableStateOf(existingLearner?.baselineListeningNote.orEmpty()) }
    var baselineComfortNote by remember(existingLearner?.id) { mutableStateOf(existingLearner?.baselineComfortNote.orEmpty()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val curriculumBand = MeebaCurriculum.bandFor(ageBand)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (existingLearner == null) "New Learner Profile" else "Edit Learner Profile",
                        style = MaterialTheme.typography.headlineSmall
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("edit_learner_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = "Share what you noticed! Blank spots stay honestly marked as unknown.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }

                if (validationError != null) {
                    InlineErrorBanner(message = validationError.orEmpty())
                }

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it.take(60); validationError = null },
                    label = { Text("First name or nickname *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("learner_name_input")
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Age Band (Curriculum Stage: ${curriculumBand.stageName})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MeebaConstants.AGE_BANDS.forEach { band ->
                            FilterChip(
                                selected = ageBand == band,
                                onClick = { ageBand = band },
                                label = { Text("Ages $band") },
                                leadingIcon = if (ageBand == band) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                modifier = Modifier.testTag("age_band_chip_$band")
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = grade,
                    onValueChange = { grade = it.take(40); validationError = null },
                    label = { Text("Grade *") },
                    placeholder = { Text("e.g., UKG, Grade 3, Class 9") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("learner_grade_input")
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Preferred Language",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MeebaConstants.PREFERRED_LANGUAGES.forEach { lang ->
                            FilterChip(
                                selected = preferredLanguage == lang,
                                onClick = { preferredLanguage = lang },
                                label = { Text(lang) },
                                leadingIcon = if (preferredLanguage == lang) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = bilingualBalanceNote,
                    onValueChange = { bilingualBalanceNote = it.take(500) },
                    label = { Text("Hindi-English context (optional)") },
                    placeholder = { Text("e.g., Speaks Hindi at home, reads stories in English at school") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Interests (${selectedInterests.size}/12)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val allOptions = (MeebaConstants.SUGGESTED_INTERESTS + selectedInterests).distinct()
                        allOptions.forEach { item ->
                            val isSelected = selectedInterests.contains(item)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    if (isSelected) selectedInterests.remove(item)
                                    else if (selectedInterests.size < 12) selectedInterests.add(item)
                                },
                                label = { Text(item) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = customInterest,
                            onValueChange = { customInterest = it.take(30) },
                            label = { Text("Add custom interest") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val trimmed = customInterest.trim()
                                if (trimmed.isNotEmpty() && !selectedInterests.contains(trimmed) && selectedInterests.size < 12) {
                                    selectedInterests.add(trimmed)
                                    customInterest = ""
                                }
                            },
                            enabled = customInterest.isNotBlank() && selectedInterests.size < 12,
                            modifier = Modifier.height(52.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add interest")
                        }
                    }
                }

                Text(
                    text = "Baseline Assessment (Observed Facts Only)",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )

                OutlinedTextField(
                    value = baselineSummary,
                    onValueChange = { baselineSummary = it.take(1500) },
                    label = { Text("Observed baseline summary") },
                    placeholder = { Text(curriculumBand.sampleObservationPrompt) },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("learner_baseline_input")
                )

                OutlinedTextField(
                    value = baselineContexts,
                    onValueChange = { baselineContexts = it.take(400) },
                    label = { Text("Where observed (optional)") },
                    placeholder = { Text("e.g., Home dinner table, school reading circle") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = baselineListeningNote,
                    onValueChange = { baselineListeningNote = it.take(600) },
                    label = { Text("Listening observations (optional)") },
                    placeholder = { Text("e.g., Follows multi-step story prompts when visual cues are present") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = baselineComfortNote,
                    onValueChange = { baselineComfortNote = it.take(600) },
                    label = { Text("Comfortable speaking contexts (optional)") },
                    placeholder = { Text("Note contexts—remember quiet voice does not mean low confidence") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(6.dp))

                Button(
                    onClick = {
                        when {
                            displayName.trim().isEmpty() -> validationError = "Please enter a first name or nickname."
                            grade.trim().isEmpty() -> validationError = "Please enter the learner's grade."
                            else -> onSave(
                                displayName,
                                ageBand,
                                grade,
                                preferredLanguage,
                                bilingualBalanceNote,
                                selectedInterests.toList(),
                                baselineSummary,
                                baselineContexts,
                                baselineListeningNote,
                                baselineComfortNote
                            )
                        }
                    },
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("save_learner_button"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (existingLearner == null) "Save Learner Profile" else "Update Profile")
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
