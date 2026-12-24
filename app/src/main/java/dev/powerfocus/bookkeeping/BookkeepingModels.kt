package dev.powerfocus.bookkeeping

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

/**
 * Clean-room local-first Bookkeeping domain models for PowerFocus (GPL-2.0).
 * All monetary amounts are stored as exact integer cents (Long) to avoid floating-point drift.
 */
enum class EntryType(val label: String) {
    EXPENSE("支出"),
    INCOME("收入"),
    REFUND("退款"),
    TRANSFER("转账")
}

enum class PaymentDraftStatus { PENDING, CONFIRMED, IGNORED }

data class LedgerAccount(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val balanceCents: Long = 0L,
    val archived: Boolean = false,
    val orderIndex: Int = 0
)

data class LedgerEntry(
    val id: String = UUID.randomUUID().toString(),
    val type: EntryType,
    val amountCents: Long,
    val category: String,
    val accountId: String,
    val accountName: String = "",
    val merchant: String = "",
    val note: String = "",
    val occurredAtMillis: Long = System.currentTimeMillis(),
    val importBatchId: String? = null,
    val dedupHash: String? = null,
    val refundOfEntryId: String? = null,
    /** Up to 9 local image/video attachment URIs per entry. */
    val attachmentUris: List<String> = emptyList()
) {
    init {
        require(amountCents > 0L) { "金额必须大于 0" }
        require(attachmentUris.size <= MAX_ATTACHMENTS) { "每笔流水最多支持 $MAX_ATTACHMENTS 个附件" }
    }

    companion object {
        const val MAX_ATTACHMENTS = 9
    }
}

data class PaymentDraft(
    val id: String = UUID.randomUUID().toString(),
    val sourceApp: String,
    val type: EntryType = EntryType.EXPENSE,
    val amountCents: Long,
    val merchant: String,
    val suggestedCategory: String,
    val accountId: String,
    val occurredAtMillis: Long = System.currentTimeMillis(),
    val rawText: String = "",
    val status: PaymentDraftStatus = PaymentDraftStatus.PENDING,
    val dedupHash: String? = null
)

data class ImportBatchRecord(
    val batchId: String,
    val sourceLabel: String,
    val importedCount: Int,
    val skippedDuplicates: Int,
    val createdAtMillis: Long,
    val rolledBack: Boolean = false
)

data class CategoryTotal(
    val category: String,
    val amountCents: Long,
    val ratio: Float,
    val count: Int
)

data class MonthlyBudgetSummary(
    val yearMonth: String,
    val budgetCents: Long,
    val expenseCents: Long,
    val incomeCents: Long,
    val refundCents: Long,
    val categoryBreakdown: List<CategoryTotal>
) {
    val netExpenseCents: Long get() = (expenseCents - refundCents).coerceAtLeast(0L)
    val balanceCents: Long get() = incomeCents - netExpenseCents
    val budgetUsageRatio: Float
        get() = if (budgetCents <= 0L) 0f
        else (netExpenseCents.toFloat() / budgetCents.toFloat()).coerceAtLeast(0f)
}

object MoneyFormat {
    val EXPENSE_CATEGORIES = listOf("餐饮", "交通", "学习", "日用", "娱乐", "服饰", "医疗", "住房", "其他")
    val INCOME_CATEGORIES = listOf("生活费", "奖学金", "兼职", "工资", "红包", "退款", "其他")

    fun formatYuan(cents: Long, showSign: Boolean = false): String {
        val sign = when {
            cents < 0L -> "-"
            showSign && cents > 0L -> "+"
            else -> ""
        }
        val abs = kotlin.math.abs(cents)
        val yuan = abs / 100L
        val fen = abs % 100L
        return "%s¥%d.%02d".format(sign, yuan, fen)
    }

    fun parseYuanToCents(raw: String): Long? {
        val cleaned = raw.trim()
            .replace("¥", "")
            .replace("￥", "")
            .replace(",", "")
            .replace("元", "")
            .trim()
        if (cleaned.isEmpty()) return null
        return runCatching {
            val bd = BigDecimal(cleaned).abs().setScale(2, RoundingMode.HALF_UP)
            val cents = bd.movePointRight(2).longValueExact()
            cents.takeIf { it > 0L }
        }.getOrNull()
    }
}
