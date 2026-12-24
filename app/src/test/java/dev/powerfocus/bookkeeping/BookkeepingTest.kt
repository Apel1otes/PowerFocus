package dev.powerfocus.bookkeeping

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BookkeepingTest {
    private lateinit var store: BookkeepingStore
    private lateinit var dbName: String

    @Before
    fun setUp() {
        dbName = "ledger-${UUID.randomUUID().toString().take(8)}.db"
        store = BookkeepingStore(ApplicationProvider.getApplicationContext(), dbName)
    }

    @After
    fun tearDown() {
        store.close()
        ApplicationProvider.getApplicationContext<android.content.Context>().deleteDatabase(dbName)
    }

    @Test
    fun parsesMoneyAndAutoCategorizesAccurately() {
        assertEquals(1850L, MoneyFormat.parseYuanToCents("¥18.50"))
        assertEquals("¥18.50", MoneyFormat.formatYuan(1850L))
        assertEquals("餐饮", BillCsvImporter.autoCategorize("东区第一食堂"))
        assertEquals("交通", BillCsvImporter.autoCategorize("上海地铁"))
        assertEquals("学习", BillCsvImporter.autoCategorize("校园打印店"))
    }

    @Test
    fun csvImportDeduplicatesAndRollsBackAtomically() {
        val sampleCsv = """
            微信支付账单明细
            ----------------------
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态
            2026-12-24 12:15:00,商户消费,东区第一食堂,午饭,支出,¥18.50,零钱,支付成功
            2026-12-24 14:20:00,商户消费,瑞幸咖啡,拿铁,支出,¥9.90,零钱,支付成功
            2026-12-24 15:00:00,退款,瑞幸咖啡,原路退款,收入,¥9.90,零钱,已全额退款
        """.trimIndent()

        val zone = ZoneId.of("Asia/Shanghai")
        val parsed = BillCsvImporter.parseCsv(sampleCsv, zone)
        assertEquals("微信账单", parsed.detectedSource)
        assertEquals(3, parsed.rows.size)

        val batch1 = store.importCsvBatch(parsed.detectedSource, parsed.rows, "acc_wechat")
        assertEquals(3, batch1.importedCount)
        assertEquals(0, batch1.skippedDuplicates)

        // Re-importing the exact same CSV skips all 3 duplicates
        val batch2 = store.importCsvBatch(parsed.detectedSource, parsed.rows, "acc_wechat")
        assertEquals(0, batch2.importedCount)
        assertEquals(3, batch2.skippedDuplicates)

        // Net expense = 18.50 + 9.90 - 9.90 refund = 18.50
        val summary = store.monthlySummary(YearMonth.of(2026, 12), zone)
        assertEquals(1850L, summary.netExpenseCents)
        assertEquals(990L, summary.refundCents)

        // Atomic batch rollback deletes all 3 entries and restores WeChat balance to 0
        val removed = store.rollbackImportBatch(batch1.batchId)
        assertEquals(3, removed)
        assertEquals(0L, store.accounts().first { it.id == "acc_wechat" }.balanceCents)
    }

    @Test
    fun extractsAndConfirmsPaymentDraftAndEnforcesAttachmentCap() {
        val draft = BillCsvImporter.extractPaymentDraft("微信支付付款 ¥26.50 商户：学生活动中心餐厅", "通知监听")
        assertNotNull(draft)
        assertEquals(2650L, draft!!.amountCents)
        assertEquals("餐饮", draft.suggestedCategory)

        store.addPaymentDraft(draft)
        assertEquals(1, store.pendingPaymentDrafts().size)

        val confirmed = store.confirmPaymentDraft(draft.id)
        assertNotNull(confirmed)
        assertEquals(0, store.pendingPaymentDrafts().size)

        val tooManyAttachments = runCatching {
            LedgerEntry(
                type = EntryType.EXPENSE,
                amountCents = 100L,
                category = "日用",
                accountId = "acc_wechat",
                attachmentUris = (1..10).map { "content://photo/$it" }
            )
        }.isFailure
        assertTrue(tooManyAttachments)
    }
}
