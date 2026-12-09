package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.model.CurrencyOption
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.PaymentMethod
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ExpenseRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        if (expectedUserId != null) {
            check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user operation." }
        }
        return uid
    }

    fun observeExpenses(userId: String): Flow<List<Expense>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/expenses"
        emitAll(
            db.collection("users").document(uid).collection("expenses")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Expense::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<Expense> { it.incurredAtMillis }
                            .thenByDescending { it.createdAt ?: Timestamp(0, 0) }
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(userId: String, fallbackName: String): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val safeName = fallbackName.trim().ifBlank { "Folio Member" }.take(80)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "monthlyBudgetCents" to UserProfile.DEFAULT_BUDGET_CENTS,
                    "currencyCode" to CurrencyOption.USD.code,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBudgetSettings(
        userId: String,
        displayName: String,
        monthlyBudgetCents: Long,
        currencyCode: String
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val cleanName = displayName.trim()
            require(cleanName.length in 1..80) { "Display name must be 1 to 80 characters." }
            require(monthlyBudgetCents in 0L..1_000_000_000L) { "Budget amount out of range." }
            require(CurrencyOption.entries.any { it.code == currencyCode }) { "Unsupported currency." }

            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "displayName" to cleanName,
                        "monthlyBudgetCents" to monthlyBudgetCents,
                        "currencyCode" to currencyCode,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to cleanName,
                        "monthlyBudgetCents" to monthlyBudgetCents,
                        "currencyCode" to currencyCode,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addExpense(
        userId: String,
        title: String,
        amountCents: Long,
        category: ExpenseCategory,
        paymentMethod: PaymentMethod,
        note: String?,
        incurredAtMillis: Long,
        recurring: Boolean
    ): Result<Unit> {
        var docPath = "users/$userId/expenses"
        return try {
            val uid = requireUserId(userId)
            val cleanTitle = title.trim()
            val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
            require(cleanTitle.length in 1..80) { "Title must be 1 to 80 characters." }
            require(amountCents in 1L..1_000_000_000L) { "Amount must be greater than zero." }
            require(cleanNote == null || cleanNote.length <= 240) { "Note must be 240 characters or less." }
            require(incurredAtMillis in 0L..4_102_444_800_000L) { "Date is out of valid range." }

            val docRef = db.collection("users").document(uid).collection("expenses").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "amountCents" to amountCents,
                "category" to category.name,
                "paymentMethod" to paymentMethod.name,
                "note" to cleanNote,
                "incurredAtMillis" to incurredAtMillis,
                "recurring" to recurring,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateExpense(
        userId: String,
        expenseId: String,
        title: String,
        amountCents: Long,
        category: ExpenseCategory,
        paymentMethod: PaymentMethod,
        note: String?,
        incurredAtMillis: Long,
        recurring: Boolean
    ): Result<Unit> {
        val docPath = "users/$userId/expenses/$expenseId"
        return try {
            val uid = requireUserId(userId)
            require(expenseId.isNotBlank()) { "Expense ID must not be blank." }
            val cleanTitle = title.trim()
            val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
            require(cleanTitle.length in 1..80) { "Title must be 1 to 80 characters." }
            require(amountCents in 1L..1_000_000_000L) { "Amount must be greater than zero." }
            require(cleanNote == null || cleanNote.length <= 240) { "Note must be 240 characters or less." }
            require(incurredAtMillis in 0L..4_102_444_800_000L) { "Date is out of valid range." }

            val docRef = db.collection("users").document(uid)
                .collection("expenses").document(expenseId)
            val updates = mapOf(
                "title" to cleanTitle,
                "amountCents" to amountCents,
                "category" to category.name,
                "paymentMethod" to paymentMethod.name,
                "note" to (cleanNote ?: FieldValue.delete()),
                "incurredAtMillis" to incurredAtMillis,
                "recurring" to recurring,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteExpense(userId: String, expenseId: String): Result<Unit> {
        val docPath = "users/$userId/expenses/$expenseId"
        return try {
            val uid = requireUserId(userId)
            require(expenseId.isNotBlank()) { "Expense ID must not be blank." }
            db.collection("users").document(uid)
                .collection("expenses").document(expenseId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
