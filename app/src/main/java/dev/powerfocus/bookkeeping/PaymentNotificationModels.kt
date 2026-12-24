package dev.powerfocus.bookkeeping

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/**
 * Supported user-selectable notification channels for automatic local bookkeeping.
 * All parsing happens strictly on-device; unrelated notifications are discarded without storage.
 */
enum class PaymentSourceChannel(
    val label: String,
    val packages: Set<String>,
    val defaultAccountId: String
) {
    WECHAT_PAY(
        label = "微信支付",
        packages = setOf("com.tencent.mm"),
        defaultAccountId = "acc_wechat"
    ),
    ALIPAY(
        label = "支付宝",
        packages = setOf("com.eg.android.AlipayGphone"),
        defaultAccountId = "acc_alipay"
    ),
    UNIONPAY(
        label = "云闪付",
        packages = setOf("com.unionpay"),
        defaultAccountId = "acc_bank"
    ),
    BANK_SMS(
        label = "银行与短信通知",
        packages = setOf(
            "com.android.mms",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.icbc",
            "com.chinamworld.main",
            "com.cmbchina.ccd.pluto.cmbActivity",
            "com.android.bankabc"
        ),
        defaultAccountId = "acc_bank"
    );

    companion object {
        fun forPackage(packageName: String): PaymentSourceChannel? =
            entries.firstOrNull { packageName in it.packages }
    }
}

data class PaymentNotificationConfig(
    val enabled: Boolean = false,
    val autoCommitClearTransactions: Boolean = false,
    val enabledSources: Set<PaymentSourceChannel> = setOf(
        PaymentSourceChannel.WECHAT_PAY,
        PaymentSourceChannel.ALIPAY
    )
)

data class IncomingPaymentNotification(
    val packageName: String,
    val title: String,
    val text: String,
    val subText: String = "",
    val postedAtMillis: Long = System.currentTimeMillis(),
    val notificationKey: String = ""
)

data class ParsedPaymentNotification(
    val type: EntryType,
    val amountCents: Long,
    val merchant: String,
    val merchantExplicit: Boolean,
    val suggestedCategory: String,
    val channel: PaymentSourceChannel,
    val accountId: String,
    val occurredAtMillis: Long,
    val dedupHash: String,
    val isClearForAutoCommit: Boolean,
    val sanitizedSummary: String
)

sealed interface NotificationParseOutcome {
    data class Ignored(val reason: String) : NotificationParseOutcome
    data class Parsed(val transaction: ParsedPaymentNotification) : NotificationParseOutcome
}

sealed interface NotificationIngestionResult {
    data object DisabledOrRevoked : NotificationIngestionResult
    data class Ignored(val reason: String) : NotificationIngestionResult
    data object DuplicateSkipped : NotificationIngestionResult
    data class DraftCreated(val draft: PaymentDraft) : NotificationIngestionResult
    data class AutoCommitted(val entry: LedgerEntry) : NotificationIngestionResult
}

object PaymentNotificationPrefs {
    private const val PREF_NAME = "powerfocus_payment_notif"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_AUTO_COMMIT = "auto_commit_clear"
    private const val KEY_SOURCES = "enabled_sources"

    fun load(context: Context): PaymentNotificationConfig {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val rawSources = prefs.getStringSet(KEY_SOURCES, null)
        val sources = if (rawSources == null) {
            setOf(PaymentSourceChannel.WECHAT_PAY, PaymentSourceChannel.ALIPAY)
        } else {
            rawSources.mapNotNull { runCatching { PaymentSourceChannel.valueOf(it) }.getOrNull() }.toSet()
        }
        return PaymentNotificationConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            autoCommitClearTransactions = prefs.getBoolean(KEY_AUTO_COMMIT, false),
            enabledSources = sources
        )
    }

    fun save(context: Context, config: PaymentNotificationConfig) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, config.enabled)
            .putBoolean(KEY_AUTO_COMMIT, config.autoCommitClearTransactions)
            .putStringSet(KEY_SOURCES, config.enabledSources.map { it.name }.toSet())
            .apply()
    }

    /**
     * Checks whether Android Notification Access is actively granted to PowerFocus.
     * Revoking this permission immediately stops reading notifications.
     */
    fun isNotificationAccessGranted(context: Context): Boolean {
        val appContext = context.applicationContext
        val enabledPackages = runCatching {
            NotificationManagerCompat.getEnabledListenerPackages(appContext)
        }.getOrDefault(emptySet())
        if (appContext.packageName in enabledPackages) return true

        val flat = runCatching {
            Settings.Secure.getString(appContext.contentResolver, "enabled_notification_listeners")
        }.getOrNull().orEmpty()
        if (flat.isBlank()) return false
        val target = ComponentName(appContext, PaymentNotificationListenerService::class.java)
        return flat.split(':').any { token ->
            val cn = ComponentName.unflattenFromString(token)
            cn == target || (cn != null && cn.packageName == appContext.packageName)
        }
    }

    fun buildNotificationAccessIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
