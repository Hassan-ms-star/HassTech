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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.core.TimeFormatters
import com.example.data.model.Appearance
import com.example.data.model.PeopleSort
import com.example.data.model.Person
import com.example.data.model.UiState
import com.example.ui.RosterStats
import com.example.ui.components.CountBadge
import com.example.ui.components.ErrorStateCard
import com.example.ui.components.PersonPortrait
import com.example.ui.components.UserAccountAvatar
import com.google.firebase.Timestamp

@Composable
fun PeopleScreen(
    userId: String,
    peopleState: UiState<List<Person>>,
    appearances: List<Appearance>,
    stats: RosterStats,
    searchQuery: String,
    sort: PeopleSort,
    portraitVersion: Int,
    userPhotoUrl: String?,
    userDisplayName: String?,
    isExpanded: Boolean,
    isSaving: Boolean,
    onSearchChange: (String) -> Unit,
    onSortChange: (PeopleSort) -> Unit,
    onPersonClick: (String) -> Unit,
    onVerifyWithCamera: () -> Unit,
    onEnrollWithCamera: () -> Unit,
    onEnrollFromPhoto: (Uri) -> Unit,
    onOpenAccountSheet: () -> Unit,
    onUpdatePerson: (String, String, String, String, Uri?, () -> Unit) -> Unit,
    onDeletePerson: (String, () -> Unit) -> Unit,
    onDeleteAppearance: (Appearance) -> Unit,
    onManualLogPerson: (Person, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) onEnrollFromPhoto(uri)
    }

    var selectedExpandedId by remember { mutableStateOf<String?>(null) }

    val listPane: @Composable (Modifier) -> Unit = { paneModifier ->
        Box(
            modifier = paneModifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = if (isExpanded) 520.dp else 720.dp)
                    .statusBarsPadding(),
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.people_title),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            modifier = Modifier.testTag("people_import_photo_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = stringResource(R.string.people_empty_cta_photo),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = onOpenAccountSheet,
                            modifier = Modifier.testTag("people_account_button"),
                        ) {
                            UserAccountAvatar(
                                photoUrl = userPhotoUrl,
                                displayName = userDisplayName,
                                size = 34.dp,
                            )
                        }
                    }
                }

                when (peopleState) {
                    is UiState.Loading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    is UiState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            ErrorStateCard(message = peopleState.message)
                        }
                    }
                    is UiState.Success -> {
                        val allPeople = peopleState.data
                        if (allPeople.isEmpty()) {
                            PeopleEmptyState(
                                onEnrollWithCamera = onEnrollWithCamera,
                                onEnrollFromPhoto = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                            )
                        } else {
                            val filtered = remember(allPeople, searchQuery, sort) {
                                val q = searchQuery.trim().lowercase()
                                val base = if (q.isEmpty()) {
                                    allPeople
                                } else {
                                    allPeople.filter {
                                        it.fullName.lowercase().contains(q) ||
                                            it.label.lowercase().contains(q)
                                    }
                                }
                                when (sort) {
                                    PeopleSort.MOST_SEEN -> base.sortedWith(
                                        compareByDescending<Person> { it.appearanceCount }
                                            .thenByDescending { (it.lastSeenAt ?: Timestamp(0, 0)).toDate().time },
                                    )
                                    PeopleSort.RECENT -> base.sortedByDescending {
                                        (it.lastSeenAt ?: it.createdAt ?: Timestamp(0, 0)).toDate().time
                                    }
                                    PeopleSort.ALPHA -> base.sortedBy { it.fullName.lowercase() }
                                }
                            }

                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 8.dp,
                                    bottom = 96.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                // KPI Summary Row
                                item(key = "kpi_strip") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        KpiTile(
                                            label = stringResource(R.string.people_kpi_enrolled),
                                            value = stats.enrolledCount.toString(),
                                            highlighted = false,
                                            modifier = Modifier.weight(1f),
                                        )
                                        KpiTile(
                                            label = stringResource(R.string.people_kpi_total),
                                            value = stats.totalAppearances.toString(),
                                            highlighted = true,
                                            modifier = Modifier.weight(1f),
                                        )
                                        KpiTile(
                                            label = stringResource(R.string.people_kpi_today),
                                            value = stats.todayAppearances.toString(),
                                            highlighted = false,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }

                                // Search & Sort
                                item(key = "search_sort") {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = searchQuery,
                                            onValueChange = onSearchChange,
                                            placeholder = { Text(stringResource(R.string.people_search_hint)) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Search,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            },
                                            trailingIcon = {
                                                if (searchQuery.isNotEmpty()) {
                                                    IconButton(onClick = { onSearchChange("") }) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Close,
                                                            contentDescription = stringResource(R.string.cd_clear_search),
                                                        )
                                                    }
                                                }
                                            },
                                            singleLine = true,
                                            shape = RoundedCornerShape(16.dp),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("people_search_input"),
                                        )
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            item {
                                                FilterChip(
                                                    selected = sort == PeopleSort.MOST_SEEN,
                                                    onClick = { onSortChange(PeopleSort.MOST_SEEN) },
                                                    label = { Text(stringResource(R.string.sort_most_seen)) },
                                                )
                                            }
                                            item {
                                                FilterChip(
                                                    selected = sort == PeopleSort.RECENT,
                                                    onClick = { onSortChange(PeopleSort.RECENT) },
                                                    label = { Text(stringResource(R.string.sort_recent)) },
                                                )
                                            }
                                            item {
                                                FilterChip(
                                                    selected = sort == PeopleSort.ALPHA,
                                                    onClick = { onSortChange(PeopleSort.ALPHA) },
                                                    label = { Text(stringResource(R.string.sort_alpha)) },
                                                )
                                            }
                                        }
                                    }
                                }

                                if (filtered.isEmpty()) {
                                    item(key = "no_match") {
                                        Text(
                                            text = stringResource(R.string.people_no_results, searchQuery),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 32.dp),
                                        )
                                    }
                                } else {
                                    items(filtered, key = { it.id }) { person ->
                                        PersonRowCard(
                                            userId = userId,
                                            person = person,
                                            portraitVersion = portraitVersion,
                                            selected = isExpanded && selectedExpandedId == person.id,
                                            onClick = {
                                                if (isExpanded) {
                                                    selectedExpandedId = person.id
                                                } else {
                                                    onPersonClick(person.id)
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

            if ((peopleState as? UiState.Success)?.data?.isNotEmpty() == true) {
                ExtendedFloatingActionButton(
                    onClick = onEnrollWithCamera,
                    icon = { Icon(Icons.Rounded.PersonAdd, contentDescription = null) },
                    text = { Text(stringResource(R.string.fab_enroll), fontWeight = FontWeight.Bold) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .testTag("fab_enroll_person"),
                )
            }
        }
    }

    if (isExpanded) {
        val people = (peopleState as? UiState.Success)?.data.orEmpty()
        val activePerson = people.firstOrNull { it.id == selectedExpandedId }
        Row(modifier = modifier.fillMaxSize()) {
            listPane(Modifier.weight(0.46f))
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(
                modifier = Modifier
                    .weight(0.54f)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.background),
            ) {
                if (activePerson != null) {
                    val personAppearances = remember(appearances, activePerson.id) {
                        appearances.filter { it.personId == activePerson.id }
                    }
                    PersonDetailPane(
                        userId = userId,
                        person = activePerson,
                        appearances = personAppearances,
                        portraitVersion = portraitVersion,
                        showBackButton = false,
                        isSaving = isSaving,
                        onBack = {},
                        onVerifyWithCamera = onVerifyWithCamera,
                        onManualLog = { note -> onManualLogPerson(activePerson, note) },
                        onUpdatePerson = { name, label, notes, uri, done ->
                            onUpdatePerson(activePerson.id, name, label, notes, uri, done)
                        },
                        onDeletePerson = {
                            onDeletePerson(activePerson.id) { selectedExpandedId = null }
                        },
                        onDeleteAppearance = onDeleteAppearance,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.select_person_placeholder),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    } else {
        listPane(modifier)
    }
}

@Composable
private fun KpiTile(
    label: String,
    value: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.Bold,
                ),
                color = if (highlighted) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PersonRowCard(
    userId: String,
    person: Person,
    portraitVersion: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("person_card_${person.id}"),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PersonPortrait(
                userId = userId,
                person = person,
                portraitVersion = portraitVersion,
                size = 54.dp,
                shape = RoundedCornerShape(14.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = person.fullName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    if (person.label.isNotBlank()) add(person.label)
                    add(stringResource(R.string.label_last_seen, TimeFormatters.formatRelative(person.lastSeenAt)))
                }.joinToString(" · ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (person.appearanceCount == 1L) {
                        stringResource(R.string.visits_singular)
                    } else {
                        stringResource(R.string.visits_plural, person.appearanceCount)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            CountBadge(count = person.appearanceCount)
        }
    }
}

@Composable
private fun PeopleEmptyState(
    onEnrollWithCamera: () -> Unit,
    onEnrollFromPhoto: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 360.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val context = LocalContext.current
            val emptyArtRequest = remember(context) {
                ImageRequest.Builder(context)
                    .data(R.drawable.img_empty_roster_1797599339433)
                    .allowRgb565(true)
                    .crossfade(120)
                    .build()
            }
            AsyncImage(
                model = emptyArtRequest,
                contentDescription = stringResource(R.string.cd_empty_roster),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
            Text(
                text = stringResource(R.string.people_empty_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.people_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onEnrollWithCamera,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("empty_enroll_camera_button"),
            ) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.people_empty_cta_camera), fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onEnrollFromPhoto,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("empty_enroll_photo_button"),
            ) {
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.people_empty_cta_photo))
            }
        }
    }
}
