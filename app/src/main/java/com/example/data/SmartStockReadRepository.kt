package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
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

class SmartStockReadRepository(
    val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    suspend fun ensureShopInitialized(
        shopId: String,
        displayName: String,
        email: String
    ): Result<Unit> {
        val path = "shops/$shopId"
        return try {
            val uid = requireUserId()
            val shopRef = db.collection("shops").document(shopId)
            val snap = shopRef.get().await()
            if (!snap.exists() && shopId == uid) {
                val cleanName = displayName.ifBlank { "My SmartStock Shop" }.take(80)
                val shopPayload = mapOf(
                    "ownerId" to uid,
                    "name" to "$cleanName's Shop".take(100),
                    "defaultCurrency" to "AFN",
                    "usdToAfnRate" to 70.0,
                    "lowStockDefaultThreshold" to 10L,
                    "memberUids" to listOf(uid),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val staffRef = shopRef.collection("staff").document(uid)
                val staffPayload = mapOf(
                    "ownerId" to uid,
                    "memberUids" to listOf(uid),
                    "userUid" to uid,
                    "name" to displayName.ifBlank { "Owner" }.take(100),
                    "email" to email.ifBlank { "owner@smartstock.app" }.take(150),
                    "role" to UserRole.SUPER_ADMIN.name,
                    "permissions" to AppPermission.defaultForRole(UserRole.SUPER_ADMIN).map { it.name },
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                db.runBatch { batch ->
                    batch.set(shopRef, shopPayload)
                    batch.set(staffRef, staffPayload)
                }.await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeShop(shopId: String): Flow<Shop?> = flow {
        val uid = requireUserId()
        val path = "shops/$shopId"
        emitAll(
            db.collection("shops").document(shopId)
                .snapshots()
                .map { snap -> snap.toObject(Shop::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error -> logFlowError(error, OperationType.GET, path, uid); throw error }
        )
    }

    fun observeProducts(shopId: String): Flow<List<Product>> =
        observeShopSubcollection(shopId, "products", Product::class.java)

    fun observeSuppliers(shopId: String): Flow<List<Supplier>> =
        observeShopSubcollection(shopId, "suppliers", Supplier::class.java)

    fun observeCustomers(shopId: String): Flow<List<Customer>> =
        observeShopSubcollection(shopId, "customers", Customer::class.java)

    fun observeStockEntries(shopId: String): Flow<List<StockEntry>> =
        observeShopSubcollection(shopId, "stock_entries", StockEntry::class.java)

    fun observeSales(shopId: String): Flow<List<Sale>> =
        observeShopSubcollection(shopId, "sales", Sale::class.java)

    fun observeLedgerEntries(shopId: String): Flow<List<LedgerEntry>> =
        observeShopSubcollection(shopId, "ledger_entries", LedgerEntry::class.java)

    fun observeStockMovements(shopId: String): Flow<List<StockMovement>> =
        observeShopSubcollection(shopId, "stock_movements", StockMovement::class.java)

    fun observeExpenses(shopId: String): Flow<List<Expense>> =
        observeShopSubcollection(shopId, "expenses", Expense::class.java)

    fun observeStaff(shopId: String): Flow<List<StaffMember>> =
        observeShopSubcollection(shopId, "staff", StaffMember::class.java)

    fun observeAuditLogs(shopId: String): Flow<List<AuditLog>> =
        observeShopSubcollection(shopId, "audit_logs", AuditLog::class.java)

    private fun <T> observeShopSubcollection(
        shopId: String,
        subcollection: String,
        clazz: Class<T>
    ): Flow<List<T>> = flow {
        val uid = requireUserId()
        val path = "shops/$shopId/$subcollection"
        emitAll(
            db.collection("shops").document(shopId)
                .collection(subcollection)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    private fun logFlowError(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }
}
