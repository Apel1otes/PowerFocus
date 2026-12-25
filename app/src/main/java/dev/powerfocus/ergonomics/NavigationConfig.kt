package dev.powerfocus.ergonomics

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/**
 * Modules available in PowerFocus navigation.
 * Inspired by FocusReminder's tri-state (show/drawer/hide) & reorderable bottom navigation,
 * allowing PowerFocus to preserve virtually all features from both Powerful-Calendar and
 * FocusReminder while keeping the bottom thumb bar uncluttered.
 */
enum class NavModuleId(val label: String, val shortDesc: String, val protected: Boolean = false) {
    TIMELINE("时间轴", "中央时间尺、并排日程与左侧课表专栏", protected = true),
    MONTH("日历", "月历视图与每日安排列表"),
    FOCUS("专注", "专注链、每日打卡、5分钟侦查与手动补录"),
    LEDGER("记账", "多账户流水、预算报表、账单导入与支付通知草稿"),
    STATS("统计", "专注、记账、日程与监控的跨模块折叠统计"),
    MONITOR("监控", "应用停留阈值提醒、课表联动上课监控与专注防沉迷"),
    MEMO("备忘", "PowerCal 统一待办中心与无日期备忘"),
    AI("AI 助手", "流式多模态对话、多图视觉/OCR 与提案中心"),
    TOOLS("设置", "皮肤、课表导入、记账监听、备份与自动更新", protected = true)
}

enum class NavVisibility(val label: String) {
    BAR("底栏显示"),
    DRAWER("更多收纳"),
    HIDDEN("静默隐藏")
}

data class NavModuleSlot(
    val id: NavModuleId,
    val visibility: NavVisibility
)

object NavigationLayoutController {
    var revision by mutableIntStateOf(0)
        private set

    fun notifyChanged() {
        revision++
    }
}

object NavigationLayoutPrefs {
    private const val PREFS = "powerfocus_nav_layout"
    private const val KEY_SLOTS = "nav_slots_json"
    const val MAX_BAR_ITEMS = 6

    fun defaultSlots(): List<NavModuleSlot> = listOf(
        NavModuleSlot(NavModuleId.TIMELINE, NavVisibility.BAR),
        NavModuleSlot(NavModuleId.MONTH, NavVisibility.BAR),
        NavModuleSlot(NavModuleId.FOCUS, NavVisibility.BAR),
        NavModuleSlot(NavModuleId.LEDGER, NavVisibility.BAR),
        NavModuleSlot(NavModuleId.AI, NavVisibility.BAR),
        NavModuleSlot(NavModuleId.TOOLS, NavVisibility.BAR),
        NavModuleSlot(NavModuleId.STATS, NavVisibility.DRAWER),
        NavModuleSlot(NavModuleId.MONITOR, NavVisibility.DRAWER),
        NavModuleSlot(NavModuleId.MEMO, NavVisibility.DRAWER)
    )

    fun load(context: Context): List<NavModuleSlot> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SLOTS, null)
            .orEmpty()
        return normalize(parseJson(raw))
    }

    fun save(context: Context, slots: List<NavModuleSlot>) {
        val clean = normalize(slots)
        val arr = JSONArray()
        clean.forEach { slot ->
            arr.put(JSONObject().put("id", slot.id.name).put("visibility", slot.visibility.name))
        }
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SLOTS, arr.toString())
            .apply()
        NavigationLayoutController.notifyChanged()
    }

    fun exportJson(slots: List<NavModuleSlot>): JSONArray = JSONArray().apply {
        normalize(slots).forEach { slot ->
            put(JSONObject().put("id", slot.id.name).put("visibility", slot.visibility.name))
        }
    }

    fun parseJson(raw: String): List<NavModuleSlot> {
        if (raw.isBlank()) return defaultSlots()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = runCatching { NavModuleId.valueOf(obj.optString("id")) }.getOrNull() ?: return@mapNotNull null
                val vis = runCatching { NavVisibility.valueOf(obj.optString("visibility")) }.getOrNull()
                    ?: NavVisibility.DRAWER
                NavModuleSlot(id, vis)
            }
        }.getOrElse { defaultSlots() }
    }

    /** Guarantees all modules exist once, protected items stay reachable, and bottom bar stays ergonomic (<= 6). */
    fun normalize(input: List<NavModuleSlot>): List<NavModuleSlot> {
        val seen = linkedSetOf<NavModuleId>()
        val result = mutableListOf<NavModuleSlot>()
        for (slot in input) {
            if (!seen.add(slot.id)) continue
            val vis = if (slot.id.protected && slot.visibility == NavVisibility.HIDDEN) {
                NavVisibility.BAR
            } else {
                slot.visibility
            }
            result += NavModuleSlot(slot.id, vis)
        }
        for (def in defaultSlots()) {
            if (seen.add(def.id)) {
                result += def
            }
        }
        // Keep TIMELINE and TOOLS always reachable on BAR if bar would otherwise be empty or overflow
        var barCount = result.count { it.visibility == NavVisibility.BAR }
        if (barCount > MAX_BAR_ITEMS) {
            for (i in result.indices.reversed()) {
                if (barCount <= MAX_BAR_ITEMS) break
                val item = result[i]
                if (item.visibility == NavVisibility.BAR && !item.id.protected) {
                    result[i] = item.copy(visibility = NavVisibility.DRAWER)
                    barCount--
                }
            }
        }
        if (result.none { it.id == NavModuleId.TIMELINE && it.visibility == NavVisibility.BAR }) {
            val idx = result.indexOfFirst { it.id == NavModuleId.TIMELINE }
            if (idx >= 0) result[idx] = result[idx].copy(visibility = NavVisibility.BAR)
        }
        if (result.none { it.id == NavModuleId.TOOLS && it.visibility == NavVisibility.BAR }) {
            val idx = result.indexOfFirst { it.id == NavModuleId.TOOLS }
            if (idx >= 0) result[idx] = result[idx].copy(visibility = NavVisibility.BAR)
        }
        return result
    }

    fun move(slots: List<NavModuleSlot>, id: NavModuleId, delta: Int): List<NavModuleSlot> {
        val list = normalize(slots).toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        val target = idx + delta
        if (idx < 0 || target !in list.indices) return list
        val item = list.removeAt(idx)
        list.add(target, item)
        return list
    }

    fun setVisibility(slots: List<NavModuleSlot>, id: NavModuleId, visibility: NavVisibility): List<NavModuleSlot> {
        val list = normalize(slots).toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return list
        val effective = if (id.protected && visibility == NavVisibility.HIDDEN) NavVisibility.BAR else visibility
        val promotingToBar = effective == NavVisibility.BAR && list[idx].visibility != NavVisibility.BAR
        if (promotingToBar && list.count { it.visibility == NavVisibility.BAR } >= MAX_BAR_ITEMS) {
            val demoteIdx = list.indexOfLast { it.visibility == NavVisibility.BAR && !it.id.protected && it.id != id }
            if (demoteIdx >= 0) {
                list[demoteIdx] = list[demoteIdx].copy(visibility = NavVisibility.DRAWER)
            }
        }
        val updated = list[idx].copy(visibility = effective)
        if (promotingToBar && !id.protected) {
            list.removeAt(idx)
            val insertAt = (list.indexOfFirst { it.id == NavModuleId.TIMELINE } + 1).coerceIn(0, list.size)
            list.add(insertAt, updated)
        } else {
            list[idx] = updated
        }
        return normalize(list)
    }
}
