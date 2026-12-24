package dev.powerfocus.bookkeeping

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.powerfulcalendar.ui.v2.PowerCalTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class PaymentNotificationAutoBookkeepingTest {
    @get:Rule val ui = createComposeRule()
    private lateinit var store: BookkeepingStore

    @Before
    fun setUp() {
        val ctx = RuntimeEnvironment.getApplication()
        store = BookkeepingStore(ctx, "test_pay_notif_${System.nanoTime()}.db")
    }

    @After
    fun tearDown() {
        store.close()
    }

    @Test
    fun duplicatePaymentNotificationCreatesOnlyOneDraftAndSurvivesConfirmWithoutDuplicating() {
        val cfg = PaymentNotificationConfig(
            enabled = true,
            autoCommitClearTransactions = false,
            enabledSources = setOf(PaymentSourceChannel.WECHAT_PAY, PaymentSourceChannel.ALIPAY)
        )
        val t0 = 1_760_000_000_000L
        val notif1 = IncomingPaymentNotification(
            packageName = "com.tencent.mm",
            title = "微信支付",
            text = "付款给 瑞幸咖啡 ¥18.50，付款成功",
            postedAtMillis = t0,
            notificationKey = "0|com.tencent.mm|101"
        )
        // Updated push for the exact same transaction 35 seconds later
        val notifUpdate = notif1.copy(postedAtMillis = t0 + 35_000L)

        val first = PaymentNotificationProcessor.process(store, cfg, permissionGranted = true, notif1)
        val second = PaymentNotificationProcessor.process(store, cfg, permissionGranted = true, notifUpdate)

        assertTrue(first is NotificationIngestionResult.DraftCreated)
        assertTrue(second is NotificationIngestionResult.DuplicateSkipped)
        val drafts = store.pendingPaymentDrafts()
        assertEquals(1, drafts.size)
        assertEquals(1850L, drafts.single().amountCents)
        assertEquals("瑞幸咖啡", drafts.single().merchant)
        assertEquals(EntryType.EXPENSE, drafts.single().type)

        // Confirm draft and re-deliver same notification -> still deduplicated against ledger_entries!
        val confirmed = store.confirmPaymentDraft(drafts.single().id)
        assertNotNull(confirmed)
        val third = PaymentNotificationProcessor.process(store, cfg, permissionGranted = true, notif1.copy(postedAtMillis = t0 + 50_000L))
        assertTrue(third is NotificationIngestionResult.DuplicateSkipped)
        assertEquals(0, store.pendingPaymentDrafts().size)
    }

    @Test
    fun autoCommitClearTransactionsStillDeduplicatesAndMarksRefundSeparately() {
        val cfg = PaymentNotificationConfig(
            enabled = true,
            autoCommitClearTransactions = true,
            enabledSources = setOf(PaymentSourceChannel.ALIPAY, PaymentSourceChannel.WECHAT_PAY)
        )
        val now = System.currentTimeMillis()
        val alipayExpense = IncomingPaymentNotification(
            packageName = "com.eg.android.AlipayGphone",
            title = "支付宝",
            text = "在 东区第一食堂 消费 ¥24.50，支付成功",
            postedAtMillis = now
        )
        val r1 = PaymentNotificationProcessor.process(store, cfg, permissionGranted = true, alipayExpense)
        val r2 = PaymentNotificationProcessor.process(store, cfg, permissionGranted = true, alipayExpense.copy(postedAtMillis = now + 20_000L))
        assertTrue(r1 is NotificationIngestionResult.AutoCommitted)
        assertTrue(r2 is NotificationIngestionResult.DuplicateSkipped)

        val refundNotif = IncomingPaymentNotification(
            packageName = "com.tencent.mm",
            title = "微信支付",
            text = "来自 美团外卖 的退款 ¥22.00 已退回零钱，退款到账",
            postedAtMillis = now + 5_000L
        )
        val refundResult = PaymentNotificationProcessor.process(store, cfg, permissionGranted = true, refundNotif)
        assertTrue(refundResult is NotificationIngestionResult.AutoCommitted)
        val refundEntry = (refundResult as NotificationIngestionResult.AutoCommitted).entry
        assertEquals(EntryType.REFUND, refundEntry.type)
        assertEquals(2200L, refundEntry.amountCents)

        val summary = store.monthlySummary(YearMonth.now())
        assertEquals(2450L, summary.expenseCents)
        assertEquals(2200L, summary.refundCents)
        assertEquals(250L, summary.netExpenseCents)
    }

    @Test
    fun revokingPermissionStopsReadingWhileManualBookkeepingRemainsFullyOperational() {
        val cfg = PaymentNotificationConfig(
            enabled = true,
            autoCommitClearTransactions = true,
            enabledSources = setOf(PaymentSourceChannel.WECHAT_PAY)
        )
        val notif = IncomingPaymentNotification(
            packageName = "com.tencent.mm",
            title = "微信支付",
            text = "付款给 校园超市 ¥12.00，付款成功",
            postedAtMillis = System.currentTimeMillis()
        )

        val blocked = PaymentNotificationProcessor.process(store, cfg, permissionGranted = false, notif)
        assertTrue(blocked is NotificationIngestionResult.DisabledOrRevoked)
        assertTrue(store.pendingPaymentDrafts().isEmpty())
        assertTrue(store.entriesForMonth(YearMonth.now()).isEmpty())

        // Manual bookkeeping works unaffected
        val manual = store.addEntry(
            LedgerEntry(
                type = EntryType.EXPENSE,
                amountCents = 1500L,
                category = "餐饮",
                accountId = "acc_campus",
                merchant = "手动记账食堂"
            )
        )
        assertNotNull(store.getEntry(manual.id))
        assertEquals(-1500L, store.accounts().first { it.id == "acc_campus" }.balanceCents)
    }

    @Test
    fun ignoresOtpMarketingChatAndAmbiguousNotificationsWithoutStoringAnyText() {
        val cfg = PaymentNotificationConfig(
            enabled = true,
            autoCommitClearTransactions = false,
            enabledSources = PaymentSourceChannel.entries.toSet()
        )
        val noisy = listOf(
            IncomingPaymentNotification("com.android.mms", "短信", "【支付宝】验证码 482910，您正在登录账户，请勿泄露"),
            IncomingPaymentNotification("com.eg.android.AlipayGphone", "支付宝", "限时特惠！满100减20元优惠券点击领取"),
            IncomingPaymentNotification("com.tencent.mm", "张三", "张三: 明天借我50元吃火锅"),
            IncomingPaymentNotification("com.eg.android.AlipayGphone", "支付宝", "你的账单金额 ¥35.00"), // direction ambiguous
            IncomingPaymentNotification("com.eg.android.AlipayGphone", "支付宝", "消费成功，原价 ¥50.00，实付 ¥38.00") // multiple amounts
        )

        noisy.forEach { n ->
            val res = PaymentNotificationProcessor.process(store, cfg, permissionGranted = true, n)
            assertTrue("Should ignore noisy/ambiguous notification: ${n.text}", res is NotificationIngestionResult.Ignored)
        }
        assertTrue(store.pendingPaymentDrafts().isEmpty())
        assertTrue(store.entriesForMonth(YearMonth.now()).isEmpty())
    }

    @Test
    fun pendingDraftCanBeEditedBeforeConfirming() {
        val cfg = PaymentNotificationConfig(enabled = true, autoCommitClearTransactions = false)
        val notif = IncomingPaymentNotification(
            packageName = "com.tencent.mm",
            title = "微信支付",
            text = "付款给 校园打印店 ¥10.00，付款成功",
            postedAtMillis = System.currentTimeMillis()
        )
        val res = PaymentNotificationProcessor.process(store, cfg, permissionGranted = true, notif)
            as NotificationIngestionResult.DraftCreated

        val edited = res.draft.copy(
            amountCents = 1250L,
            merchant = "图书馆打印室",
            suggestedCategory = "学习"
        )
        assertTrue(store.updatePaymentDraft(edited))
        val entry = store.confirmPaymentDraft(edited.id)
        assertNotNull(entry)
        assertEquals(1250L, entry!!.amountCents)
        assertEquals("图书馆打印室", entry.merchant)
        assertEquals("学习", entry.category)
    }

    @Test
    fun bookkeepingSettingsDialogExposesNotificationToggleSourcesAndAutoCommit() {
        ui.setContent {
            PowerCalTheme {
                BookkeepingScreen(
                    store = store,
                    onShowUndoNotice = { _, _ -> }
                )
            }
        }
        ui.waitForIdle()
        ui.onNodeWithContentDescription("记账设置").assertIsDisplayed().performClick()
        ui.waitForIdle()
        ui.onNodeWithText("记账设置 · 从支付通知记账").assertIsDisplayed()
        ui.onNodeWithText("从支付通知记账").assertIsDisplayed()
        ui.onNodeWithText("微信支付").assertIsDisplayed()
        ui.onAllNodesWithText("支付宝").onLast().assertIsDisplayed()
        ui.onNodeWithText("明确交易自动入账").assertExists()
    }
}
