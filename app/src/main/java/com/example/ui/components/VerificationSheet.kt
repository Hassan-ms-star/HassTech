package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.TimeFormatters
import com.example.data.model.AiVerificationResult
import com.example.data.model.CaptureFlowState
import com.example.data.model.ConfidenceTier
import com.example.data.model.Person
import com.example.data.model.ValidationBounds
import com.example.data.model.VerificationMethod

private enum class SheetStep {
    REVIEW_MATCH,
    NO_MATCH,
    PICK_PERSON,
    ENROLL_NEW,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VerificationBottomSheet(
    userId: String,
    captureFlow: CaptureFlowState,
    roster: List<Person>,
    portraitVersion: Int,
    activeSessionTag: String,
    cooldownMinutes: Int,
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onRetryAi: () -> Unit,
    onConfirmAppearance: (
        person: Person,
        bitmap: Bitmap,
        method: VerificationMethod,
        confidenceTier: ConfidenceTier,
        confidencePercent: Int,
        aiSummary: String?,
        note: String,
    ) -> Unit,
    onEnrollNew: (
        bitmap: Bitmap,
        fullName: String,
        label: String,
        notes: String,
        consentRecorded: Boolean,
        checkInNote: String,
    ) -> Unit,
) {
    val capturedBitmap = when (captureFlow) {
        is CaptureFlowState.Verified -> captureFlow.capturedBitmap
        is CaptureFlowState.EnrollDirect -> captureFlow.capturedBitmap
        is CaptureFlowState.VerificationFailed -> captureFlow.capturedBitmap
        else -> return
    }
    val aiResult = (captureFlow as? CaptureFlowState.Verified)?.result
    val aiFailure = (captureFlow as? CaptureFlowState.VerificationFailed)?.errorMessage

    val rosterById = remember(roster) { roster.associateBy { it.id } }
    val initialMatchedPerson = remember(aiResult, rosterById) {
        val id = aiResult?.matchedPersonId ?: return@remember null
        val tier = aiResult.confidenceTier
        if (tier == ConfidenceTier.HIGH || tier == ConfidenceTier.MEDIUM) rosterById[id] else null
    }

    var selectedPersonId by remember(captureFlow) { mutableStateOf(initialMatchedPerson?.id) }
    var wasManuallySelected by remember(captureFlow) { mutableStateOf(false) }
    var step by remember(captureFlow) {
        mutableStateOf(
            when {
                captureFlow is CaptureFlowState.EnrollDirect -> SheetStep.ENROLL_NEW
                initialMatchedPerson != null -> SheetStep.REVIEW_MATCH
                else -> SheetStep.NO_MATCH
            },
        )
    }

    var checkInNote by remember(captureFlow) { mutableStateOf("") }
    var fullName by remember(captureFlow) { mutableStateOf("") }
    var label by remember(captureFlow) { mutableStateOf("") }
    var notes by remember(captureFlow) { mutableStateOf("") }
    var consentChecked by remember(captureFlow) { mutableStateOf(false) }
    var pickerQuery by remember { mutableStateOf("") }
    var localValidationError by remember { mutableStateOf<String?>(null) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (step == SheetStep.PICK_PERSON || (step == SheetStep.ENROLL_NEW && captureFlow !is CaptureFlowState.EnrollDirect)) {
                        IconButton(
                            onClick = {
                                localValidationError = null
                                step = if (selectedPersonId != null) SheetStep.REVIEW_MATCH else SheetStep.NO_MATCH
                            },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.detail_back_cd),
                            )
                        }
                    }
                    Text(
                        text = when (step) {
                            SheetStep.ENROLL_NEW -> stringResource(
                                if (roster.isEmpty()) R.string.sheet_first_person else R.string.sheet_enroll_title,
                            )
                            SheetStep.PICK_PERSON -> stringResource(R.string.label_select_person)
                            SheetStep.REVIEW_MATCH -> stringResource(
                                if (!wasManuallySelected && aiResult?.confidenceTier == ConfidenceTier.HIGH) {
                                    R.string.sheet_match_found
                                } else {
                                    R.string.sheet_review_match
                                },
                            )
                            SheetStep.NO_MATCH -> stringResource(
                                if (aiFailure != null) R.string.sheet_ai_unavailable else R.string.sheet_no_match,
                            )
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.btn_retake))
                }
            }

            // Combined error callout
            val displayError = localValidationError ?: errorMessage
            if (displayError != null) {
                InlineCallout(
                    icon = Icons.Rounded.ErrorOutline,
                    text = displayError,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            }

            when (step) {
                SheetStep.REVIEW_MATCH -> {
                    val person = selectedPersonId?.let { rosterById[it] }
                    if (person != null) {
                        ReviewMatchContent(
                            userId = userId,
                            capturedBitmap = capturedBitmap,
                            person = person,
                            portraitVersion = portraitVersion,
                            aiResult = if (!wasManuallySelected) aiResult else null,
                            activeSessionTag = activeSessionTag,
                            cooldownMinutes = cooldownMinutes,
                            checkInNote = checkInNote,
                            onNoteChange = { checkInNote = it.take(ValidationBounds.MAX_CHECKIN_NOTE_LEN) },
                            isSaving = isSaving,
                            rosterCount = roster.size,
                            onConfirm = {
                                val method = if (wasManuallySelected || aiResult == null) {
                                    VerificationMethod.MANUAL
                                } else {
                                    VerificationMethod.AI_VERIFIED
                                }
                                val tier = if (method == VerificationMethod.AI_VERIFIED && aiResult != null) {
                                    aiResult.confidenceTier
                                } else {
                                    ConfidenceTier.HIGH
                                }
                                val pct = if (method == VerificationMethod.AI_VERIFIED && aiResult != null) {
                                    aiResult.confidencePercent
                                } else {
                                    100
                                }
                                onConfirmAppearance(
                                    person,
                                    capturedBitmap,
                                    method,
                                    tier,
                                    pct,
                                    if (method == VerificationMethod.AI_VERIFIED) aiResult?.summary else null,
                                    checkInNote,
                                )
                            },
                            onPickDifferent = { step = SheetStep.PICK_PERSON },
                            onEnrollNew = { step = SheetStep.ENROLL_NEW },
                        )
                    }
                }

                SheetStep.NO_MATCH -> {
                    NoMatchContent(
                        userId = userId,
                        capturedBitmap = capturedBitmap,
                        aiResult = aiResult,
                        aiFailure = aiFailure,
                        rosterById = rosterById,
                        portraitVersion = portraitVersion,
                        rosterCount = roster.size,
                        onSelectCandidate = { personId ->
                            selectedPersonId = personId
                            wasManuallySelected = true
                            step = SheetStep.REVIEW_MATCH
                        },
                        onRetryAi = onRetryAi,
                        onEnrollNew = { step = SheetStep.ENROLL_NEW },
                        onPickExisting = { step = SheetStep.PICK_PERSON },
                    )
                }

                SheetStep.PICK_PERSON -> {
                    PickPersonContent(
                        userId = userId,
                        roster = roster,
                        portraitVersion = portraitVersion,
                        query = pickerQuery,
                        onQueryChange = { pickerQuery = it },
                        onSelect = { person ->
                            selectedPersonId = person.id
                            wasManuallySelected = true
                            step = SheetStep.REVIEW_MATCH
                        },
                        onEnrollNew = { step = SheetStep.ENROLL_NEW },
                    )
                }

                SheetStep.ENROLL_NEW -> {
                    val nameReqErr = stringResource(R.string.error_name_required)
                    val consentReqErr = stringResource(R.string.error_consent_required)
                    EnrollNewContent(
                        capturedBitmap = capturedBitmap,
                        activeSessionTag = activeSessionTag,
                        fullName = fullName,
                        onFullNameChange = {
                            fullName = it.take(ValidationBounds.MAX_NAME_LEN)
                            localValidationError = null
                        },
                        label = label,
                        onLabelChange = { label = it.take(ValidationBounds.MAX_LABEL_LEN) },
                        notes = notes,
                        onNotesChange = { notes = it.take(ValidationBounds.MAX_NOTES_LEN) },
                        checkInNote = checkInNote,
                        onCheckInNoteChange = { checkInNote = it.take(ValidationBounds.MAX_CHECKIN_NOTE_LEN) },
                        consentChecked = consentChecked,
                        onConsentChange = {
                            consentChecked = it
                            localValidationError = null
                        },
                        isSaving = isSaving,
                        onSubmit = {
                            when {
                                fullName.trim().isEmpty() -> localValidationError = nameReqErr
                                !consentChecked -> localValidationError = consentReqErr
                                else -> {
                                    localValidationError = null
                                    onEnrollNew(capturedBitmap, fullName, label, notes, true, checkInNote)
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReviewMatchContent(
    userId: String,
    capturedBitmap: Bitmap,
    person: Person,
    portraitVersion: Int,
    aiResult: AiVerificationResult?,
    activeSessionTag: String,
    cooldownMinutes: Int,
    checkInNote: String,
    onNoteChange: (String) -> Unit,
    isSaving: Boolean,
    rosterCount: Int,
    onConfirm: () -> Unit,
    onPickDifferent: () -> Unit,
    onEnrollNew: () -> Unit,
) {
    // Side-by-side comparison frames
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LabeledFrame(
            caption = stringResource(R.string.label_captured),
            modifier = Modifier.weight(1f),
        ) {
            Image(
                bitmap = capturedBitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.cd_captured_frame),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        LabeledFrame(
            caption = stringResource(R.string.label_reference),
            modifier = Modifier.weight(1f),
            borderColor = if (aiResult?.confidenceTier == ConfidenceTier.HIGH || aiResult == null) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f)
            },
        ) {
            PersonPortrait(
                userId = userId,
                person = person,
                portraitVersion = portraitVersion,
                size = 160.dp,
                shape = RoundedCornerShape(16.dp),
                borderColor = Color.Transparent,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    // Confidence & face badges
    if (aiResult != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val isHigh = aiResult.confidenceTier == ConfidenceTier.HIGH
            StatusPill(
                text = stringResource(
                    if (isHigh) R.string.badge_confidence_high else R.string.badge_confidence_medium,
                    aiResult.confidencePercent,
                ),
                containerColor = if (isHigh) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.tertiaryContainer
                },
                contentColor = if (isHigh) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onTertiaryContainer
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (isHigh) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(13.dp),
                    )
                },
            )
            FaceCountPill(facesDetected = aiResult.facesDetected)
        }
    }

    // Person + appearance counter transition card
    val nextCount = person.appearanceCount + 1L
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = person.fullName,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = buildList {
                    if (person.label.isNotBlank()) add(person.label)
                    add(stringResource(R.string.label_last_seen, TimeFormatters.formatRelative(person.lastSeenAt)))
                }.joinToString(" · ")
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.width(12.dp))

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = person.appearanceCount.toString(),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = nextCount.toString(),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }

    if (aiResult != null && aiResult.summary.isNotBlank()) {
        Text(
            text = aiResult.summary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    // Warnings: multi-face & duplicate cooldown
    if (aiResult != null && aiResult.facesDetected > 1) {
        InlineCallout(
            icon = Icons.Rounded.Groups,
            text = stringResource(R.string.multi_face_warning),
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }
    val lastSeenMs = person.lastSeenAt?.toDate()?.time
    val isWithinCooldown = cooldownMinutes > 0 && lastSeenMs != null &&
        (System.currentTimeMillis() - lastSeenMs) in 0L..(cooldownMinutes * 60_000L)
    if (isWithinCooldown) {
        InlineCallout(
            icon = Icons.Rounded.WarningAmber,
            text = stringResource(R.string.cooldown_warning, TimeFormatters.formatDurationSince(person.lastSeenAt)),
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }

    OutlinedTextField(
        value = checkInNote,
        onValueChange = onNoteChange,
        label = { Text(stringResource(R.string.field_checkin_note)) },
        placeholder = { Text(stringResource(R.string.field_checkin_note_hint)) },
        supportingText = { Text("#$activeSessionTag") },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    )

    Button(
        onClick = onConfirm,
        enabled = !isSaving,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("confirm_appearance_button"),
    ) {
        if (isSaving) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.5.dp,
            )
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.btn_saving))
        } else {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.btn_confirm_appearance, nextCount),
                fontWeight = FontWeight.Bold,
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (rosterCount > 1) {
            OutlinedButton(
                onClick = onPickDifferent,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("pick_different_person_button"),
            ) {
                Text(stringResource(R.string.btn_pick_different), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        OutlinedButton(
            onClick = onEnrollNew,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("enroll_new_from_match_button"),
        ) {
            Text(stringResource(R.string.btn_enroll_new), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun NoMatchContent(
    userId: String,
    capturedBitmap: Bitmap,
    aiResult: AiVerificationResult?,
    aiFailure: String?,
    rosterById: Map<String, Person>,
    portraitVersion: Int,
    rosterCount: Int,
    onSelectCandidate: (String) -> Unit,
    onRetryAi: () -> Unit,
    onEnrollNew: () -> Unit,
    onPickExisting: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
        ) {
            Image(
                bitmap = capturedBitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.cd_captured_frame),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (aiResult != null) {
                FaceCountPill(facesDetected = aiResult.facesDetected)
                Text(
                    text = aiResult.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (rosterCount > aiResult.comparedCount && aiResult.comparedCount > 0) {
                    Text(
                        text = stringResource(R.string.badge_checked_limit, aiResult.comparedCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (aiFailure != null) {
        InlineCallout(
            icon = Icons.Rounded.ErrorOutline,
            text = aiFailure,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
        OutlinedButton(
            onClick = onRetryAi,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("retry_ai_button"),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.btn_retry_ai))
        }
    }

    if (aiResult != null && aiResult.facesDetected == 0) {
        InlineCallout(
            icon = Icons.Rounded.WarningAmber,
            text = stringResource(R.string.no_face_warning),
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }

    // Plausible alternative candidates returned by AI
    val resolvedCandidates = remember(aiResult, rosterById) {
        val list = mutableListOf<Triple<Person, Int, String>>()
        if (aiResult != null) {
            if (aiResult.matchedPersonId != null && aiResult.confidenceTier == ConfidenceTier.LOW) {
                rosterById[aiResult.matchedPersonId]?.let {
                    list.add(Triple(it, aiResult.confidencePercent, aiResult.summary))
                }
            }
            aiResult.candidates.forEach { c ->
                rosterById[c.personId]?.let { p ->
                    if (list.none { it.first.id == p.id }) {
                        list.add(Triple(p, c.confidencePercent, c.reason))
                    }
                }
            }
        }
        list.take(3)
    }

    if (resolvedCandidates.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.label_possible_matches),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            resolvedCandidates.forEach { (person, score, reason) ->
                Surface(
                    onClick = { onSelectCandidate(person.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PersonPortrait(userId, person, portraitVersion, size = 44.dp, shape = RoundedCornerShape(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(person.fullName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (reason.isNotBlank()) {
                                Text(reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Text(
                            text = "$score%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }
        }
    }

    Button(
        onClick = onEnrollNew,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("enroll_new_button"),
    ) {
        Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.btn_enroll_new), fontWeight = FontWeight.Bold)
    }

    if (rosterCount > 0) {
        OutlinedButton(
            onClick = onPickExisting,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("match_existing_button"),
        ) {
            Icon(Icons.Rounded.PersonSearch, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.btn_match_existing))
        }
    }
}

@Composable
private fun PickPersonContent(
    userId: String,
    roster: List<Person>,
    portraitVersion: Int,
    query: String,
    onQueryChange: (String) -> Unit,
    onSelect: (Person) -> Unit,
    onEnrollNew: () -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.people_search_hint)) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    )

    val filtered = remember(roster, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) roster
        else roster.filter { it.fullName.lowercase().contains(q) || it.label.lowercase().contains(q) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        filtered.forEach { person ->
            Surface(
                onClick = { onSelect(person) },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PersonPortrait(userId, person, portraitVersion, size = 44.dp, shape = RoundedCornerShape(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(person.fullName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (person.label.isNotBlank()) {
                            Text(person.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    CountBadge(count = person.appearanceCount, emphasized = false)
                }
            }
        }
        if (filtered.isEmpty()) {
            Text(
                text = stringResource(R.string.people_no_results, query),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }
    }

    OutlinedButton(
        onClick = onEnrollNew,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
    ) {
        Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.btn_enroll_new))
    }
}

@Composable
private fun EnrollNewContent(
    capturedBitmap: Bitmap,
    activeSessionTag: String,
    fullName: String,
    onFullNameChange: (String) -> Unit,
    label: String,
    onLabelChange: (String) -> Unit,
    notes: String,
    onNotesChange: (String) -> Unit,
    checkInNote: String,
    onCheckInNoteChange: (String) -> Unit,
    consentChecked: Boolean,
    onConsentChange: (Boolean) -> Unit,
    isSaving: Boolean,
    onSubmit: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(92.dp)
                .clip(RoundedCornerShape(18.dp))
                .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), RoundedCornerShape(18.dp)),
        ) {
            Image(
                bitmap = capturedBitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.cd_captured_frame),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusPill(
                text = "#$activeSessionTag · #1",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            OutlinedTextField(
                value = fullName,
                onValueChange = onFullNameChange,
                label = { Text(stringResource(R.string.field_full_name)) },
                placeholder = { Text(stringResource(R.string.field_full_name_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("enroll_name_input"),
            )
        }
    }

    OutlinedTextField(
        value = label,
        onValueChange = onLabelChange,
        label = { Text(stringResource(R.string.field_label)) },
        placeholder = { Text(stringResource(R.string.field_label_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("enroll_label_input"),
    )

    OutlinedTextField(
        value = notes,
        onValueChange = onNotesChange,
        label = { Text(stringResource(R.string.field_notes)) },
        maxLines = 2,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    )

    OutlinedTextField(
        value = checkInNote,
        onValueChange = onCheckInNoteChange,
        label = { Text(stringResource(R.string.field_checkin_note)) },
        placeholder = { Text(stringResource(R.string.field_checkin_note_hint)) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (consentChecked) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onConsentChange(!consentChecked) }
            .testTag("enroll_consent_row"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = consentChecked,
                onCheckedChange = onConsentChange,
                modifier = Modifier.testTag("enroll_consent_checkbox"),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.consent_checkbox),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }

    Button(
        onClick = onSubmit,
        enabled = !isSaving,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("save_enroll_button"),
    ) {
        if (isSaving) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.5.dp,
            )
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.btn_saving))
        } else {
            Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.btn_save_enroll), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun LabeledFrame(
    caption: String,
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
                .clip(RoundedCornerShape(16.dp))
                .border(2.dp, borderColor, RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            content()
        }
        Text(
            text = caption,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FaceCountPill(facesDetected: Int) {
    val (text, bg, fg) = when {
        facesDetected == 1 -> Triple(
            stringResource(R.string.badge_faces_single),
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        facesDetected > 1 -> Triple(
            stringResource(R.string.badge_faces_multi, facesDetected),
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
        else -> Triple(
            stringResource(R.string.badge_faces_none),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
    }
    StatusPill(text = text, containerColor = bg, contentColor = fg)
}

@Composable
private fun InlineCallout(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
            )
        }
    }
}
