package dev.powerfocus.bookkeeping

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

/**
 * Isolated SQLite persistence for PowerFocus Bookkeeping (`powerfocus_ledger.db`).
 * Supports accounts, transactions with up to 9 attachments, monthly budgets, refund matching,
 * deduplicated WeChat/Alipay CSV import batches with full atomic rollback, and payment drafts.
 */
class BookkeepingStore(
    context: Context,
    databaseName: String = DATABASE_NAME
) : SQLiteOpenHelper(context.applicationContext, databaseName, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE ledger_accounts(
                 id TEXT PRIMARY KEY,
                 name TEXT NOT NULL,
                 balance_cents INTEGER NOT NULL DEFAULT 0,
                 archived INTEGER NOT NULL DEFAULT 0,
                 order_index INTEGER NOT NULL DEFAULT 0
               )"""
        )
        db.execSQL(
            """CREATE TABLE ledger_entries(
                 id TEXT PRIMARY KEY,
                 type TEXT NOT NULL,
                 amount_cents INTEGER NOT NULL,
                 category TEXT NOT NULL,
                 account_id TEXT NOT NULL,
                 merchant TEXT NOT NULL DEFAULT '',
                 note TEXT NOT NULL DEFAULT '',
                 occurred_ms INTEGER NOT NULL,
                 import_batch_id TEXT,
                 dedup_hash TEXT,
                 refund_of_entry_id TEXT,
                 attachments_json TEXT NOT NULL DEFAULT '[]'
               )"""
        )
        db.execSQL("CREATE INDEX idx_ledger_entries_time ON ledger_entries(occurred_ms DESC)")
        db.execSQL("CREATE INDEX idx_ledger_entries_dedup ON ledger_entries(dedup_hash)")
        db.execSQL("CREATE INDEX idx_ledger_entries_batch ON ledger_entries(import_batch_id)")

        db.execSQL(
            """CREATE TABLE payment_drafts(
                 id TEXT PRIMARY KEY,
                 source_app TEXT NOT NULL,
                 type TEXT NOT NULL,
                 amount_cents INTEGER NOT NULL,
                 merchant TEXT NOT NULL,
                 suggested_category TEXT NOT NULL,
                 account_id TEXT NOT NULL,
                 occurred_ms INTEGER NOT NULL,
                 raw_text TEXT NOT NULL DEFAULT '',
                 status TEXT NOT NULL DEFAULT 'PENDING',
                 dedup_hash TEXT
               )"""
        )
        db.execSQL("CREATE INDEX idx_payment_drafts_dedup ON payment_drafts(dedup_hash)")
        db.execSQL(
            """CREATE TABLE import_batches(
                 batch_id TEXT PRIMARY KEY,
                 source_label TEXT NOT NULL,
                 imported_count INTEGER NOT NULL,
                 skipped_duplicates INTEGER NOT NULL,
                 created_ms INTEGER NOT NULL,
                 rolled_back INTEGER NOT NULL DEFAULT 0
               )"""
        )
        db.execSQL(
            """CREATE TABLE monthly_budgets(
                 year_month TEXT PRIMARY KEY,
                 budget_cents INTEGER NOT NULL
               )"""
        )

        // Seed ergonomic default accounts for immediate first-day use
        seedAccount(db, "acc_wechat", "微信钱包", 0L, 0)
        seedAccount(db, "acc_alipay", "支付宝", 0L, 1)
        seedAccount(db, "acc_campus", "校园卡", 0L, 2)
        seedAccount(db, "acc_bank", "储蓄卡", 0L, 3)
    }

    private fun seedAccount(db: SQLiteDatabase, id: String, name: String, balance: Long, order: Int) {
        db.insert("ledger_accounts", null, ContentValues().apply {
            put("id", id)
            put("name", name)
            put("balance_cents", balance)
            put("archived", 0)
            put("order_index", order)
        })
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            runCatching { db.execSQL("ALTER TABLE payment_drafts ADD COLUMN dedup_hash TEXT") }
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_payment_drafts_dedup ON payment_drafts(dedup_hash)")
        }
    }

    // --- Accounts -------------------------------------------------------------------------------

    fun accounts(): List<LedgerAccount> = readableDatabase.rawQuery(
        "SELECT id,name,balance_cents,archived,order_index FROM ledger_accounts WHERE archived=0 ORDER BY order_index ASC",
        null
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    LedgerAccount(
                        id = c.getString(0),
                        name = c.getString(1),
                        balanceCents = c.getLong(2),
                        archived = c.getInt(3) != 0,
                        orderIndex = c.getInt(4)
                    )
                )
            }
        }
    }

    fun addAccount(name: String, initialBalanceCents: Long = 0L): LedgerAccount {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "账户名称不能为空" }
        val order = accounts().size
        val acc = LedgerAccount(name = clean, balanceCents = initialBalanceCents, orderIndex = order)
        writableDatabase.insertOrThrow("ledger_accounts", null, ContentValues().apply {
            put("id", acc.id)
            put("name", acc.name)
            put("balance_cents", acc.balanceCents)
            put("archived", 0)
            put("order_index", acc.orderIndex)
        })
        return acc
    }

    // --- Entries & Atomic Balance Updates -------------------------------------------------------

    private fun balanceDelta(type: EntryType, amountCents: Long): Long = when (type) {
        EntryType.EXPENSE -> -amountCents
        EntryType.INCOME, EntryType.REFUND -> +amountCents
        EntryType.TRANSFER -> 0L
    }

    fun addEntry(entry: LedgerEntry): LedgerEntry {
        val db = writableDatabase
        db.beginTransaction()
        try {
            insertEntryInTx(db, entry)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return entry
    }

    private fun insertEntryInTx(db: SQLiteDatabase, entry: LedgerEntry) {
        db.insertOrThrow("ledger_entries", null, ContentValues().apply {
            put("id", entry.id)
            put("type", entry.type.name)
            put("amount_cents", entry.amountCents)
            put("category", entry.category.ifBlank { "其他" })
            put("account_id", entry.accountId)
            put("merchant", entry.merchant.take(80))
            put("note", entry.note.take(240))
            put("occurred_ms", entry.occurredAtMillis)
            put("import_batch_id", entry.importBatchId)
            put("dedup_hash", entry.dedupHash)
            put("refund_of_entry_id", entry.refundOfEntryId)
            put("attachments_json", JSONArray(entry.attachmentUris.take(LedgerEntry.MAX_ATTACHMENTS)).toString())
        })
        val delta = balanceDelta(entry.type, entry.amountCents)
        if (delta != 0L) {
            db.execSQL(
                "UPDATE ledger_accounts SET balance_cents = balance_cents + ? WHERE id = ?",
                arrayOf<Any>(delta, entry.accountId)
            )
        }
    }

    fun deleteEntry(entryId: String): LedgerEntry? {
        val existing = getEntry(entryId) ?: return null
        val db = writableDatabase
        db.beginTransaction()
        try {
            val deleted = db.delete("ledger_entries", "id=?", arrayOf(entryId))
            if (deleted > 0) {
                val reverse = -balanceDelta(existing.type, existing.amountCents)
                if (reverse != 0L) {
                    db.execSQL(
                        "UPDATE ledger_accounts SET balance_cents = balance_cents + ? WHERE id = ?",
                        arrayOf<Any>(reverse, existing.accountId)
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return existing
    }

    fun getEntry(entryId: String): LedgerEntry? {
        val accountMap = accounts().associateBy { it.id }
        return readableDatabase.rawQuery(
            """SELECT id,type,amount_cents,category,account_id,merchant,note,occurred_ms,
                      import_batch_id,dedup_hash,refund_of_entry_id,attachments_json
               FROM ledger_entries WHERE id=?""",
            arrayOf(entryId)
        ).use { c -> if (c.moveToFirst()) readEntry(c, accountMap) else null }
    }

    fun allEntries(limit: Int = 5000): List<LedgerEntry> {
        val accountMap = accounts().associateBy { it.id }
        return readableDatabase.rawQuery(
            """SELECT id,type,amount_cents,category,account_id,merchant,note,occurred_ms,
                      import_batch_id,dedup_hash,refund_of_entry_id,attachments_json
               FROM ledger_entries ORDER BY occurred_ms DESC LIMIT ?""",
            arrayOf(limit.toString())
        ).use { c ->
            buildList { while (c.moveToNext()) add(readEntry(c, accountMap)) }
        }
    }

    fun entriesForMonth(yearMonth: YearMonth, zone: ZoneId = ZoneId.systemDefault()): List<LedgerEntry> {
        val from = yearMonth.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = yearMonth.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val accountMap = accounts().associateBy { it.id }
        return readableDatabase.rawQuery(
            """SELECT id,type,amount_cents,category,account_id,merchant,note,occurred_ms,
                      import_batch_id,dedup_hash,refund_of_entry_id,attachments_json
               FROM ledger_entries WHERE occurred_ms >= ? AND occurred_ms < ?
               ORDER BY occurred_ms DESC""",
            arrayOf(from.toString(), to.toString())
        ).use { c ->
            buildList { while (c.moveToNext()) add(readEntry(c, accountMap)) }
        }
    }

    fun matchRefund(refundEntryId: String, originalExpenseId: String): Boolean {
        val rows = writableDatabase.update(
            "ledger_entries",
            ContentValues().apply { put("refund_of_entry_id", originalExpenseId) },
            "id=? AND type=?",
            arrayOf(refundEntryId, EntryType.REFUND.name)
        )
        return rows > 0
    }

    // --- Deduplicated CSV Batch Import & Rollback -----------------------------------------------

    fun importCsvBatch(
        sourceLabel: String,
        rows: List<ParsedBillRow>,
        accountId: String = "acc_wechat"
    ): ImportBatchRecord {
        val batchId = "batch_" + UUID.randomUUID().toString().take(8)
        val now = System.currentTimeMillis()
        var imported = 0
        var skipped = 0

        val db = writableDatabase
        db.beginTransaction()
        try {
            val seenHashes = mutableSetOf<String>()
            db.rawQuery("SELECT dedup_hash FROM ledger_entries WHERE dedup_hash IS NOT NULL", null).use { c ->
                while (c.moveToNext()) seenHashes += c.getString(0)
            }
            for (row in rows) {
                if (row.dedupHash in seenHashes) {
                    skipped++
                    continue
                }
                seenHashes += row.dedupHash
                insertEntryInTx(
                    db,
                    LedgerEntry(
                        type = row.type,
                        amountCents = row.amountCents,
                        category = row.category,
                        accountId = accountId,
                        merchant = row.merchant,
                        note = row.note,
                        occurredAtMillis = row.occurredAtMillis,
                        importBatchId = batchId,
                        dedupHash = row.dedupHash
                    )
                )
                imported++
            }
            db.insertOrThrow("import_batches", null, ContentValues().apply {
                put("batch_id", batchId)
                put("source_label", sourceLabel)
                put("imported_count", imported)
                put("skipped_duplicates", skipped)
                put("created_ms", now)
                put("rolled_back", 0)
            })
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return ImportBatchRecord(batchId, sourceLabel, imported, skipped, now, rolledBack = false)
    }

    fun recentImportBatches(limit: Int = 10): List<ImportBatchRecord> = readableDatabase.rawQuery(
        """SELECT batch_id,source_label,imported_count,skipped_duplicates,created_ms,rolled_back
           FROM import_batches ORDER BY created_ms DESC LIMIT ?""",
        arrayOf(limit.toString())
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    ImportBatchRecord(
                        batchId = c.getString(0),
                        sourceLabel = c.getString(1),
                        importedCount = c.getInt(2),
                        skippedDuplicates = c.getInt(3),
                        createdAtMillis = c.getLong(4),
                        rolledBack = c.getInt(5) != 0
                    )
                )
            }
        }
    }

    /** Atomically removes all entries imported in [batchId] and reverses their account balances. */
    fun rollbackImportBatch(batchId: String): Int {
        val db = writableDatabase
        var removed = 0
        db.beginTransaction()
        try {
            val targets = mutableListOf<Triple<String, EntryType, Long>>()
            db.rawQuery(
                "SELECT account_id,type,amount_cents FROM ledger_entries WHERE import_batch_id=?",
                arrayOf(batchId)
            ).use { c ->
                while (c.moveToNext()) {
                    val acc = c.getString(0)
                    val type = runCatching { EntryType.valueOf(c.getString(1)) }.getOrDefault(EntryType.EXPENSE)
                    val amt = c.getLong(2)
                    targets += Triple(acc, type, amt)
                }
            }
            removed = db.delete("ledger_entries", "import_batch_id=?", arrayOf(batchId))
            targets.forEach { (accId, type, amt) ->
                val reverse = -balanceDelta(type, amt)
                if (reverse != 0L) {
                    db.execSQL(
                        "UPDATE ledger_accounts SET balance_cents = balance_cents + ? WHERE id = ?",
                        arrayOf<Any>(reverse, accId)
                    )
                }
            }
            db.update(
                "import_batches",
                ContentValues().apply { put("rolled_back", 1) },
                "batch_id=?",
                arrayOf(batchId)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return removed
    }

    // --- Payment Draft Queue (Notification / OCR Review) ----------------------------------------

    fun addPaymentDraft(draft: PaymentDraft): PaymentDraft {
        writableDatabase.insertOrThrow("payment_drafts", null, ContentValues().apply {
            put("id", draft.id)
            put("source_app", draft.sourceApp)
            put("type", draft.type.name)
            put("amount_cents", draft.amountCents)
            put("merchant", draft.merchant)
            put("suggested_category", draft.suggestedCategory)
            put("account_id", draft.accountId)
            put("occurred_ms", draft.occurredAtMillis)
            put("raw_text", draft.rawText)
            put("status", PaymentDraftStatus.PENDING.name)
            put("dedup_hash", draft.dedupHash)
        })
        return draft
    }

    /**
     * Checks both payment_drafts (pending/confirmed/ignored) and ledger_entries so repeated
     * notification pushes or updates within a 3-minute window never create duplicate records.
     */
    fun hasPaymentNotificationDuplicate(
        dedupHash: String,
        type: EntryType,
        amountCents: Long,
        merchant: String,
        occurredAtMillis: Long,
        windowMillis: Long = 180_000L
    ): Boolean {
        val db = readableDatabase
        db.rawQuery("SELECT 1 FROM payment_drafts WHERE dedup_hash=? LIMIT 1", arrayOf(dedupHash))
            .use { if (it.moveToFirst()) return true }
        db.rawQuery("SELECT 1 FROM ledger_entries WHERE dedup_hash=? LIMIT 1", arrayOf(dedupHash))
            .use { if (it.moveToFirst()) return true }

        val from = occurredAtMillis - windowMillis
        val to = occurredAtMillis + windowMillis
        val normMerchant = merchant.trim().lowercase()
        db.rawQuery(
            """SELECT 1 FROM payment_drafts
               WHERE type=? AND amount_cents=? AND LOWER(TRIM(merchant))=?
                 AND occurred_ms BETWEEN ? AND ? LIMIT 1""",
            arrayOf(type.name, amountCents.toString(), normMerchant, from.toString(), to.toString())
        ).use { if (it.moveToFirst()) return true }

        db.rawQuery(
            """SELECT 1 FROM ledger_entries
               WHERE type=? AND amount_cents=? AND LOWER(TRIM(merchant))=?
                 AND occurred_ms BETWEEN ? AND ? LIMIT 1""",
            arrayOf(type.name, amountCents.toString(), normMerchant, from.toString(), to.toString())
        ).use { if (it.moveToFirst()) return true }

        return false
    }

    fun updatePaymentDraft(draft: PaymentDraft): Boolean {
        val rows = writableDatabase.update(
            "payment_drafts",
            ContentValues().apply {
                put("type", draft.type.name)
                put("amount_cents", draft.amountCents)
                put("merchant", draft.merchant.trim().take(80))
                put("suggested_category", draft.suggestedCategory.ifBlank { "其他" })
                put("account_id", draft.accountId)
                put("occurred_ms", draft.occurredAtMillis)
            },
            "id=? AND status=?",
            arrayOf(draft.id, PaymentDraftStatus.PENDING.name)
        )
        return rows > 0
    }

    fun pendingPaymentDrafts(): List<PaymentDraft> = readableDatabase.rawQuery(
        """SELECT id,source_app,type,amount_cents,merchant,suggested_category,account_id,occurred_ms,raw_text,status,dedup_hash
           FROM payment_drafts WHERE status=? ORDER BY occurred_ms DESC""",
        arrayOf(PaymentDraftStatus.PENDING.name)
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    PaymentDraft(
                        id = c.getString(0),
                        sourceApp = c.getString(1),
                        type = runCatching { EntryType.valueOf(c.getString(2)) }.getOrDefault(EntryType.EXPENSE),
                        amountCents = c.getLong(3),
                        merchant = c.getString(4),
                        suggestedCategory = c.getString(5),
                        accountId = c.getString(6),
                        occurredAtMillis = c.getLong(7),
                        rawText = c.getString(8),
                        status = PaymentDraftStatus.PENDING,
                        dedupHash = if (c.isNull(10)) null else c.getString(10)
                    )
                )
            }
        }
    }

    fun confirmPaymentDraft(
        draftId: String,
        categoryOverride: String? = null,
        accountIdOverride: String? = null
    ): LedgerEntry? {
        val draft = pendingPaymentDrafts().firstOrNull { it.id == draftId } ?: return null
        val entry = LedgerEntry(
            type = draft.type,
            amountCents = draft.amountCents,
            category = categoryOverride?.takeIf { it.isNotBlank() } ?: draft.suggestedCategory,
            accountId = accountIdOverride?.takeIf { it.isNotBlank() } ?: draft.accountId,
            merchant = draft.merchant,
            note = "来自 ${draft.sourceApp}",
            occurredAtMillis = draft.occurredAtMillis,
            dedupHash = draft.dedupHash
        )
        val db = writableDatabase
        db.beginTransaction()
        try {
            insertEntryInTx(db, entry)
            db.update(
                "payment_drafts",
                ContentValues().apply { put("status", PaymentDraftStatus.CONFIRMED.name) },
                "id=?",
                arrayOf(draftId)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return entry
    }

    fun ignorePaymentDraft(draftId: String) {
        writableDatabase.update(
            "payment_drafts",
            ContentValues().apply { put("status", PaymentDraftStatus.IGNORED.name) },
            "id=?",
            arrayOf(draftId)
        )
    }

    // --- Budgets & Monthly Reports --------------------------------------------------------------

    fun setMonthlyBudget(yearMonth: YearMonth, budgetCents: Long) {
        writableDatabase.insertWithOnConflict(
            "monthly_budgets",
            null,
            ContentValues().apply {
                put("year_month", yearMonth.toString())
                put("budget_cents", budgetCents.coerceAtLeast(0L))
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun getMonthlyBudget(yearMonth: YearMonth): Long = readableDatabase.rawQuery(
        "SELECT budget_cents FROM monthly_budgets WHERE year_month=?",
        arrayOf(yearMonth.toString())
    ).use { c -> if (c.moveToFirst()) c.getLong(0) else DEFAULT_MONTHLY_BUDGET_CENTS }

    fun monthlySummary(yearMonth: YearMonth, zone: ZoneId = ZoneId.systemDefault()): MonthlyBudgetSummary {
        val entries = entriesForMonth(yearMonth, zone)
        var expense = 0L
        var income = 0L
        var refund = 0L
        val catSum = linkedMapOf<String, Pair<Long, Int>>()

        entries.forEach { e ->
            when (e.type) {
                EntryType.EXPENSE -> {
                    expense += e.amountCents
                    val prev = catSum[e.category] ?: (0L to 0)
                    catSum[e.category] = (prev.first + e.amountCents) to (prev.second + 1)
                }
                EntryType.INCOME -> income += e.amountCents
                EntryType.REFUND -> refund += e.amountCents
                EntryType.TRANSFER -> Unit
            }
        }
        val denom = expense.coerceAtLeast(1L).toFloat()
        val breakdown = catSum.entries
            .map { (cat, pair) ->
                CategoryTotal(
                    category = cat,
                    amountCents = pair.first,
                    ratio = (pair.first.toFloat() / denom).coerceIn(0f, 1f),
                    count = pair.second
                )
            }
            .sortedByDescending { it.amountCents }

        return MonthlyBudgetSummary(
            yearMonth = yearMonth.toString(),
            budgetCents = getMonthlyBudget(yearMonth),
            expenseCents = expense,
            incomeCents = income,
            refundCents = refund,
            categoryBreakdown = breakdown
        )
    }

    // --- Helpers --------------------------------------------------------------------------------

    private fun readEntry(c: android.database.Cursor, accounts: Map<String, LedgerAccount>): LedgerEntry {
        val accId = c.getString(4)
        val rawAtt = c.getString(11)
        val attachments = runCatching {
            val arr = JSONArray(rawAtt)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.getOrDefault(emptyList())
        return LedgerEntry(
            id = c.getString(0),
            type = runCatching { EntryType.valueOf(c.getString(1)) }.getOrDefault(EntryType.EXPENSE),
            amountCents = c.getLong(2),
            category = c.getString(3),
            accountId = accId,
            accountName = accounts[accId]?.name ?: accId,
            merchant = c.getString(5).orEmpty(),
            note = c.getString(6).orEmpty(),
            occurredAtMillis = c.getLong(7),
            importBatchId = if (c.isNull(8)) null else c.getString(8),
            dedupHash = if (c.isNull(9)) null else c.getString(9),
            refundOfEntryId = if (c.isNull(10)) null else c.getString(10),
            attachmentUris = attachments
        )
    }

    companion object {
        const val DATABASE_NAME = "powerfocus_ledger.db"
        const val VERSION = 2
        const val DEFAULT_MONTHLY_BUDGET_CENTS = 200_000L // ¥2,000.00 default student/personal monthly budget

        @Volatile
        private var instance: BookkeepingStore? = null

        fun get(context: Context): BookkeepingStore = instance ?: synchronized(this) {
            instance ?: BookkeepingStore(context.applicationContext).also { instance = it }
        }
    }
}
