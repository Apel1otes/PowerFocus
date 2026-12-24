package dev.powerfocus.bookkeeping

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.powerfocus.widget.WidgetRefresher

/**
 * Pure coordinator separating notification ingestion from Android Service lifecycle so
 * deduplication, permission gating, refund tagging, and auto-commit are 100% unit-testable.
 */
object PaymentNotificationProcessor {
    fun process(
        store: BookkeepingStore,
        config: PaymentNotificationConfig,
        permissionGranted: Boolean,
        incoming: IncomingPaymentNotification
    ): NotificationIngestionResult {
        if (!config.enabled || !permissionGranted) {
            return NotificationIngestionResult.DisabledOrRevoked
        }
        val parsed = when (val outcome = PaymentNotificationParser.parse(incoming, config)) {
            is NotificationParseOutcome.Ignored -> return NotificationIngestionResult.Ignored(outcome.reason)
            is NotificationParseOutcome.Parsed -> outcome.transaction
        }

        // Deduplicate across both pending/confirmed drafts and committed ledger entries
        if (store.hasPaymentNotificationDuplicate(
                dedupHash = parsed.dedupHash,
                type = parsed.type,
                amountCents = parsed.amountCents,
                merchant = parsed.merchant,
                occurredAtMillis = parsed.occurredAtMillis
            )
        ) {
            return NotificationIngestionResult.DuplicateSkipped
        }

        if (config.autoCommitClearTransactions && parsed.isClearForAutoCommit) {
            val entry = LedgerEntry(
                type = parsed.type,
                amountCents = parsed.amountCents,
                category = parsed.suggestedCategory,
                accountId = parsed.accountId,
                merchant = parsed.merchant,
                note = "自动记账 · ${parsed.channel.label}",
                occurredAtMillis = parsed.occurredAtMillis,
                dedupHash = parsed.dedupHash
            )
            store.addEntry(entry)
            return NotificationIngestionResult.AutoCommitted(entry)
        }

        val draft = PaymentDraft(
            sourceApp = parsed.channel.label,
            type = parsed.type,
            amountCents = parsed.amountCents,
            merchant = parsed.merchant,
            suggestedCategory = parsed.suggestedCategory,
            accountId = parsed.accountId,
            occurredAtMillis = parsed.occurredAtMillis,
            rawText = parsed.sanitizedSummary,
            status = PaymentDraftStatus.PENDING,
            dedupHash = parsed.dedupHash
        )
        store.addPaymentDraft(draft)
        return NotificationIngestionResult.DraftCreated(draft)
    }
}

/**
 * Android [NotificationListenerService] reading user-selected payment notifications strictly
 * locally. Stops immediately when user disables the switch or revokes Android Notification Access.
 * Never persists unrelated notification content.
 */
class PaymentNotificationListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val statusBar = sbn ?: return
        val pkg = statusBar.packageName ?: return
        if (pkg == packageName) return

        val config = PaymentNotificationPrefs.load(this)
        val granted = PaymentNotificationPrefs.isNotificationAccessGranted(this)
        if (!config.enabled || !granted) return

        // Early source filter before touching extras
        val channel = PaymentSourceChannel.forPackage(pkg) ?: return
        if (channel !in config.enabledSources) return

        val extras = statusBar.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val text = bigText.ifBlank {
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        }
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()

        val incoming = IncomingPaymentNotification(
            packageName = pkg,
            title = title,
            text = text,
            subText = subText,
            postedAtMillis = statusBar.postTime.takeIf { it > 0L } ?: System.currentTimeMillis(),
            notificationKey = statusBar.key.orEmpty()
        )
        val store = BookkeepingStore.get(applicationContext)
        val result = runCatching {
            PaymentNotificationProcessor.process(store, config, granted, incoming)
        }.getOrNull()

        if (result is NotificationIngestionResult.AutoCommitted || result is NotificationIngestionResult.DraftCreated) {
            WidgetRefresher.refreshAllDebounced(applicationContext)
        }
    }
}
