package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.TimeFormatters
import com.example.data.model.Appearance
import com.example.data.model.Person
import com.example.data.model.ValidationBounds
import com.example.ui.components.MethodChip
import com.example.ui.components.PersonPortrait
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.SevenDayCadenceChart
import com.example.ui.components.SnapshotThumbnail
import com.example.ui.components.StatusPill

@Composable
fun PersonDetailScreen(
    userId: String,
    person: Person?,
    appearances: List<Appearance>,
    portraitVersion: Int,
    isSaving: Boolean,
    onBack: () -> Unit,
    onVerifyWithCamera: () -> Unit,
    onManualLog: (Person, String) -> Unit,
    onUpdatePerson: (String, String, String, String, Uri?, () -> Unit) -> Unit,
    onDeletePerson: (String, () -> Unit) -> Unit,
    onDeleteAppearance: (Appearance) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (person == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .padding(16.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.detail_back_cd))
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.detail_not_found),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    PersonDetailPane(
        userId = userId,
        person = person,
        appearances = appearances,
        portraitVersion = portraitVersion,
        showBackButton = true,
        isSaving = isSaving,
        onBack = onBack,
        onVerifyWithCamera = onVerifyWithCamera,
        onManualLog = { note -> onManualLog(person, note) },
        onUpdatePerson = { name, label, notes, uri, done ->
            onUpdatePerson(person.id, name, label, notes, uri, done)
        },
        onDeletePerson = { onDeletePerson(person.id, onBack) },
        onDeleteAppearance = onDeleteAppearance,
        modifier = modifier,
    )
}

@Composable
fun PersonDetailPane(
    userId: String,
    person: Person,
    appearances: List<Appearance>,
    portraitVersion: Int,
    showBackButton: Boolean,
    isSaving: Boolean,
    onBack: () -> Unit,
    onVerifyWithCamera: () -> Unit,
    onManualLog: (String) -> Unit,
    onUpdatePerson: (String, String, String, Uri?, () -> Unit) -> Unit,
    onDeletePerson: () -> Unit,
    onDeleteAppearance: (Appearance) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeletePersonDialog by remember { mutableStateOf(false) }
    var showQuickLogDialog by remember { mutableStateOf(false) }
    var entryToDelete by remember { mutableStateOf<Appearance?>(null) }

    val cadenceBuckets = remember(appearances) {
        TimeFormatters.buildLast7DaysBuckets(appearances.map { it.appearedAt })
    }
    val thisWeekCount = remember(appearances) {
        appearances.count { TimeFormatters.isWithinDays(it.appearedAt, 7) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .statusBarsPadding(),
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showBackButton) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("detail_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.detail_back_cd),
                            )
                        }
                    } else {
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(
                        text = person.fullName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 220.dp),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { showEditDialog = true },
                        modifier = Modifier.testTag("detail_edit_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.detail_edit_cd),
                        )
                    }
                    IconButton(
                        onClick = { showDeletePersonDialog = true },
                        modifier = Modifier.testTag("detail_delete_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.detail_delete_cd),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Hero Profile Card
                item(key = "hero") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            PersonPortrait(
                                userId = userId,
                                person = person,
                                portraitVersion = portraitVersion,
                                size = 84.dp,
                                shape = RoundedCornerShape(20.dp),
                                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = person.fullName,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (person.label.isNotBlank()) {
                                    Text(
                                        text = person.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (person.consentRecorded) {
                                    StatusPill(
                                        text = stringResource(R.string.detail_consent_badge),
                                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.VerifiedUser,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(13.dp),
                                            )
                                        },
                                    )
                                }
                                if (person.notes.isNotBlank()) {
                                    Text(
                                        text = person.notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                // Counter + Stats card
                item(key = "counter") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = person.appearanceCount.toString().padStart(2, '0'),
                                    style = MaterialTheme.typography.displayLarge.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("detail_appearance_count"),
                                )
                                Text(
                                    text = stringResource(R.string.detail_total_label),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(bottom = 8.dp),
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                StatMiniColumn(
                                    label = stringResource(R.string.detail_first_seen),
                                    value = TimeFormatters.formatShortDate(person.firstSeenAt ?: person.createdAt),
                                    modifier = Modifier.weight(1f),
                                )
                                StatMiniColumn(
                                    label = stringResource(R.string.detail_last_seen),
                                    value = TimeFormatters.formatRelative(person.lastSeenAt),
                                    modifier = Modifier.weight(1f),
                                )
                                StatMiniColumn(
                                    label = stringResource(R.string.detail_this_week),
                                    value = thisWeekCount.toString(),
                                    modifier = Modifier.weight(0.8f),
                                )
                            }
                        }
                    }
                }

                // Quick Actions
                item(key = "actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onVerifyWithCamera,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("detail_verify_camera_button"),
                        ) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.detail_btn_camera_verify),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        OutlinedButton(
                            onClick = { showQuickLogDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("detail_quick_log_button"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.detail_btn_quick_log),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // 7-day cadence chart
                item(key = "cadence") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.detail_cadence_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            SevenDayCadenceChart(buckets = cadenceBuckets)
                        }
                    }
                }

                // Timeline header
                item(key = "timeline_header") {
                    SectionHeaderRow(
                        title = stringResource(R.string.detail_timeline_title),
                        trailing = "${appearances.size}",
                    )
                }

                if (appearances.isEmpty()) {
                    item(key = "timeline_empty") {
                        Text(
                            text = stringResource(R.string.detail_timeline_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                } else {
                    items(appearances, key = { it.id }) { entry ->
                        PersonAppearanceRow(
                            appearance = entry,
                            initials = person.initials(),
                            onRemove = { entryToDelete = entry },
                        )
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        EditPersonDialog(
            userId = userId,
            person = person,
            portraitVersion = portraitVersion,
            isSaving = isSaving,
            onDismiss = { showEditDialog = false },
            onSave = { name, label, notes, uri ->
                onUpdatePerson(name, label, notes, uri) { showEditDialog = false }
            },
        )
    }

    if (showDeletePersonDialog) {
        AlertDialog(
            onDismissRequest = { showDeletePersonDialog = false },
            title = { Text(stringResource(R.string.dialog_delete_person_title, person.fullName)) },
            text = { Text(stringResource(R.string.dialog_delete_person_body, person.appearanceCount)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeletePersonDialog = false
                        onDeletePerson()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.dialog_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeletePersonDialog = false }) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            },
        )
    }

    if (showQuickLogDialog) {
        var manualNote by remember { mutableStateOf("") }
        val nextCount = person.appearanceCount + 1L
        AlertDialog(
            onDismissRequest = { showQuickLogDialog = false },
            title = { Text(stringResource(R.string.dialog_quick_log_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.dialog_quick_log_body, nextCount, person.fullName))
                    OutlinedTextField(
                        value = manualNote,
                        onValueChange = { manualNote = it.take(ValidationBounds.MAX_CHECKIN_NOTE_LEN) },
                        label = { Text(stringResource(R.string.field_checkin_note)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showQuickLogDialog = false
                        onManualLog(manualNote)
                    },
                ) {
                    Text(stringResource(R.string.dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showQuickLogDialog = false }) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            },
        )
    }

    entryToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { entryToDelete = null },
            title = { Text(stringResource(R.string.dialog_delete_entry_title, target.occurrenceNumber)) },
            text = { Text(stringResource(R.string.dialog_delete_entry_body, person.fullName)) },
            confirmButton = {
                Button(
                    onClick = {
                        entryToDelete = null
                        onDeleteAppearance(target)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.dialog_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { entryToDelete = null }) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            },
        )
    }
}

@Composable
private fun StatMiniColumn(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PersonAppearanceRow(
    appearance: Appearance,
    initials: String,
    onRemove: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SnapshotThumbnail(
                cacheKey = "snap_${appearance.id}",
                base64 = appearance.snapshotBase64,
                contentDescription = stringResource(R.string.cd_captured_frame),
                size = 50.dp,
                fallbackInitials = initials,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "#${appearance.occurrenceNumber}",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = TimeFormatters.formatDateTime(appearance.appearedAt),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MethodChip(
                        method = appearance.resolvedMethod(),
                        confidencePercent = appearance.confidencePercent.toInt(),
                    )
                    if (appearance.sessionTag.isNotBlank()) {
                        StatusPill(
                            text = "#${appearance.sessionTag}",
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (appearance.note.isNotBlank()) {
                    Text(
                        text = appearance.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (appearance.aiSummary.isNotBlank()) {
                    Text(
                        text = appearance.aiSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.cd_remove_entry),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun EditPersonDialog(
    userId: String,
    person: Person,
    portraitVersion: Int,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, String, Uri?) -> Unit,
) {
    var fullName by remember(person) { mutableStateOf(person.fullName) }
    var label by remember(person) { mutableStateOf(person.label) }
    var notes by remember(person) { mutableStateOf(person.notes) }
    var replacementUri by remember { mutableStateOf<Uri?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) replacementUri = uri
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (replacementUri != null) {
                        AsyncImage(
                            model = replacementUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(60.dp)
                                .clip(RoundedCornerShape(14.dp)),
                        )
                    } else {
                        PersonPortrait(userId, person, portraitVersion, size = 60.dp)
                    }
                    OutlinedButton(
                        onClick = {
                            picker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.dialog_update_photo))
                    }
                }
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it.take(ValidationBounds.MAX_NAME_LEN) },
                    label = { Text(stringResource(R.string.field_full_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(ValidationBounds.MAX_LABEL_LEN) },
                    label = { Text(stringResource(R.string.field_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(ValidationBounds.MAX_NOTES_LEN) },
                    label = { Text(stringResource(R.string.field_notes)) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(fullName, label, notes, replacementUri) },
                enabled = !isSaving && fullName.trim().isNotEmpty(),
            ) {
                if (isSaving) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.dialog_save))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dialog_cancel))
            }
        },
    )
}
