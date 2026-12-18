package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ImageUtils
import com.example.core.TimeFormatters
import com.example.core.unwrapFirestoreError
import com.example.data.ai.AppearanceVerifier
import com.example.data.ai.ReferencePortrait
import com.example.data.model.Appearance
import com.example.data.model.CameraMode
import com.example.data.model.CaptureFlowState
import com.example.data.model.ConfidenceTier
import com.example.data.model.FlashSetting
import com.example.data.model.HistoryFilter
import com.example.data.model.PeopleSort
import com.example.data.model.Person
import com.example.data.model.RecentLogBanner
import com.example.data.model.UiState
import com.example.data.model.UserSettings
import com.example.data.model.ValidationBounds
import com.example.data.model.VerificationMethod
import com.example.data.repository.TallyRepository
import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "TallyViewModel"
private const val STOP_TIMEOUT_MS = 5_000L
private const val MAX_AI_REFERENCES = 20

data class RosterStats(
    val enrolledCount: Int = 0,
    val totalAppearances: Long = 0L,
    val todayAppearances: Int = 0,
)

class TallyViewModel(
    private val appContext: Context,
    private val repository: TallyRepository,
    private val verifier: AppearanceVerifier,
    val currentUserId: String,
    initialDisplayName: String?,
) : ViewModel() {

    private var verificationJob: Job? = null
    private var bannerJob: Job? = null

    val settings: StateFlow<UserSettings> = repository.observeUserSettings(currentUserId)
        .catch { error ->
            val fsErr = unwrapFirestoreError(error)
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing user settings", fsErr ?: error)
            emit(UserSettings(id = currentUserId, userId = currentUserId))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UserSettings(id = currentUserId, userId = currentUserId),
        )

    val peopleState: StateFlow<UiState<List<Person>>> = repository.observePeople(currentUserId)
        .map<List<Person>, UiState<List<Person>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = unwrapFirestoreError(error)
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Error observing people", root)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load enrolled profiles."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    val appearancesState: StateFlow<UiState<List<Appearance>>> = repository.observeAppearances(currentUserId)
        .map<List<Appearance>, UiState<List<Appearance>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = unwrapFirestoreError(error)
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Error observing appearances", root)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load appearance history."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    val rosterStats: StateFlow<RosterStats> = combine(peopleState, appearancesState) { pState, aState ->
        val people = (pState as? UiState.Success)?.data.orEmpty()
        val appearances = (aState as? UiState.Success)?.data.orEmpty()
        val todayBounds = TimeFormatters.dayBoundsMillis()
        val todayCount = appearances.count { entry ->
            val millis = entry.appearedAt?.toDate()?.time
            millis != null && millis in todayBounds
        }
        RosterStats(
            enrolledCount = people.size,
            totalAppearances = people.sumOf { it.appearanceCount },
            todayAppearances = todayCount,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = RosterStats(),
        )

    private val _cameraMode = MutableStateFlow(CameraMode.VERIFY)
    val cameraMode: StateFlow<CameraMode> = _cameraMode.asStateFlow()

    private val _useFrontCamera = MutableStateFlow(false)
    val useFrontCamera: StateFlow<Boolean> = _useFrontCamera.asStateFlow()

    private val _flashSetting = MutableStateFlow(FlashSetting.AUTO)
    val flashSetting: StateFlow<FlashSetting> = _flashSetting.asStateFlow()

    private val _lowLightDetected = MutableStateFlow(false)
    val lowLightDetected: StateFlow<Boolean> = _lowLightDetected.asStateFlow()

    private val _captureFlow = MutableStateFlow<CaptureFlowState>(CaptureFlowState.Idle)
    val captureFlow: StateFlow<CaptureFlowState> = _captureFlow.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    private val _recentBanner = MutableStateFlow<RecentLogBanner?>(null)
    val recentBanner: StateFlow<RecentLogBanner?> = _recentBanner.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _peopleSort = MutableStateFlow(PeopleSort.MOST_SEEN)
    val peopleSort: StateFlow<PeopleSort> = _peopleSort.asStateFlow()

    private val _historyFilter = MutableStateFlow(HistoryFilter.ALL)
    val historyFilter: StateFlow<HistoryFilter> = _historyFilter.asStateFlow()

    private val _historyTagFilter = MutableStateFlow<String?>(null)
    val historyTagFilter: StateFlow<String?> = _historyTagFilter.asStateFlow()

    private val _portraitVersion = MutableStateFlow(0)
    val portraitVersion: StateFlow<Int> = _portraitVersion.asStateFlow()

    // Local theme override so toggling feels immediate while syncing to Firestore.
    private val _localDarkTheme = MutableStateFlow<Boolean?>(null)
    val useDarkTheme: StateFlow<Boolean> = combine(settings, _localDarkTheme) { remote, local ->
        local ?: remote.useDarkTheme
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    private val _localShowGrid = MutableStateFlow<Boolean?>(null)
    val showGrid: StateFlow<Boolean> = combine(settings, _localShowGrid) { remote, local ->
        local ?: remote.showGrid
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    init {
        if (!initialDisplayName.isNullOrBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                delay(600L)
                repository.saveUserSettings(
                    userId = currentUserId,
                    displayName = initialDisplayName,
                )
            }
        }
    }

    fun setCameraMode(mode: CameraMode) {
        _cameraMode.value = mode
    }

    fun toggleCameraLens() {
        _useFrontCamera.value = !_useFrontCamera.value
    }

    fun cycleFlashSetting() {
        _flashSetting.value = when (_flashSetting.value) {
            FlashSetting.AUTO -> FlashSetting.ON
            FlashSetting.ON -> FlashSetting.OFF
            FlashSetting.OFF -> FlashSetting.AUTO
        }
    }

    fun updateLowLight(isLow: Boolean) {
        if (_lowLightDetected.value != isLow) {
            _lowLightDetected.value = isLow
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updatePeopleSort(sort: PeopleSort) {
        _peopleSort.value = sort
    }

    fun updateHistoryFilter(filter: HistoryFilter) {
        _historyFilter.value = filter
    }

    fun updateHistoryTagFilter(tag: String?) {
        _historyTagFilter.value = tag
    }

    fun clearActionError() {
        _actionError.value = null
    }

    fun dismissBanner() {
        bannerJob?.cancel()
        _recentBanner.value = null
    }

    fun dismissCaptureFlow() {
        verificationJob?.cancel()
        verificationJob = null
        _captureFlow.value = CaptureFlowState.Idle
        _actionError.value = null
    }

    fun handleCapturedBitmap(bitmap: Bitmap, forceEnroll: Boolean = false) {
        _actionError.value = null
        val roster = (peopleState.value as? UiState.Success)?.data.orEmpty()
        if (forceEnroll || _cameraMode.value == CameraMode.ENROLL || roster.isEmpty()) {
            _captureFlow.value = CaptureFlowState.EnrollDirect(bitmap)
            return
        }
        runAiVerification(bitmap, roster)
    }

    fun handlePickedPhotoUri(uri: Uri, forceEnroll: Boolean = false) {
        viewModelScope.launch {
            val bitmap = ImageUtils.loadBitmapFromUri(appContext, uri, maxDim = 768)
            if (bitmap == null) {
                _actionError.value = "Could not open the selected photo."
                return@launch
            }
            handleCapturedBitmap(bitmap, forceEnroll = forceEnroll)
        }
    }

    fun retryAiVerification() {
        val current = _captureFlow.value
        val bitmap = when (current) {
            is CaptureFlowState.VerificationFailed -> current.capturedBitmap
            is CaptureFlowState.Verified -> current.capturedBitmap
            else -> return
        }
        val roster = (peopleState.value as? UiState.Success)?.data.orEmpty()
        if (roster.isEmpty()) {
            _captureFlow.value = CaptureFlowState.EnrollDirect(bitmap)
            return
        }
        runAiVerification(bitmap, roster)
    }

    private fun runAiVerification(probeBitmap: Bitmap, roster: List<Person>) {
        verificationJob?.cancel()
        val recentCandidates = roster
            .sortedByDescending { (it.lastSeenAt ?: it.createdAt ?: Timestamp(0, 0)).toDate().time }
            .take(MAX_AI_REFERENCES)

        _captureFlow.value = CaptureFlowState.Analyzing(
            capturedBitmap = probeBitmap,
            rosterCount = recentCandidates.size,
        )

        verificationJob = viewModelScope.launch {
            try {
                val probeForAi = withContext(Dispatchers.Default) {
                    ImageUtils.scaleDown(probeBitmap, 512)
                }
                val refs = recentCandidates.mapNotNull { person ->
                    val refBmp = ImageUtils.loadReferenceBitmapForAi(
                        context = appContext,
                        userId = currentUserId,
                        personId = person.id,
                        fallbackBase64 = person.photoBase64,
                    )
                    refBmp?.let { ReferencePortrait(personId = person.id, bitmap = it) }
                }
                if (refs.isEmpty()) {
                    _captureFlow.value = CaptureFlowState.EnrollDirect(probeBitmap)
                    return@launch
                }
                val result = verifier.verifyAgainstReferences(probeForAi, refs)
                _captureFlow.value = CaptureFlowState.Verified(
                    capturedBitmap = probeBitmap,
                    result = result,
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI verification timed out after fallback", e)
                _captureFlow.value = CaptureFlowState.VerificationFailed(
                    capturedBitmap = probeBitmap,
                    errorMessage = "Verification timed out. Retry or pick the person manually below.",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI verification failed", e)
                _captureFlow.value = CaptureFlowState.VerificationFailed(
                    capturedBitmap = probeBitmap,
                    errorMessage = e.localizedMessage ?: "Visual verification could not complete.",
                )
            }
        }
    }

    fun enrollNewPerson(
        bitmap: Bitmap,
        fullName: String,
        label: String,
        notes: String,
        consentRecorded: Boolean,
        sessionTag: String,
        checkInNote: String,
        onComplete: () -> Unit = {},
    ) {
        if (_isSaving.value) return
        val cleanName = fullName.trim()
        if (cleanName.isEmpty() || cleanName.length > ValidationBounds.MAX_NAME_LEN) {
            _actionError.value = "Enter a name between 1 and ${ValidationBounds.MAX_NAME_LEN} characters."
            return
        }
        if (!consentRecorded) {
            _actionError.value = "Confirm participant consent before saving a reference photo."
            return
        }

        viewModelScope.launch {
            _isSaving.value = true
            _actionError.value = null
            try {
                val (photoB64, snapB64) = withContext(Dispatchers.Default) {
                    val p = ImageUtils.encodeCompactThumbnail(bitmap, ImageUtils.MAX_PERSON_BASE64_CHARS, startDim = 224)
                    val s = ImageUtils.encodeCompactThumbnail(bitmap, ImageUtils.MAX_SNAPSHOT_BASE64_CHARS, startDim = 160)
                    p to s
                }
                val result = repository.enrollPerson(
                    userId = currentUserId,
                    fullName = cleanName,
                    label = label,
                    notes = notes,
                    photoBase64 = photoB64,
                    consentRecorded = true,
                    sessionTag = sessionTag,
                    checkInNote = checkInNote,
                    snapshotBase64 = snapB64,
                )
                result.fold(
                    onSuccess = { outcome ->
                        ImageUtils.saveLocalPortrait(appContext, currentUserId, outcome.personId, bitmap)
                        _portraitVersion.value += 1
                        _captureFlow.value = CaptureFlowState.Idle
                        _cameraMode.value = CameraMode.VERIFY
                        showRecentBanner(
                            RecentLogBanner(
                                appearanceId = outcome.appearanceId,
                                personId = outcome.personId,
                                personName = cleanName,
                                occurrenceNumber = 1L,
                                wasNewEnrollment = true,
                                previousLastSeenAt = null,
                            ),
                        )
                        onComplete()
                    },
                    onFailure = { err ->
                        _actionError.value = err.localizedMessage ?: "Failed to enroll profile."
                    },
                )
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun confirmAppearance(
        person: Person,
        capturedBitmap: Bitmap?,
        method: VerificationMethod,
        confidenceTier: ConfidenceTier,
        confidencePercent: Int,
        aiSummary: String?,
        sessionTag: String,
        note: String,
        onComplete: () -> Unit = {},
    ) {
        if (_isSaving.value) return
        viewModelScope.launch {
            _isSaving.value = true
            _actionError.value = null
            try {
                val snapB64 = if (capturedBitmap != null) {
                    withContext(Dispatchers.Default) {
                        ImageUtils.encodeCompactThumbnail(
                            capturedBitmap,
                            ImageUtils.MAX_SNAPSHOT_BASE64_CHARS,
                            startDim = 160,
                        )
                    }
                } else {
                    ""
                }
                val previousLastSeen = person.lastSeenAt
                val nextCount = person.appearanceCount + 1L
                val result = repository.recordAppearance(
                    userId = currentUserId,
                    person = person,
                    method = method,
                    confidenceTier = confidenceTier,
                    confidencePercent = confidencePercent,
                    aiSummary = aiSummary,
                    sessionTag = sessionTag,
                    note = note,
                    snapshotBase64 = snapB64,
                )
                result.fold(
                    onSuccess = { appearanceId ->
                        _captureFlow.value = CaptureFlowState.Idle
                        showRecentBanner(
                            RecentLogBanner(
                                appearanceId = appearanceId,
                                personId = person.id,
                                personName = person.fullName,
                                occurrenceNumber = nextCount,
                                wasNewEnrollment = false,
                                previousLastSeenAt = previousLastSeen,
                            ),
                        )
                        onComplete()
                    },
                    onFailure = { err ->
                        _actionError.value = err.localizedMessage ?: "Failed to log appearance."
                    },
                )
            } finally {
                _isSaving.value = false
            }
        }
    }

    private fun safeRestoreTimestamp(candidate: Timestamp?): Timestamp? {
        if (candidate == null) return null
        val ageMs = System.currentTimeMillis() - candidate.toDate().time
        return if (ageMs >= 5_000L) candidate else null
    }

    fun undoRecentBanner() {
        val banner = _recentBanner.value ?: return
        dismissBanner()
        viewModelScope.launch {
            val result = if (banner.wasNewEnrollment) {
                repository.deletePersonAndAppearances(currentUserId, banner.personId).also { res ->
                    if (res.isSuccess) {
                        ImageUtils.deleteLocalPortrait(appContext, currentUserId, banner.personId)
                        _portraitVersion.value += 1
                    }
                }
            } else {
                val currentCount = (peopleState.value as? UiState.Success)?.data
                    ?.firstOrNull { it.id == banner.personId }
                    ?.appearanceCount
                    ?: banner.occurrenceNumber
                repository.deleteAppearance(
                    userId = currentUserId,
                    appearanceId = banner.appearanceId,
                    personId = banner.personId,
                    currentPersonCount = currentCount,
                    previousLastSeenAt = safeRestoreTimestamp(banner.previousLastSeenAt),
                )
            }
            result.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Could not undo the last entry."
            }
        }
    }

    fun updatePersonProfile(
        personId: String,
        fullName: String,
        label: String,
        notes: String,
        replacementPhotoUri: Uri?,
        onComplete: () -> Unit,
    ) {
        if (_isSaving.value) return
        val cleanName = fullName.trim()
        if (cleanName.isEmpty() || cleanName.length > ValidationBounds.MAX_NAME_LEN) {
            _actionError.value = "Enter a name between 1 and ${ValidationBounds.MAX_NAME_LEN} characters."
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            _actionError.value = null
            try {
                var newBitmap: Bitmap? = null
                var newPhotoB64: String? = null
                if (replacementPhotoUri != null) {
                    newBitmap = ImageUtils.loadBitmapFromUri(appContext, replacementPhotoUri, maxDim = 768)
                    if (newBitmap != null) {
                        newPhotoB64 = withContext(Dispatchers.Default) {
                            ImageUtils.encodeCompactThumbnail(newBitmap, ImageUtils.MAX_PERSON_BASE64_CHARS, startDim = 224)
                        }
                    }
                }
                val result = repository.updatePerson(
                    userId = currentUserId,
                    personId = personId,
                    fullName = cleanName,
                    label = label,
                    notes = notes,
                    newPhotoBase64 = newPhotoB64,
                )
                result.fold(
                    onSuccess = {
                        if (newBitmap != null) {
                            ImageUtils.saveLocalPortrait(appContext, currentUserId, personId, newBitmap)
                            _portraitVersion.value += 1
                        }
                        onComplete()
                    },
                    onFailure = { err ->
                        _actionError.value = err.localizedMessage ?: "Failed to update profile."
                    },
                )
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun deleteAppearanceEntry(appearance: Appearance) {
        viewModelScope.launch {
            _actionError.value = null
            val person = (peopleState.value as? UiState.Success)?.data?.firstOrNull { it.id == appearance.personId }
            val otherAppearances = (appearancesState.value as? UiState.Success)?.data
                ?.filter { it.personId == appearance.personId && it.id != appearance.id }
                .orEmpty()
            val fallbackLastSeen = otherAppearances.firstOrNull()?.appearedAt ?: person?.firstSeenAt

            val result = repository.deleteAppearance(
                userId = currentUserId,
                appearanceId = appearance.id,
                personId = appearance.personId,
                currentPersonCount = person?.appearanceCount ?: 0L,
                previousLastSeenAt = safeRestoreTimestamp(fallbackLastSeen),
            )
            result.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Failed to remove appearance."
            }
        }
    }

    fun deletePerson(personId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            _isSaving.value = true
            _actionError.value = null
            try {
                val result = repository.deletePersonAndAppearances(currentUserId, personId)
                result.fold(
                    onSuccess = {
                        ImageUtils.deleteLocalPortrait(appContext, currentUserId, personId)
                        _portraitVersion.value += 1
                        onDeleted()
                    },
                    onFailure = { err ->
                        _actionError.value = err.localizedMessage ?: "Failed to delete profile."
                    },
                )
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun setActiveSessionTag(tag: String) {
        val clean = tag.trim().take(ValidationBounds.MAX_SESSION_TAG_LEN)
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.saveUserSettings(userId = currentUserId, activeSessionTag = clean)
                .onFailure { _actionError.value = it.localizedMessage ?: "Failed to save session label." }
        }
    }

    fun setCooldownMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(ValidationBounds.MIN_COOLDOWN_MINUTES, ValidationBounds.MAX_COOLDOWN_MINUTES)
        viewModelScope.launch {
            repository.saveUserSettings(userId = currentUserId, cooldownMinutes = clamped)
                .onFailure { _actionError.value = it.localizedMessage ?: "Failed to save cooldown setting." }
        }
    }

    fun setDarkTheme(enabled: Boolean) {
        _localDarkTheme.value = enabled
        viewModelScope.launch {
            repository.saveUserSettings(userId = currentUserId, useDarkTheme = enabled)
        }
    }

    fun setShowGrid(enabled: Boolean) {
        _localShowGrid.value = enabled
        viewModelScope.launch {
            repository.saveUserSettings(userId = currentUserId, showGrid = enabled)
        }
    }

    private fun showRecentBanner(banner: RecentLogBanner) {
        bannerJob?.cancel()
        _recentBanner.value = banner
        bannerJob = viewModelScope.launch {
            delay(5_000L)
            _recentBanner.value = null
        }
    }
}
