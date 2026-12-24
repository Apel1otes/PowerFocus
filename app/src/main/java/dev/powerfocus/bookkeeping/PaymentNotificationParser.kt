package dev.powerfocus.bookkeeping

import java.security.MessageDigest

/**
 * Pure local parser for Android payment notifications (WeChat Pay, Alipay, UnionPay, Bank/SMS).
 *
 * Strict privacy & safety guarantees:
 * 1. Ignores OTPs, verification codes, marketing promos, bill digests, and normal chat messages.
 * 2. Never guesses when amount or direction (expense / income / refund) is unclear.
 * 3. Marks refunds distinctly as [EntryType.REFUND].
 * 4. Produces deterministic transaction fingerprints to suppress duplicate pushes / updates.
 */
object PaymentNotificationParser {

    private val OTP_KEYWORDS = listOf(
        "验证码", "校验码", "动态码", "安全码", "短信码", "授权码", "登录确认", "动态密码", "otp", "verification code"
    )

    private val MARKETING_KEYWORDS = listOf(
        "满减", "立减券", "优惠券", "代金券", "红包雨", "抽奖", "广告", "推广", "限时特惠",
        "限时抢", "积分到期", "点击领取", "邀请好友", "免费领", "立领", "周报", "月度账单",
        "账单已出", "账单已生成", "理财", "基金推荐", "借款额度", "花呗提额", "白条提额",
        "签到领", "活动通知", "会员到期", "续费提醒"
    )

    private val WECHAT_PAYMENT_TITLES = listOf(
        "微信支付", "微信收款助手", "服务通知", "零钱通", "赞赏码", "微信收款商业版"
    )

    private val WECHAT_PAYMENT_SIGNALS = listOf(
        "微信支付", "付款成功", "支付成功", "已支付", "收款到账", "微信收款", "退款到账",
        "退款成功", "已退回", "扣款成功", "零钱支付", "付款给", "向你付款"
    )

    private val REFUND_SIGNALS = listOf(
        "退款到账", "退款成功", "已退款", "原路退回", "退回至", "退款提醒", "退款通知", "退款"
    )

    private val INCOME_SIGNALS = listOf(
        "收款到账", "收款成功", "向你付款", "收钱码到账", "微信收款", "支付宝到账",
        "到账", "转入", "收款", "收入", "入账"
    )

    private val EXPENSE_SIGNALS = listOf(
        "支付成功", "付款成功", "扣款成功", "交易成功", "消费成功", "已支付", "已扣款",
        "付款给", "消费", "支出", "付款", "扣款", "支付了", "成功支付", "实付"
    )

    // Currency-qualified transaction amount patterns (never match bare 4-6 digit OTPs or card suffixes)
    private val AMOUNT_PATTERNS = listOf(
        Regex("(?:[¥￥]|RMB|CNY)\\s*([0-9]+(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)"),
        Regex("(?:支付|付款|消费|支出|扣款|收款|到账|转入|退款|退回|金额|实付)[：:\\s]*(?:人民币|RMB|[¥￥])?\\s*([0-9]+(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)\\s*元?"),
        Regex("([0-9]+(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)\\s*元")
    )

    private val MERCHANT_PATTERNS = listOf(
        Regex("(?:收款方|商户|商家|交易对方|对方账户)[：:\\s]*([^，,。；;\\n¥￥()（）]{2,26})"),
        Regex("(?:付款给|支付给|向)\\s*([^，,。；;\\n¥￥0-9]{2,24})"),
        Regex("(?:在)\\s*([^，,。；;\\n¥￥0-9]{2,24}?)(?:消费|支付|付款|刷卡)"),
        Regex("(?:来自)\\s*([^，,。；;\\n¥￥0-9]{2,24}?)(?:的?退款|的?转账|的?收款|付款|$)")
    )

    fun parse(
        notification: IncomingPaymentNotification,
        config: PaymentNotificationConfig
    ): NotificationParseOutcome {
        if (!config.enabled) {
            return NotificationParseOutcome.Ignored("支付通知记账未开启")
        }
        val channel = PaymentSourceChannel.forPackage(notification.packageName)
            ?: return NotificationParseOutcome.Ignored("非选定支付来源")
        if (channel !in config.enabledSources) {
            return NotificationParseOutcome.Ignored("用户未勾选该来源：${channel.label}")
        }

        val title = notification.title.trim()
        val text = notification.text.trim()
        val subText = notification.subText.trim()
        val combined = listOf(title, text, subText).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (combined.isBlank()) {
            return NotificationParseOutcome.Ignored("空通知")
        }
        val lower = combined.lowercase()

        // 1. Always ignore verification codes / OTPs
        if (OTP_KEYWORDS.any { lower.contains(it) }) {
            return NotificationParseOutcome.Ignored("验证码/安全通知已忽略")
        }

        // 2. Always ignore marketing, promos, and periodic summaries
        if (MARKETING_KEYWORDS.any { lower.contains(it) }) {
            return NotificationParseOutcome.Ignored("营销或非交易通知已忽略")
        }

        // 3. For WeChat, ignore ordinary chat messages from friends unless clearly a payment service notice
        if (channel == PaymentSourceChannel.WECHAT_PAY) {
            val isPaymentTitle = WECHAT_PAYMENT_TITLES.any { title.contains(it) }
            val hasPaymentSignal = WECHAT_PAYMENT_SIGNALS.any { combined.contains(it) }
            if (!isPaymentTitle && !hasPaymentSignal) {
                return NotificationParseOutcome.Ignored("非微信支付服务消息")
            }
            // Also block chat messages formatted like "张三: 借我50元" where title is a contact name
            if (!isPaymentTitle && text.contains(":") && !text.contains("微信支付") && !text.contains("收款")) {
                return NotificationParseOutcome.Ignored("普通聊天消息已忽略")
            }
        }

        // 4. Extract direction strictly (strip channel names like 支付宝/微信支付 so they never fake a direction!)
        val directionHaystack = combined
            .replace("支付宝", "")
            .replace("微信支付", "")
            .replace("云闪付", "")
        val hasRefund = REFUND_SIGNALS.any { directionHaystack.contains(it) }
        val hasIncome = !hasRefund && INCOME_SIGNALS.any { directionHaystack.contains(it) }
        val hasExpense = !hasRefund && EXPENSE_SIGNALS.any { directionHaystack.contains(it) }

        val type = when {
            hasRefund -> EntryType.REFUND
            hasIncome && hasExpense -> {
                // Disambiguate only explicit phrases like "支付宝到账" vs "付款给"; otherwise refuse to guess
                when {
                    combined.contains("收款到账") || combined.contains("向你付款") || combined.contains("收钱码到账") -> EntryType.INCOME
                    combined.contains("付款给") || combined.contains("付款成功") || combined.contains("支付成功") || combined.contains("扣款成功") -> EntryType.EXPENSE
                    else -> return NotificationParseOutcome.Ignored("收支方向不明确，不猜测")
                }
            }
            hasIncome -> EntryType.INCOME
            hasExpense -> EntryType.EXPENSE
            else -> return NotificationParseOutcome.Ignored("缺少明确收支方向，不猜测")
        }

        // 5. Extract amount strictly (no guessing if missing or multiple conflicting amounts!)
        val candidateCents = linkedSetOf<Long>()
        for (pattern in AMOUNT_PATTERNS) {
            pattern.findAll(combined).forEach { match ->
                val before = combined.substring(0, match.range.first)
                // Ignore balance snippets such as "余额 1234.56元" or "可用余额 ¥500.00"
                val isBalanceSnippet = Regex("(?:余额|可用|剩余|总额|累计)[：:\\s]*(?:人民币|RMB|[¥￥])?$")
                    .containsMatchIn(before.takeLast(12))
                if (!isBalanceSnippet) {
                    MoneyFormat.parseYuanToCents(match.groupValues[1])?.let { candidateCents += it }
                }
            }
        }
        if (candidateCents.isEmpty()) {
            return NotificationParseOutcome.Ignored("金额不明确，不猜测")
        }
        if (candidateCents.size > 1) {
            return NotificationParseOutcome.Ignored("检测到多个冲突金额，不猜测")
        }
        val amountCents = candidateCents.first()

        // 6. Extract merchant cleanly
        val extractedMerchant = extractMerchant(title, text, channel)
        val merchantExplicit = !extractedMerchant.isNullOrBlank()
        val merchant = extractedMerchant?.take(40) ?: channel.label
        val category = BillCsvImporter.autoCategorize(merchant, combined, type)

        val accountId = when {
            combined.contains("校园卡") -> "acc_campus"
            combined.contains("支付宝") -> "acc_alipay"
            combined.contains("微信") -> "acc_wechat"
            else -> channel.defaultAccountId
        }

        val dedupHash = computeTransactionFingerprint(
            channel = channel,
            type = type,
            amountCents = amountCents,
            merchant = merchant,
            occurredAtMillis = notification.postedAtMillis
        )

        val isClearForAutoCommit = merchantExplicit && amountCents > 0L
        val summary = "${channel.label} · ${type.label} · $merchant · ${MoneyFormat.formatYuan(amountCents)}"

        return NotificationParseOutcome.Parsed(
            ParsedPaymentNotification(
                type = type,
                amountCents = amountCents,
                merchant = merchant,
                merchantExplicit = merchantExplicit,
                suggestedCategory = category,
                channel = channel,
                accountId = accountId,
                occurredAtMillis = notification.postedAtMillis,
                dedupHash = dedupHash,
                isClearForAutoCommit = isClearForAutoCommit,
                sanitizedSummary = summary
            )
        )
    }

    private fun extractMerchant(title: String, text: String, channel: PaymentSourceChannel): String? {
        for (source in listOf(text, title)) {
            for (pattern in MERCHANT_PATTERNS) {
                val found = pattern.find(source)?.groupValues?.getOrNull(1)
                    ?.replace(Regex("(?:付款|支付|消费|转账|成功|的)$"), "")
                    ?.trim()
                    ?.trim('：', ':', '·', '-', ' ', '，', ',')
                if (!found.isNullOrBlank() && !isGenericChannelWord(found, channel)) {
                    return found
                }
            }
        }
        // Handle structured title like "瑞幸咖啡" when text says "你已成功支付 ¥18.00"
        val cleanTitle = title.trim()
        if (cleanTitle.length in 2..24 &&
            !isGenericChannelWord(cleanTitle, channel) &&
            !cleanTitle.contains("通知") &&
            !cleanTitle.contains("提醒") &&
            !cleanTitle.contains("凭证") &&
            !cleanTitle.contains("消息")
        ) {
            return cleanTitle
        }
        return null
    }

    private fun isGenericChannelWord(word: String, channel: PaymentSourceChannel): Boolean {
        val generic = setOf(
            "微信", "微信支付", "微信收款助手", "服务通知", "支付宝", "云闪付", "银行",
            "动账提醒", "交易提醒", "支付成功", "付款成功", "退款通知", "收款通知", channel.label
        )
        return word in generic
    }

    /**
     * Deterministic fingerprint using a 3-minute bucket so notification updates or duplicate
     * re-deliveries for the same payment collapse into a single transaction.
     */
    fun computeTransactionFingerprint(
        channel: PaymentSourceChannel,
        type: EntryType,
        amountCents: Long,
        merchant: String,
        occurredAtMillis: Long
    ): String {
        val bucket3m = occurredAtMillis / 180_000L
        val payload = "notif|${channel.name}|$bucket3m|${type.name}|$amountCents|${merchant.trim().lowercase()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return "pn_" + digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }.take(24)
    }
}
