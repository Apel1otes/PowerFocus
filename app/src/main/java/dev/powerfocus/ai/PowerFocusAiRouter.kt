package dev.powerfocus.ai

import dev.powerfocus.bookkeeping.EntryType
import dev.powerfocus.ergonomics.NavModuleId
import dev.powerfocus.focus.FocusTimerMode
import dev.powerfocus.monitor.MonitorPreset
import org.json.JSONObject
import kotlin.math.roundToLong

/**
 * Unified cross-module action protocol for PowerFocus AI Assistant.
 * Enables the assistant to help with EVERY module in PowerFocus:
 * Timeline (alarms/events/DDL/courses), Focus, Bookkeeping, Monitor, Stats, Memo, and Settings.
 */
sealed interface PowerFocusAiAction {
    data class AddLedgerEntry(
        val type: EntryType,
        val amountCents: Long,
        val category: String,
        val merchant: String,
        val note: String
    ) : PowerFocusAiAction

    data class StartFocus(
        val title: String,
        val minutes: Int,
        val mode: FocusTimerMode
    ) : PowerFocusAiAction

    data class BackfillFocus(
        val title: String,
        val minutes: Int,
        val reflection: String = ""
    ) : PowerFocusAiAction

    data class CreateMemo(
        val title: String,
        val notes: String = ""
    ) : PowerFocusAiAction

    data class SetMonitorPreset(
        val preset: MonitorPreset
    ) : PowerFocusAiAction

    data object OpenCourseImport : PowerFocusAiAction

    data class Navigate(
        val module: NavModuleId
    ) : PowerFocusAiAction
}

data class ParsedAiActions(
    val cleanText: String,
    val actions: List<PowerFocusAiAction>
)

data class LocalAiResolution(
    val reply: String,
    val actions: List<PowerFocusAiAction> = emptyList()
)

object PowerFocusAiRouter {
    const val ACTION_OPEN = "[[POWERFOCUS_ACTION]]"
    const val ACTION_CLOSE = "[[/POWERFOCUS_ACTION]]"

    private val actionBlockRegex = Regex(
        """\[\[POWERFOCUS_ACTION]]\s*(\{.*?})\s*\[\[/POWERFOCUS_ACTION]]""",
        setOf(RegexOption.DOT_MATCHES_ALL)
    )

    /** Extracts structured cross-module action blocks from an LLM reply and strips raw markers. */
    fun parseActions(raw: String): ParsedAiActions {
        val actions = mutableListOf<PowerFocusAiAction>()
        actionBlockRegex.findAll(raw).forEach { match ->
            val json = runCatching { JSONObject(match.groupValues[1]) }.getOrNull() ?: return@forEach
            decodeAction(json)?.let { actions += it }
        }
        val cleaned = raw
            .replace(actionBlockRegex, "")
            .replace(ACTION_OPEN, "")
            .replace(ACTION_CLOSE, "")
            .trim()
        return ParsedAiActions(cleanText = cleaned, actions = actions)
    }

    private fun decodeAction(obj: JSONObject): PowerFocusAiAction? {
        val module = obj.optString("module").trim().lowercase()
        val action = obj.optString("action").trim().lowercase()
        return when (module) {
            "ledger", "bookkeeping" -> {
                if (action != "add_entry") return null
                val amountYuan = obj.optDouble("amount", Double.NaN)
                if (amountYuan.isNaN() || amountYuan <= 0.0 || amountYuan > 1_000_000.0) return null
                val cents = (amountYuan * 100.0).roundToLong().coerceAtLeast(1L)
                val type = when (obj.optString("type").trim().uppercase()) {
                    "INCOME" -> EntryType.INCOME
                    "REFUND" -> EntryType.REFUND
                    else -> EntryType.EXPENSE
                }
                val category = obj.optString("category").trim().ifBlank {
                    if (type == EntryType.INCOME) "收入" else "日常"
                }
                val merchant = obj.optString("merchant").trim()
                val note = obj.optString("note").trim()
                PowerFocusAiAction.AddLedgerEntry(type, cents, category, merchant, note)
            }
            "focus" -> {
                val mins = obj.optInt("minutes", 25).coerceIn(1, 360)
                val title = obj.optString("title").trim().ifBlank { "专注任务" }
                when (action) {
                    "start" -> {
                        val mode = when {
                            mins <= 5 -> FocusTimerMode.SCOUT
                            mins >= 45 -> FocusTimerMode.DEEP
                            else -> FocusTimerMode.POMODORO
                        }
                        PowerFocusAiAction.StartFocus(title, mins, mode)
                    }
                    "backfill" -> PowerFocusAiAction.BackfillFocus(
                        title = title,
                        minutes = mins,
                        reflection = obj.optString("reflection").trim()
                    )
                    else -> null
                }
            }
            "memo" -> {
                if (action != "create") return null
                val title = obj.optString("title").trim()
                if (title.isBlank()) return null
                PowerFocusAiAction.CreateMemo(title, obj.optString("notes").trim())
            }
            "monitor" -> {
                if (action != "set_preset") return null
                val preset = when (obj.optString("preset").trim().uppercase()) {
                    "EXAM_SPRINT", "SPRINT" -> MonitorPreset.SPRINT
                    "RELAXED", "REST" -> MonitorPreset.RELAXED
                    else -> MonitorPreset.BALANCED
                }
                PowerFocusAiAction.SetMonitorPreset(preset)
            }
            "course" -> {
                if (action == "import") PowerFocusAiAction.OpenCourseImport else null
            }
            "navigate", "nav" -> {
                val target = obj.optString("target").trim().uppercase()
                val mod = runCatching { NavModuleId.valueOf(target) }.getOrNull() ?: return null
                PowerFocusAiAction.Navigate(mod)
            }
            else -> null
        }
    }

    /**
     * Local all-module skill router: answers cross-module queries and parses direct commands
     * across Bookkeeping, Focus, Monitor, Stats, Memo, Course Import, and App Guide even when
     * no remote LLM API key is configured.
     */
    fun tryHandleLocal(userText: String, snapshot: LocalContextSnapshot): LocalAiResolution? {
        val text = userText.trim()
        if (text.isBlank()) return null
        val lower = text.lowercase()

        // 1. Cross-module daily summary / stats
        if (lower.contains("今日状态") || lower.contains("全局统计") || lower.contains("总结今天") ||
            lower.contains("汇总") || lower.contains("统计摘要")
        ) {
            return LocalAiResolution(reply = buildCrossModuleSummary(snapshot))
        }

        // 2. Bookkeeping: quick add entry
        parseLedgerCommand(text)?.let { entry ->
            val yuan = formatYuan(entry.amountCents)
            val typeLabel = when (entry.type) {
                EntryType.EXPENSE -> "支出"
                EntryType.INCOME -> "收入"
                EntryType.REFUND -> "退款"
                EntryType.TRANSFER -> "转账"
            }
            return LocalAiResolution(
                reply = "已为你记入一笔**$typeLabel ¥$yuan**（分类：${entry.category}" +
                    (if (entry.note.isNotBlank()) " · 备注：${entry.note}" else "") + "）。",
                actions = listOf(entry)
            )
        }

        // 3. Bookkeeping: query spending / budget
        if (lower.contains("花了多少") || lower.contains("本月支出") || lower.contains("账单") ||
            lower.contains("记账情况") || lower.contains("预算")
        ) {
            val exp = formatYuan(snapshot.monthExpenseCents)
            val inc = formatYuan(snapshot.monthIncomeCents)
            val budgetLine = if (snapshot.monthBudgetCents > 0) {
                val pct = ((snapshot.monthExpenseCents * 100.0) / snapshot.monthBudgetCents).toInt()
                "- 本月预算：¥${formatYuan(snapshot.monthBudgetCents)}（已用 **$pct%**）"
            } else {
                "- 本月预算：暂未设置（可在记账页顶部一键设置）"
            }
            val recent = if (snapshot.recentLedgerSummaries.isNotEmpty()) {
                "\n**最近流水：**\n" + snapshot.recentLedgerSummaries.take(5).joinToString("\n") { "- $it" }
            } else ""
            return LocalAiResolution(
                reply = buildString {
                    appendLine("**本月记账概览**")
                    appendLine("- 本月支出：**¥$exp**")
                    appendLine("- 本月收入：¥$inc")
                    appendLine(budgetLine)
                    if (snapshot.pendingPaymentDraftCount > 0) {
                        appendLine("- 待确认支付通知草稿：**${snapshot.pendingPaymentDraftCount} 笔**")
                    }
                    append(recent)
                }.trim()
            )
        }

        // 4. Focus: backfill session
        parseBackfillFocus(text)?.let { backfill ->
            return LocalAiResolution(
                reply = "已为你补录 **${backfill.minutes} 分钟** 专注「${backfill.title}」，并已作为**事件**同步到时间轴右侧。",
                actions = listOf(backfill)
            )
        }

        // 5. Focus: start timer
        parseStartFocus(text)?.let { start ->
            return LocalAiResolution(
                reply = "已启动 **${start.minutes} 分钟** 专注「${start.title}」，该时段会实时显示在时间轴右侧。",
                actions = listOf(start)
            )
        }

        // 6. Focus: query progress
        if (lower.contains("专注了多久") || lower.contains("专注进度") || lower.contains("专注链") ||
            lower.contains("打卡进度")
        ) {
            return LocalAiResolution(
                reply = buildString {
                    appendLine("**今日专注概览**")
                    appendLine("- 今日累计专注：**${snapshot.todayFocusMinutes} 分钟**")
                    snapshot.activeChain?.let {
                        val done = snapshot.activeNodes.count { n -> n.completed }
                        appendLine("- 当前专注链：**${it.title}**（已完成 $done/${snapshot.activeNodes.size} 节点）")
                    } ?: appendLine("- 当前专注链：暂无进行中的专注链")
                    if (snapshot.checkIns.isNotEmpty()) {
                        appendLine("- 每日打卡：")
                        snapshot.checkIns.take(6).forEach { c ->
                            appendLine("  - ${c.title}：${c.todayMinutes}/${c.targetMinutes} 分钟（连胜 ${c.streakDays} 天）")
                        }
                    }
                }.trim()
            )
        }

        // 7. App Monitor: switch preset or query
        if (lower.contains("考前冲刺")) {
            return LocalAiResolution(
                reply = "已将应用监控切换为 **考前冲刺** 模式（高自律阈值 + 上课联动拦截）。",
                actions = listOf(PowerFocusAiAction.SetMonitorPreset(MonitorPreset.SPRINT))
            )
        }
        if (lower.contains("日常克制")) {
            return LocalAiResolution(
                reply = "已将应用监控切换为 **日常克制** 模式。",
                actions = listOf(PowerFocusAiAction.SetMonitorPreset(MonitorPreset.BALANCED))
            )
        }
        if (lower.contains("轻松休息")) {
            return LocalAiResolution(
                reply = "已将应用监控切换为 **轻松休息** 模式。",
                actions = listOf(PowerFocusAiAction.SetMonitorPreset(MonitorPreset.RELAXED))
            )
        }
        if (lower.contains("监控状态") || lower.contains("违规") || lower.contains("应用监控")) {
            return LocalAiResolution(
                reply = buildString {
                    appendLine("**应用监控状态**")
                    appendLine("- 总开关：${if (snapshot.monitorEnabled) "已开启" else "未开启"}")
                    appendLine("- 当前预设：**${snapshot.monitorPresetLabel}**（规则 ${snapshot.monitorRuleCount} 条）")
                    appendLine("- 上课联动监控：${if (snapshot.classGuardEnabled) "已开启" else "未开启"}")
                    appendLine("- 今日触发提醒：**${snapshot.todayMonitorViolations} 次** · 回归专注：**${snapshot.todayMonitorReturns} 次**")
                }.trim()
            )
        }

        // 8. Memo: quick create
        val memoMatch = Regex("""^(?:添加|新建|记个|写个)?备忘[：:\s]+(.+)$""").find(text)
        if (memoMatch != null) {
            val title = memoMatch.groupValues[1].trim()
            if (title.isNotEmpty()) {
                return LocalAiResolution(
                    reply = "已为你添加备忘：**$title**。",
                    actions = listOf(PowerFocusAiAction.CreateMemo(title))
                )
            }
        }

        // 9. Course import trigger
        if (lower.contains("导入课表") || lower.contains("课表导入")) {
            return LocalAiResolution(
                reply = "已为你打开 **课表导入**（支持 ICS / Word / Excel / 图片），导入的课程会作为**事件**显示在时间轴右侧。",
                actions = listOf(PowerFocusAiAction.OpenCourseImport)
            )
        }

        // 10. Direct navigation commands
        val navTarget = when {
            lower.startsWith("打开记账") || lower.startsWith("去记账") -> NavModuleId.LEDGER
            lower.startsWith("打开专注") || lower.startsWith("去专注") -> NavModuleId.FOCUS
            lower.startsWith("打开统计") || lower.startsWith("去统计") -> NavModuleId.STATS
            lower.startsWith("打开监控") || lower.startsWith("去监控") -> NavModuleId.MONITOR
            lower.startsWith("打开备忘") || lower.startsWith("去备忘") -> NavModuleId.MEMO
            lower.startsWith("打开设置") || lower.startsWith("去设置") -> NavModuleId.TOOLS
            lower.startsWith("打开时间轴") || lower.startsWith("去时间轴") -> NavModuleId.TIMELINE
            else -> null
        }
        if (navTarget != null) {
            return LocalAiResolution(
                reply = "已为你切换到 **${navTarget.label}** 板块。",
                actions = listOf(PowerFocusAiAction.Navigate(navTarget))
            )
        }

        // 11. Product & usage help across all modules
        if (lower.contains("三种事件") || lower.contains("时间轴怎么看") || lower.contains("形状") ||
            lower.contains("换皮肤") || lower.contains("怎么用") || lower.contains("底栏")
        ) {
            return LocalAiResolution(
                reply = """
                **PowerFocus 全板块使用速览**
                - **时间轴（三类几何形状）**：
                  - 左侧胶囊 **闹钟**：仅有开始时间
                  - 左侧尖旗 **DDL**：仅有截止时间（如作业截止）
                  - 右侧矩形 **事件**：有起止时间段（含普通日程、**课表**与**专注记录**）
                - **专注**：支持 5 分钟侦查、番茄钟、深度专注与手动补录，专注时段会自动同步到时间轴右侧。
                - **记账**：可直接对我说「午饭花了 28.5 元」快速记账，或在设置开启支付通知自动记账。
                - **监控与统计**：可在设置页顶部快捷入口或底栏拖动定制中进入。
                - **外观与底栏**：在「设置 → 外观与人机工效」更换皮肤、按住 `≡` 拖动定制底栏。
                """.trimIndent()
            )
        }

        return null
    }

    private fun buildCrossModuleSummary(snapshot: LocalContextSnapshot): String = buildString {
        appendLine("**PowerFocus 今日全板块状态汇总**")
        appendLine("- **日程与备忘**：近期日程 ${snapshot.upcomingEvents.size} 条 · 待处理草稿 ${snapshot.pendingDraftCount} 张 · 未完成备忘 ${snapshot.pendingMemoCount} 项")
        appendLine("- **专注**：今日累计 **${snapshot.todayFocusMinutes} 分钟**" +
            (snapshot.activeChain?.let { " · 当前专注链「${it.title}」" } ?: ""))
        appendLine("- **记账**：本月支出 **¥${formatYuan(snapshot.monthExpenseCents)}** · 收入 ¥${formatYuan(snapshot.monthIncomeCents)}" +
            (if (snapshot.pendingPaymentDraftCount > 0) " · 待确认账目 ${snapshot.pendingPaymentDraftCount} 笔" else ""))
        appendLine("- **应用监控**：${if (snapshot.monitorEnabled) "已开启（${snapshot.monitorPresetLabel}）" else "未开启"} · 今日提醒 ${snapshot.todayMonitorViolations} 次 · 回归专注 ${snapshot.todayMonitorReturns} 次")
    }.trim()

    private fun parseLedgerCommand(text: String): PowerFocusAiAction.AddLedgerEntry? {
        val amountMatch = Regex("""(\d+(?:\.\d{1,2})?)\s*(?:元|块|rmb|¥)?""", RegexOption.IGNORE_CASE)
            .find(text) ?: return null
        val isLedgerIntent = Regex("""花了|消费|支出|买了|记一笔|记账|收入|赚了|兼职|工资|退款|退回""")
            .containsMatchIn(text)
        if (!isLedgerIntent) return null
        val yuan = amountMatch.groupValues[1].toDoubleOrNull() ?: return null
        if (yuan <= 0.0 || yuan > 1_000_000.0) return null
        val cents = (yuan * 100.0).roundToLong().coerceAtLeast(1L)
        val type = when {
            Regex("""退款|退回""").containsMatchIn(text) -> EntryType.REFUND
            Regex("""收入|赚了|兼职|工资|奖学金""").containsMatchIn(text) -> EntryType.INCOME
            else -> EntryType.EXPENSE
        }
        val category = when {
            type == EntryType.INCOME -> "收入"
            type == EntryType.REFUND -> "退款"
            Regex("""饭|餐|外卖|奶茶|咖啡|食堂|早|午|晚|吃""").containsMatchIn(text) -> "餐饮"
            Regex("""地铁|公交|打车|滴滴|车费|高铁|交通""").containsMatchIn(text) -> "交通"
            Regex("""书|课|打印|文具|学习|资料""").containsMatchIn(text) -> "学习"
            Regex("""电影|游戏|娱乐|唱歌""").containsMatchIn(text) -> "娱乐"
            Regex("""买|超市|日用|衣服|淘宝|京东|拼多多""").containsMatchIn(text) -> "购物"
            else -> "日常"
        }
        return PowerFocusAiAction.AddLedgerEntry(
            type = type,
            amountCents = cents,
            category = category,
            merchant = "",
            note = text.take(40)
        )
    }

    private fun parseStartFocus(text: String): PowerFocusAiAction.StartFocus? {
        if (!Regex("""开始专注|帮我专注|专注一下|番茄钟|来个专注|我要专注""").containsMatchIn(text)) {
            return null
        }
        val mins = Regex("""(\d{1,3})\s*(?:分钟|分|min)""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 180) ?: 25
        val title = text
            .replace(Regex("""^(?:请|帮我|给我)?(?:开始专注|帮我专注|我要专注|来个专注|专注一下|番茄钟)\s*"""), "")
            .replace(Regex("""\d{1,3}\s*(?:分钟|分|min)""", RegexOption.IGNORE_CASE), "")
            .trim(' ', '：', ':', '，', ',', '的')
            .ifBlank { "AI 专注任务" }
        val mode = when {
            mins <= 5 -> FocusTimerMode.SCOUT
            mins >= 45 -> FocusTimerMode.DEEP
            else -> FocusTimerMode.POMODORO
        }
        return PowerFocusAiAction.StartFocus(title, mins, mode)
    }

    private fun parseBackfillFocus(text: String): PowerFocusAiAction.BackfillFocus? {
        if (!Regex("""补录.*专注|补记.*专注|记录.*专注""").containsMatchIn(text)) return null
        val mins = Regex("""(\d{1,3})\s*(?:分钟|分|min)""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 360) ?: 25
        val title = text
            .replace(Regex("""^(?:请|帮我)?(?:补录|补记|记录)\s*"""), "")
            .replace(Regex("""\d{1,3}\s*(?:分钟|分|min)""", RegexOption.IGNORE_CASE), "")
            .replace("专注", "")
            .trim(' ', '：', ':', '，', ',', '的')
            .ifBlank { "补录专注" }
        return PowerFocusAiAction.BackfillFocus(title, mins)
    }

    fun formatYuan(cents: Long): String =
        String.format(java.util.Locale.US, "%.2f", cents / 100.0)
}
