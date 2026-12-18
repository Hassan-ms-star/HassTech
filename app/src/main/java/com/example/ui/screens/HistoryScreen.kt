package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.TimeFormatters
import com.example.data.model.Appearance
import com.example.data.model.HistoryFilter
import com.example.data.model.Person
import com.example.data.model.UiState
import com.example.data.model.VerificationMethod
import com.example.ui.components.ErrorStateCard
import com.example.ui.components.MethodChip
import com.example.ui.components.SnapshotThumbnail
import com.example.ui.components.StatusPill
import com.example.ui.components.UserAccountAvatar

@Composable
fun HistoryScreen(
    appearancesState: UiState<List<Appearance>>,
    people: List<Person>,
    filter: HistoryFilter,
    selectedTag: String?,
    userPhotoUrl: String?,
    userDisplayName: String?,
    onFilterChange: (HistoryFilter) -> Unit,
    onTagFilterChange: (String?) -> Unit,
    onOpenPerson: (String) -> Unit,
    onOpenCamera: () -> Unit,
    onOpenAccountSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val peopleById = remember(people) { people.associateBy { it.id } }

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
            val totalCount = (appearancesState as? UiState.Success)?.data?.size ?: 0
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.history_title),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (totalCount > 0) {
                        Text(
                            text = stringResource(
                                R.string.history_subtitle,
                                totalCount,
                                stringResource(if (totalCount == 1) R.string.word_appearance else R.string.word_appearances),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onOpenAccountSheet) {
                    UserAccountAvatar(
                        photoUrl = userPhotoUrl,
                        displayName = userDisplayName,
                        size = 34.dp,
                    )
                }
            }

            when (appearancesState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        ErrorStateCard(message = appearancesState.message)
                    }
                }
                is UiState.Success -> {
                    val allEntries = appearancesState.data
                    if (allEntries.isEmpty()) {
                        HistoryEmptyState(onOpenCamera = onOpenCamera)
                    } else {
                        val availableTags = remember(allEntries) {
                            allEntries.mapNotNull { it.sessionTag.takeIf { t -> t.isNotBlank() } }.distinct().take(12)
                        }
                        val filtered = remember(allEntries, filter, selectedTag) {
                            allEntries.filter { entry ->
                                val matchesMethod = when (filter) {
                                    HistoryFilter.ALL -> true
                                    HistoryFilter.TODAY -> TimeFormatters.isToday(entry.appearedAt)
                                    HistoryFilter.AI_VERIFIED -> entry.resolvedMethod() == VerificationMethod.AI_VERIFIED
                                    HistoryFilter.MANUAL -> entry.resolvedMethod() == VerificationMethod.MANUAL
                                    HistoryFilter.ENROLLMENT -> entry.resolvedMethod() == VerificationMethod.ENROLLMENT
                                }
                                val matchesTag = selectedTag == null || entry.sessionTag == selectedTag
                                matchesMethod && matchesTag
                            }
                        }
                        val grouped = remember(filtered) {
                            filtered.groupBy { TimeFormatters.formatSectionHeader(it.appearedAt) }
                        }

                        // Filter chips
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 4.dp),
                        ) {
                            val chips = listOf(
                                HistoryFilter.ALL to R.string.filter_all,
                                HistoryFilter.TODAY to R.string.filter_today,
                                HistoryFilter.AI_VERIFIED to R.string.filter_ai,
                                HistoryFilter.MANUAL to R.string.filter_manual,
                                HistoryFilter.ENROLLMENT to R.string.filter_enrollment,
                            )
                            items(chips) { (itemFilter, labelRes) ->
                                FilterChip(
                                    selected = filter == itemFilter,
                                    onClick = { onFilterChange(itemFilter) },
                                    label = { Text(stringResource(labelRes)) },
                                    modifier = Modifier.testTag("history_filter_${itemFilter.name.lowercase()}"),
                                )
                            }
                        }

                        if (availableTags.size > 1) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(bottom = 6.dp),
                            ) {
                                items(availableTags) { tag ->
                                    FilterChip(
                                        selected = selectedTag == tag,
                                        onClick = { onTagFilterChange(if (selectedTag == tag) null else tag) },
                                        label = { Text("#$tag") },
                                    )
                                }
                            }
                        }

                        if (filtered.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.history_filter_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                grouped.forEach { (sectionLabel, itemsInDay) ->
                                    item(key = "header_$sectionLabel") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 8.dp, bottom = 2.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = sectionLabel.uppercase(),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                text = "${itemsInDay.size}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    items(itemsInDay, key = { it.id }) { entry ->
                                        val livePerson = peopleById[entry.personId]
                                        val displayName = livePerson?.fullName ?: entry.personName
                                        val initials = livePerson?.initials() ?: displayName.take(2).uppercase()
                                        HistoryEntryCard(
                                            appearance = entry,
                                            displayName = displayName,
                                            initials = initials,
                                            onClick = {
                                                if (entry.personId.isNotBlank()) {
                                                    onOpenPerson(entry.personId)
                                                }
                                            },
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
}

@Composable
private fun HistoryEntryCard(
    appearance: Appearance,
    displayName: String,
    initials: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("history_entry_${appearance.id}"),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SnapshotThumbnail(
                cacheKey = "snap_${appearance.id}",
                base64 = appearance.snapshotBase64,
                contentDescription = stringResource(R.string.cd_person_portrait, displayName),
                size = 52.dp,
                fallbackInitials = initials,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        text = "#${appearance.occurrenceNumber}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = TimeFormatters.formatTime(appearance.appearedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HistoryEmptyState(onOpenCamera: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 340.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp),
                )
            }
            Text(
                text = stringResource(R.string.history_empty_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.history_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onOpenCamera,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(50.dp),
            ) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.history_empty_cta), fontWeight = FontWeight.Bold)
            }
        }
    }
}
