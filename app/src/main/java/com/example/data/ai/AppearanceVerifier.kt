package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.AiVerificationResult
import com.example.data.model.CandidateMatch
import com.example.data.model.ConfidenceTier
import com.example.data.model.ValidationBounds
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AppearanceVerifier"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class ReferencePortrait(
    val personId: String,
    val bitmap: Bitmap,
)

class AppearanceVerifier {

    private val responseSchema by lazy {
        Schema.obj(
        properties = mapOf(
            "matchedSlotId" to Schema.string(
                description = "Best matching reference slot ID such as REF_1, or NONE if no reference matches.",
            ),
            "confidenceTier" to Schema.enumeration(
                values = listOf("HIGH", "MEDIUM", "LOW", "NONE"),
                description = "Visual match confidence tier. Use NONE when matchedSlotId is NONE.",
            ),
            "confidencePercent" to Schema.integer(
                description = "Estimated visual match confidence from 0 to 100.",
            ),
            "facesDetected" to Schema.integer(
                description = "Number of distinct human faces clearly visible in the PROBE photo.",
            ),
            "framingQuality" to Schema.enumeration(
                values = listOf("GOOD", "TOO_DARK", "BLURRY", "OBSCURED", "NO_PERSON", "MULTIPLE_PEOPLE"),
                description = "Quality assessment of the PROBE photo for visual check-in comparison.",
            ),
            "summary" to Schema.string(
                description = "One concise, neutral sentence explaining the comparison result (under 200 characters).",
            ),
            "candidates" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "slotId" to Schema.string(description = "Reference slot ID such as REF_2."),
                        "confidencePercent" to Schema.integer(description = "Score from 0 to 100."),
                        "reason" to Schema.string(description = "Very short comparison note."),
                    ),
                ),
                description = "Up to 3 alternative plausible candidate slots ordered from highest to lowest score.",
            ),
        ),
        optionalProperties = listOf("candidates"),
    )
    }

    private val sharedSystemInstruction by lazy {
        content {
        text(
            "You are a visual check-in comparison assistant inside a private, consented attendance tracking app. " +
                "Each reference thumbnail represents an opted-in participant labeled strictly with an anonymous slot ID " +
                "(REF_1, REF_2, ...). Compare the single PROBE camera photo against the numbered reference thumbnails " +
                "solely to help the human operator confirm whether the attendee is a returning participant so they can " +
                "approve and record an appearance count. Never guess real-world identities, names, ages, ethnicities, " +
                "or sensitive traits. Focus on consistent facial geometry and visual features while accounting for normal " +
                "changes like lighting, glasses, angle, or clothing. Be conservative: if no clear face is visible or the " +
                "match is uncertain, return matchedSlotId = NONE (or confidenceTier = LOW) and explain concisely.",
        )
    }
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = this@AppearanceVerifier.responseSchema
        maxOutputTokens = 4096
        temperature = 0.1f
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = sharedSystemInstruction,
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = sharedSystemInstruction,
        )
    }

    suspend fun verifyAgainstReferences(
        probeBitmap: Bitmap,
        references: List<ReferencePortrait>,
    ): AiVerificationResult {
        if (references.isEmpty()) {
            return AiVerificationResult(
                matchedPersonId = null,
                confidenceTier = ConfidenceTier.NONE,
                confidencePercent = 0,
                facesDetected = 1,
                framingQuality = "GOOD",
                summary = "No enrolled profiles yet. Enroll this photo to start counting appearances.",
                candidates = emptyList(),
                comparedCount = 0,
            )
        }

        val slotToPersonId = linkedMapOf<String, String>()
        val prompt = content {
            text("PROBE CHECK-IN PHOTO:")
            image(probeBitmap)
            text("ENROLLED REFERENCE PORTRAITS (${references.size} total):")
            references.forEachIndexed { index, ref ->
                val slotId = "REF_${index + 1}"
                slotToPersonId[slotId] = ref.personId
                text("$slotId:")
                image(ref.bitmap)
            }
            text(
                "Compare the PROBE photo against the reference slots above and return the structured JSON verdict. " +
                    "Use HIGH for a strong consistent match (80-100), MEDIUM for a likely match needing host review (55-79), " +
                    "LOW for weak resemblance (25-54), and NONE when the person does not match any reference (0-24).",
            )
        }

        val jsonText = runWithFallback(primaryModel, fallbackModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Verification returned an empty response. Please try again.")
        }

        val json = JSONObject(jsonText)
        val rawSlot = json.optString("matchedSlotId", "NONE").trim().uppercase()
        val matchedPersonId = slotToPersonId[rawSlot]
        val rawTier = ConfidenceTier.fromRaw(json.optString("confidenceTier", "NONE").trim().uppercase())
        val resolvedTier = if (matchedPersonId == null) ConfidenceTier.NONE else rawTier
        val confidencePct = json.optInt("confidencePercent", 0).coerceIn(0, 100)
        val facesDetected = json.optInt("facesDetected", 0).coerceAtLeast(0)
        val framingQuality = json.optString("framingQuality", "GOOD").trim().uppercase()
        val summary = json.optString("summary", "").trim().take(ValidationBounds.MAX_AI_SUMMARY_LEN)

        val candidatesList = buildList {
            val arr = json.optJSONArray("candidates")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val cSlot = obj.optString("slotId", "").trim().uppercase()
                    val cPersonId = slotToPersonId[cSlot] ?: continue
                    if (cPersonId == matchedPersonId) continue
                    val cScore = obj.optInt("confidencePercent", 0).coerceIn(0, 100)
                    val cReason = obj.optString("reason", "").trim().take(120)
                    add(CandidateMatch(personId = cPersonId, confidencePercent = cScore, reason = cReason))
                }
            }
        }.distinctBy { it.personId }.sortedByDescending { it.confidencePercent }.take(3)

        return AiVerificationResult(
            matchedPersonId = matchedPersonId,
            confidenceTier = resolvedTier,
            confidencePercent = if (matchedPersonId == null) 0 else confidencePct,
            facesDetected = facesDetected,
            framingQuality = framingQuality,
            summary = summary.ifEmpty {
                if (matchedPersonId != null) {
                    "Visual comparison suggests a matching reference portrait."
                } else {
                    "No enrolled profile matched this frame."
                }
            },
            candidates = candidatesList,
            comparedCount = references.size,
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }
}
