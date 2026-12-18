package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.core.unwrapFirestoreError
import com.example.data.model.Appearance
import com.example.data.model.ConfidenceTier
import com.example.data.model.Person
import com.example.data.model.UserSettings
import com.example.data.model.ValidationBounds
import com.example.data.model.VerificationMethod
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class EnrollOutcome(
    val personId: String,
    val appearanceId: String,
)

class TallyRepository private constructor(
    private val dbLazy: Lazy<FirebaseFirestore>,
    private val auth: FirebaseAuth,
) {
    constructor(
        db: FirebaseFirestore,
        auth: FirebaseAuth = Firebase.auth,
    ) : this(lazyOf(db), auth)

    constructor(
        dbProvider: () -> FirebaseFirestore,
        auth: FirebaseAuth = Firebase.auth,
    ) : this(lazy(LazyThreadSafetyMode.SYNCHRONIZED, dbProvider), auth)

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    private suspend fun awaitDb(): FirebaseFirestore =
        if (dbLazy.isInitialized()) dbLazy.value else withContext(Dispatchers.IO) { dbLazy.value }

    private fun requireMatchingUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) { "User must be signed in with Google before accessing Firestore." }
        check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user write." }
        return uid
    }

    private fun userDoc(db: FirebaseFirestore, userId: String) = db.collection("users").document(userId)
    private fun peopleCol(db: FirebaseFirestore, userId: String) = userDoc(db, userId).collection("people")
    private fun appearancesCol(db: FirebaseFirestore, userId: String) = userDoc(db, userId).collection("appearances")

    fun observeUserSettings(userId: String): Flow<UserSettings> {
        val path = "users/$userId"
        return flow {
            require(userId.isNotBlank()) { "User ID must not be blank" }
            val db = dbLazy.value
            emitAll(
                userDoc(db, userId)
                    .snapshots()
                    .map { snapshot ->
                        snapshot.toObject(
                            UserSettings::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        ) ?: UserSettings(id = userId, userId = userId)
                    },
            )
        }
            .flowOn(Dispatchers.IO)
            .catch { error ->
                val firestoreError = unwrapFirestoreError(error)
                if (firestoreError == null && error is CancellationException) throw error
                val toLog = firestoreError ?: (error as? Exception)
                if (toLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(toLog, OperationType.GET, path)
                }
                throw error
            }
    }

    fun observePeople(userId: String): Flow<List<Person>> {
        val path = "users/$userId/people"
        return flow {
            require(userId.isNotBlank()) { "User ID must not be blank" }
            val db = dbLazy.value
            emitAll(
                peopleCol(db, userId)
                    .orderBy("appearanceCount", Query.Direction.DESCENDING)
                    .snapshots()
                    .map { snapshot ->
                        snapshot.toObjects(
                            Person::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        )
                    },
            )
        }
            .flowOn(Dispatchers.IO)
            .catch { error ->
                val firestoreError = unwrapFirestoreError(error)
                if (firestoreError == null && error is CancellationException) throw error
                val toLog = firestoreError ?: (error as? Exception)
                if (toLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(toLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    fun observeAppearances(userId: String, limitCount: Long = 250L): Flow<List<Appearance>> {
        val path = "users/$userId/appearances"
        return flow {
            require(userId.isNotBlank()) { "User ID must not be blank" }
            val db = dbLazy.value
            emitAll(
                appearancesCol(db, userId)
                    .orderBy("appearedAt", Query.Direction.DESCENDING)
                    .limit(limitCount)
                    .snapshots()
                    .map { snapshot ->
                        snapshot.toObjects(
                            Appearance::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        )
                    },
            )
        }
            .flowOn(Dispatchers.IO)
            .catch { error ->
                val firestoreError = unwrapFirestoreError(error)
                if (firestoreError == null && error is CancellationException) throw error
                val toLog = firestoreError ?: (error as? Exception)
                if (toLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(toLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    suspend fun saveUserSettings(
        userId: String,
        displayName: String? = null,
        activeSessionTag: String? = null,
        cooldownMinutes: Int? = null,
        useDarkTheme: Boolean? = null,
        showGrid: Boolean? = null,
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireMatchingUserId(userId)
            val db = awaitDb()
            val docRef = userDoc(db, uid)
            val existing = docRef.get().await()

            val sanitizedTag = activeSessionTag?.trim()?.take(ValidationBounds.MAX_SESSION_TAG_LEN)
            val sanitizedName = displayName?.trim()?.take(ValidationBounds.MAX_DISPLAY_NAME_LEN)
            val sanitizedCooldown = cooldownMinutes?.coerceIn(
                ValidationBounds.MIN_COOLDOWN_MINUTES,
                ValidationBounds.MAX_COOLDOWN_MINUTES,
            )

            if (!existing.exists()) {
                val createMap = linkedMapOf<String, Any>(
                    "userId" to uid,
                    "activeSessionTag" to (if (sanitizedTag.isNullOrBlank()) ValidationBounds.DEFAULT_SESSION_TAG else sanitizedTag),
                    "cooldownMinutes" to (sanitizedCooldown ?: ValidationBounds.DEFAULT_COOLDOWN_MINUTES).toLong(),
                    "useDarkTheme" to (useDarkTheme ?: true),
                    "showGrid" to (showGrid ?: true),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (!sanitizedName.isNullOrEmpty()) {
                    createMap["displayName"] = sanitizedName
                }
                docRef.set(createMap).await()
            } else {
                val updates = linkedMapOf<String, Any>(
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (sanitizedName != null) updates["displayName"] = sanitizedName
                if (!sanitizedTag.isNullOrBlank()) updates["activeSessionTag"] = sanitizedTag
                if (sanitizedCooldown != null) updates["cooldownMinutes"] = sanitizedCooldown.toLong()
                if (useDarkTheme != null) updates["useDarkTheme"] = useDarkTheme
                if (showGrid != null) updates["showGrid"] = showGrid
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun enrollPerson(
        userId: String,
        fullName: String,
        label: String,
        notes: String,
        photoBase64: String,
        consentRecorded: Boolean,
        sessionTag: String,
        checkInNote: String,
        snapshotBase64: String,
    ): Result<EnrollOutcome> {
        var path = "users/$userId/people"
        return try {
            val uid = requireMatchingUserId(userId)
            val cleanName = fullName.trim().take(ValidationBounds.MAX_NAME_LEN)
            require(cleanName.isNotEmpty()) { "Full name is required." }
            require(consentRecorded) { "Participant consent must be confirmed." }

            val cleanLabel = label.trim().take(ValidationBounds.MAX_LABEL_LEN)
            val cleanNotes = notes.trim().take(ValidationBounds.MAX_NOTES_LEN)
            val cleanPhoto = if (photoBase64.length <= ValidationBounds.MAX_PHOTO_BASE64_LEN) photoBase64 else ""
            val cleanTag = sessionTag.trim().take(ValidationBounds.MAX_SESSION_TAG_LEN)
            val cleanCheckInNote = checkInNote.trim().take(ValidationBounds.MAX_CHECKIN_NOTE_LEN)
            val cleanSnapshot = if (snapshotBase64.length <= ValidationBounds.MAX_SNAPSHOT_BASE64_LEN) snapshotBase64 else ""

            val db = awaitDb()
            val personRef = peopleCol(db, uid).document()
            val appearanceRef = appearancesCol(db, uid).document()
            path = personRef.path

            val personMap = linkedMapOf<String, Any>(
                "userId" to uid,
                "fullName" to cleanName,
                "consentRecorded" to true,
                "appearanceCount" to 1L,
                "firstSeenAt" to FieldValue.serverTimestamp(),
                "lastSeenAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (cleanLabel.isNotEmpty()) personMap["label"] = cleanLabel
            if (cleanNotes.isNotEmpty()) personMap["notes"] = cleanNotes
            if (cleanPhoto.isNotEmpty()) personMap["photoBase64"] = cleanPhoto

            val appearanceMap = linkedMapOf<String, Any>(
                "userId" to uid,
                "personId" to personRef.id,
                "personName" to cleanName,
                "occurrenceNumber" to 1L,
                "method" to VerificationMethod.ENROLLMENT.name,
                "confidenceTier" to ConfidenceTier.HIGH.name,
                "confidencePercent" to 100L,
                "appearedAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            if (cleanTag.isNotEmpty()) appearanceMap["sessionTag"] = cleanTag
            if (cleanCheckInNote.isNotEmpty()) appearanceMap["note"] = cleanCheckInNote
            if (cleanSnapshot.isNotEmpty()) appearanceMap["snapshotBase64"] = cleanSnapshot

            val batch = db.batch()
            batch.set(personRef, personMap)
            batch.set(appearanceRef, appearanceMap)
            batch.commit().await()

            Result.success(EnrollOutcome(personId = personRef.id, appearanceId = appearanceRef.id))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordAppearance(
        userId: String,
        person: Person,
        method: VerificationMethod,
        confidenceTier: ConfidenceTier,
        confidencePercent: Int,
        aiSummary: String?,
        sessionTag: String,
        note: String,
        snapshotBase64: String,
    ): Result<String> {
        var path = "users/$userId/appearances"
        return try {
            val uid = requireMatchingUserId(userId)
            require(person.id.isNotBlank()) { "Person ID must not be blank." }
            val cleanName = person.fullName.trim().take(ValidationBounds.MAX_NAME_LEN)
            require(cleanName.isNotEmpty()) { "Person name must not be blank." }

            val nextOccurrence = (person.appearanceCount + 1L).coerceAtLeast(1L)
            val cleanPct = confidencePercent.coerceIn(0, 100).toLong()
            val cleanSummary = aiSummary?.trim()?.take(ValidationBounds.MAX_AI_SUMMARY_LEN).orEmpty()
            val cleanTag = sessionTag.trim().take(ValidationBounds.MAX_SESSION_TAG_LEN)
            val cleanNote = note.trim().take(ValidationBounds.MAX_CHECKIN_NOTE_LEN)
            val cleanSnapshot = if (snapshotBase64.length <= ValidationBounds.MAX_SNAPSHOT_BASE64_LEN) snapshotBase64 else ""

            val db = awaitDb()
            val personRef = peopleCol(db, uid).document(person.id)
            val appearanceRef = appearancesCol(db, uid).document()
            path = appearanceRef.path

            val appearanceMap = linkedMapOf<String, Any>(
                "userId" to uid,
                "personId" to person.id,
                "personName" to cleanName,
                "occurrenceNumber" to nextOccurrence,
                "method" to method.name,
                "confidenceTier" to confidenceTier.name,
                "confidencePercent" to cleanPct,
                "appearedAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            if (cleanSummary.isNotEmpty()) appearanceMap["aiSummary"] = cleanSummary
            if (cleanTag.isNotEmpty()) appearanceMap["sessionTag"] = cleanTag
            if (cleanNote.isNotEmpty()) appearanceMap["note"] = cleanNote
            if (cleanSnapshot.isNotEmpty()) appearanceMap["snapshotBase64"] = cleanSnapshot

            val batch = db.batch()
            batch.update(
                personRef,
                mapOf(
                    "appearanceCount" to FieldValue.increment(1L),
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.set(appearanceRef, appearanceMap)
            batch.commit().await()

            Result.success(appearanceRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePerson(
        userId: String,
        personId: String,
        fullName: String,
        label: String,
        notes: String,
        newPhotoBase64: String? = null,
    ): Result<Unit> {
        val path = "users/$userId/people/$personId"
        return try {
            val uid = requireMatchingUserId(userId)
            require(personId.isNotBlank()) { "Person ID must not be blank." }
            val cleanName = fullName.trim().take(ValidationBounds.MAX_NAME_LEN)
            require(cleanName.isNotEmpty()) { "Full name is required." }

            val updates = linkedMapOf<String, Any>(
                "fullName" to cleanName,
                "label" to label.trim().take(ValidationBounds.MAX_LABEL_LEN),
                "notes" to notes.trim().take(ValidationBounds.MAX_NOTES_LEN),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (newPhotoBase64 != null && newPhotoBase64.length <= ValidationBounds.MAX_PHOTO_BASE64_LEN) {
                updates["photoBase64"] = newPhotoBase64
            }

            val db = awaitDb()
            peopleCol(db, uid).document(personId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAppearance(
        userId: String,
        appearanceId: String,
        personId: String,
        currentPersonCount: Long,
        previousLastSeenAt: Timestamp? = null,
    ): Result<Unit> {
        val path = "users/$userId/appearances/$appearanceId"
        return try {
            val uid = requireMatchingUserId(userId)
            require(appearanceId.isNotBlank()) { "Appearance ID must not be blank." }
            val db = awaitDb()
            val appRef = appearancesCol(db, uid).document(appearanceId)
            val batch = db.batch()
            batch.delete(appRef)
            if (personId.isNotBlank() && currentPersonCount > 0L) {
                val personRef = peopleCol(db, uid).document(personId)
                val updates = linkedMapOf<String, Any>(
                    "appearanceCount" to FieldValue.increment(-1L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (previousLastSeenAt != null) {
                    updates["lastSeenAt"] = previousLastSeenAt
                }
                batch.update(personRef, updates)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePersonAndAppearances(
        userId: String,
        personId: String,
    ): Result<Unit> {
        val path = "users/$userId/people/$personId"
        return try {
            val uid = requireMatchingUserId(userId)
            require(personId.isNotBlank()) { "Person ID must not be blank." }

            val db = awaitDb()
            val relatedDocs = appearancesCol(db, uid)
                .whereEqualTo("personId", personId)
                .get()
                .await()
                .documents

            val allRefs = buildList {
                relatedDocs.forEach { add(it.reference) }
                add(peopleCol(db, uid).document(personId))
            }

            allRefs.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { ref -> batch.delete(ref) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
