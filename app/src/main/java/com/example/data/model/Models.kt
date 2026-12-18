package com.example.data.model

import android.graphics.Bitmap
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

object ValidationBounds {
    const val MAX_NAME_LEN = 60
    const val MAX_LABEL_LEN = 40
    const val MAX_NOTES_LEN = 300
    const val MAX_CHECKIN_NOTE_LEN = 200
    const val MAX_SESSION_TAG_LEN = 40
    const val MAX_AI_SUMMARY_LEN = 300
    const val MAX_PHOTO_BASE64_LEN = 35_000
    const val MAX_SNAPSHOT_BASE64_LEN = 25_000
    const val MAX_DISPLAY_NAME_LEN = 100
    const val MIN_COOLDOWN_MINUTES = 0
    const val MAX_COOLDOWN_MINUTES = 60
    const val DEFAULT_SESSION_TAG = "General"
    const val DEFAULT_COOLDOWN_MINUTES = 2

    val PRESET_SESSION_TAGS = listOf(
        "General",
        "Check-in",
        "Morning",
        "Afternoon",
        "Evening",
        "Workshop",
    )

    val COOLDOWN_OPTIONS = listOf(0, 1, 2, 5, 10, 30)
}

enum class VerificationMethod {
    AI_VERIFIED,
    MANUAL,
    ENROLLMENT;

    companion object {
        fun fromRaw(raw: String?): VerificationMethod =
            entries.firstOrNull { it.name == raw } ?: MANUAL
    }
}

enum class ConfidenceTier {
    HIGH,
    MEDIUM,
    LOW,
    NONE;

    companion object {
        fun fromRaw(raw: String?): ConfidenceTier =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

@Keep
@IgnoreExtraProperties
data class UserSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val activeSessionTag: String = ValidationBounds.DEFAULT_SESSION_TAG,
    val cooldownMinutes: Long = ValidationBounds.DEFAULT_COOLDOWN_MINUTES.toLong(),
    val useDarkTheme: Boolean = true,
    val showGrid: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Person(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val label: String = "",
    val notes: String = "",
    val photoBase64: String = "",
    val consentRecorded: Boolean = false,
    val appearanceCount: Long = 0L,
    @ServerTimestamp val firstSeenAt: Timestamp? = null,
    @ServerTimestamp val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun initials(): String {
        val parts = fullName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> "?"
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "${parts.first().first()}${parts.last().first()}".uppercase()
        }
    }
}

@Keep
@IgnoreExtraProperties
data class Appearance(
    @DocumentId val id: String = "",
    val userId: String = "",
    val personId: String = "",
    val personName: String = "",
    val occurrenceNumber: Long = 1L,
    val method: String = VerificationMethod.MANUAL.name,
    val confidenceTier: String = ConfidenceTier.NONE.name,
    val confidencePercent: Long = 0L,
    val aiSummary: String = "",
    val sessionTag: String = "",
    val note: String = "",
    val snapshotBase64: String = "",
    @ServerTimestamp val appearedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun resolvedMethod(): VerificationMethod = VerificationMethod.fromRaw(method)
    fun resolvedConfidenceTier(): ConfidenceTier = ConfidenceTier.fromRaw(confidenceTier)
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class CandidateMatch(
    val personId: String,
    val confidencePercent: Int,
    val reason: String,
)

data class AiVerificationResult(
    val matchedPersonId: String?,
    val confidenceTier: ConfidenceTier,
    val confidencePercent: Int,
    val facesDetected: Int,
    val framingQuality: String,
    val summary: String,
    val candidates: List<CandidateMatch>,
    val comparedCount: Int,
)

sealed interface CaptureFlowState {
    data object Idle : CaptureFlowState
    data class Analyzing(
        val capturedBitmap: Bitmap,
        val rosterCount: Int,
    ) : CaptureFlowState

    data class Verified(
        val capturedBitmap: Bitmap,
        val result: AiVerificationResult,
        val isEnrollMode: Boolean = false,
    ) : CaptureFlowState

    data class EnrollDirect(
        val capturedBitmap: Bitmap,
    ) : CaptureFlowState

    data class VerificationFailed(
        val capturedBitmap: Bitmap,
        val errorMessage: String,
    ) : CaptureFlowState
}

enum class CameraMode { VERIFY, ENROLL }

enum class FlashSetting { AUTO, ON, OFF }

enum class PeopleSort { MOST_SEEN, RECENT, ALPHA }

enum class HistoryFilter { ALL, TODAY, AI_VERIFIED, MANUAL, ENROLLMENT }

data class RecentLogBanner(
    val appearanceId: String,
    val personId: String,
    val personName: String,
    val occurrenceNumber: Long,
    val wasNewEnrollment: Boolean,
    val previousLastSeenAt: Timestamp?,
)
