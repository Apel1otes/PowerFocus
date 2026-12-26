package dev.powerfocus.focus

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * Isolated SQLite store for PowerFocus dual-track focus data.
 * Kept separate from PowerCal's frozen `powercal.db` so backup invariants and schema contracts
 * remain 100% intact.
 */
class FocusStore(
    context: Context,
    databaseName: String = DATABASE_NAME
) : SQLiteOpenHelper(context.applicationContext, databaseName, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE focus_chains(
                 id TEXT PRIMARY KEY,
                 title TEXT NOT NULL,
                 status TEXT NOT NULL,
                 created_ms INTEGER NOT NULL,
                 updated_ms INTEGER NOT NULL
               )"""
        )
        db.execSQL(
            """CREATE TABLE focus_nodes(
                 id TEXT PRIMARY KEY,
                 chain_id TEXT NOT NULL,
                 parent_id TEXT,
                 depth INTEGER NOT NULL,
                 title TEXT NOT NULL,
                 steps_json TEXT NOT NULL DEFAULT '[]',
                 completed INTEGER NOT NULL DEFAULT 0,
                 elapsed_minutes INTEGER NOT NULL DEFAULT 0,
                 linked_event_seq INTEGER,
                 linked_event_title TEXT,
                 order_index INTEGER NOT NULL DEFAULT 0,
                 created_ms INTEGER NOT NULL
               )"""
        )
        db.execSQL("CREATE INDEX idx_focus_nodes_chain ON focus_nodes(chain_id, parent_id, order_index)")
        db.execSQL(
            """CREATE TABLE daily_checkins(
                 id TEXT PRIMARY KEY,
                 title TEXT NOT NULL,
                 target_minutes INTEGER NOT NULL,
                 archived INTEGER NOT NULL DEFAULT 0,
                 created_ms INTEGER NOT NULL
               )"""
        )
        db.execSQL(
            """CREATE TABLE checkin_logs(
                 checkin_id TEXT NOT NULL,
                 date_iso TEXT NOT NULL,
                 minutes INTEGER NOT NULL,
                 PRIMARY KEY(checkin_id, date_iso)
               )"""
        )
        db.execSQL(
            """CREATE TABLE focus_sessions(
                 id TEXT PRIMARY KEY,
                 started_ms INTEGER NOT NULL,
                 ended_ms INTEGER NOT NULL,
                 duration_minutes INTEGER NOT NULL,
                 mode TEXT NOT NULL,
                 title TEXT NOT NULL,
                 node_id TEXT,
                 checkin_id TEXT,
                 linked_event_seq INTEGER,
                 completed INTEGER NOT NULL DEFAULT 1,
                 reflection TEXT NOT NULL DEFAULT ''
               )"""
        )
        db.execSQL("CREATE INDEX idx_focus_sessions_started ON focus_sessions(started_ms)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // --- Focus Chains ---------------------------------------------------------------------------

    fun activeChain(): FocusChain? = readableDatabase.rawQuery(
        "SELECT id,title,status,created_ms,updated_ms FROM focus_chains WHERE status=? ORDER BY updated_ms DESC LIMIT 1",
        arrayOf(ChainStatus.ACTIVE.name)
    ).use { c -> if (c.moveToFirst()) readChain(c) else null }

    fun archivedChains(): List<FocusChain> = readableDatabase.rawQuery(
        "SELECT id,title,status,created_ms,updated_ms FROM focus_chains WHERE status!=? ORDER BY updated_ms DESC LIMIT 50",
        arrayOf(ChainStatus.ACTIVE.name)
    ).use { c ->
        buildList { while (c.moveToNext()) add(readChain(c)) }
    }

    fun createChain(title: String): FocusChain {
        val clean = title.trim().ifBlank { "我的专注链" }
        val now = System.currentTimeMillis()
        val chain = FocusChain(title = clean, status = ChainStatus.ACTIVE, createdAtMillis = now, updatedAtMillis = now)
        val db = writableDatabase
        db.beginTransaction()
        try {
            // Only one active chain at a time; archive any previous active chain cleanly.
            val archiveCv = ContentValues().apply {
                put("status", ChainStatus.COMPLETED.name)
                put("updated_ms", now)
            }
            db.update("focus_chains", archiveCv, "status=?", arrayOf(ChainStatus.ACTIVE.name))
            db.insertOrThrow("focus_chains", null, ContentValues().apply {
                put("id", chain.id)
                put("title", chain.title)
                put("status", chain.status.name)
                put("created_ms", chain.createdAtMillis)
                put("updated_ms", chain.updatedAtMillis)
            })
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return chain
    }

    fun archiveChain(chainId: String, status: ChainStatus) {
        require(status != ChainStatus.ACTIVE)
        writableDatabase.update(
            "focus_chains",
            ContentValues().apply {
                put("status", status.name)
                put("updated_ms", System.currentTimeMillis())
            },
            "id=?",
            arrayOf(chainId)
        )
    }

    fun renameChain(chainId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        writableDatabase.update(
            "focus_chains",
            ContentValues().apply {
                put("title", clean)
                put("updated_ms", System.currentTimeMillis())
            },
            "id=?",
            arrayOf(chainId)
        )
    }

    fun deleteChain(chainId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("focus_nodes", "chain_id=?", arrayOf(chainId))
            db.delete("focus_chains", "id=?", arrayOf(chainId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun nodesForChain(chainId: String): List<FocusNode> = readableDatabase.rawQuery(
        """SELECT id,chain_id,parent_id,depth,title,steps_json,completed,elapsed_minutes,
                  linked_event_seq,linked_event_title,order_index,created_ms
           FROM focus_nodes WHERE chain_id=? ORDER BY depth ASC, order_index ASC, created_ms ASC""",
        arrayOf(chainId)
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    FocusNode(
                        id = c.getString(0),
                        chainId = c.getString(1),
                        parentId = if (c.isNull(2)) null else c.getString(2),
                        depth = c.getInt(3),
                        title = c.getString(4),
                        steps = parseSteps(c.getString(5)),
                        completed = c.getInt(6) != 0,
                        elapsedMinutes = c.getInt(7),
                        linkedEventSeq = if (c.isNull(8)) null else c.getLong(8),
                        linkedEventTitle = if (c.isNull(9)) null else c.getString(9),
                        orderIndex = c.getInt(10),
                        createdAtMillis = c.getLong(11)
                    )
                )
            }
        }
    }

    fun getNode(nodeId: String): FocusNode? = readableDatabase.rawQuery(
        """SELECT id,chain_id,parent_id,depth,title,steps_json,completed,elapsed_minutes,
                  linked_event_seq,linked_event_title,order_index,created_ms
           FROM focus_nodes WHERE id=?""",
        arrayOf(nodeId)
    ).use { c ->
        if (!c.moveToFirst()) return null
        FocusNode(
            id = c.getString(0),
            chainId = c.getString(1),
            parentId = if (c.isNull(2)) null else c.getString(2),
            depth = c.getInt(3),
            title = c.getString(4),
            steps = parseSteps(c.getString(5)),
            completed = c.getInt(6) != 0,
            elapsedMinutes = c.getInt(7),
            linkedEventSeq = if (c.isNull(8)) null else c.getLong(8),
            linkedEventTitle = if (c.isNull(9)) null else c.getString(9),
            orderIndex = c.getInt(10),
            createdAtMillis = c.getLong(11)
        )
    }

    fun addNode(
        chainId: String,
        parentId: String? = null,
        title: String,
        linkedEventSeq: Long? = null,
        linkedEventTitle: String? = null
    ): FocusNode {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "任务标题不能为空" }
        val parent = parentId?.let { getNode(it) ?: error("父节点不存在") }
        val depth = if (parent == null) 0 else parent.depth + 1
        require(depth <= FocusNode.MAX_DEPTH) { "专注链最多支持 4 层结构" }
        val siblingsCount = readableDatabase.rawQuery(
            if (parentId == null) "SELECT COUNT(*) FROM focus_nodes WHERE chain_id=? AND parent_id IS NULL"
            else "SELECT COUNT(*) FROM focus_nodes WHERE chain_id=? AND parent_id=?",
            if (parentId == null) arrayOf(chainId) else arrayOf(chainId, parentId)
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

        val node = FocusNode(
            chainId = chainId,
            parentId = parentId,
            depth = depth,
            title = cleanTitle,
            linkedEventSeq = linkedEventSeq,
            linkedEventTitle = linkedEventTitle,
            orderIndex = siblingsCount
        )
        writableDatabase.insertOrThrow("focus_nodes", null, ContentValues().apply {
            put("id", node.id)
            put("chain_id", node.chainId)
            put("parent_id", node.parentId)
            put("depth", node.depth)
            put("title", node.title)
            put("steps_json", encodeSteps(node.steps))
            put("completed", 0)
            put("elapsed_minutes", 0)
            if (node.linkedEventSeq != null) put("linked_event_seq", node.linkedEventSeq)
            else putNull("linked_event_seq")
            put("linked_event_title", node.linkedEventTitle)
            put("order_index", node.orderIndex)
            put("created_ms", node.createdAtMillis)
        })
        touchChain(chainId)
        return node
    }

    fun addStep(nodeId: String, stepTitle: String): FocusNode? {
        val clean = stepTitle.trim()
        if (clean.isEmpty()) return null
        val node = getNode(nodeId) ?: return null
        val updated = node.copy(steps = node.steps + FocusStep(title = clean))
        updateNodeSteps(updated)
        return updated
    }

    fun toggleStep(nodeId: String, stepId: String): FocusNode? {
        val node = getNode(nodeId) ?: return null
        val updated = node.copy(
            steps = node.steps.map { if (it.id == stepId) it.copy(done = !it.done) else it }
        )
        updateNodeSteps(updated)
        return updated
    }

    fun setNodeCompleted(nodeId: String, completed: Boolean) {
        val node = getNode(nodeId) ?: return
        writableDatabase.update(
            "focus_nodes",
            ContentValues().apply { put("completed", if (completed) 1 else 0) },
            "id=?",
            arrayOf(nodeId)
        )
        touchChain(node.chainId)
    }

    fun addNodeMinutes(nodeId: String, deltaMinutes: Int) {
        if (deltaMinutes <= 0) return
        val node = getNode(nodeId) ?: return
        writableDatabase.update(
            "focus_nodes",
            ContentValues().apply { put("elapsed_minutes", node.elapsedMinutes + deltaMinutes) },
            "id=?",
            arrayOf(nodeId)
        )
        touchChain(node.chainId)
    }

    fun deleteNodeSubtree(nodeId: String) {
        val root = getNode(nodeId) ?: return
        val all = nodesForChain(root.chainId)
        val toDelete = mutableSetOf(nodeId)
        var changed = true
        while (changed) {
            changed = false
            for (n in all) {
                if (n.parentId in toDelete && n.id !in toDelete) {
                    toDelete += n.id
                    changed = true
                }
            }
        }
        val db = writableDatabase
        db.beginTransaction()
        try {
            toDelete.forEach { id -> db.delete("focus_nodes", "id=?", arrayOf(id)) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        touchChain(root.chainId)
    }

    // --- Daily Check-Ins ------------------------------------------------------------------------

    fun createCheckIn(title: String, targetMinutes: Int = 25): DailyCheckIn {
        val clean = title.trim()
        require(clean.isNotEmpty()) { "打卡项名称不能为空" }
        val normalizedTarget = targetMinutes.coerceIn(5, 180)
        val item = DailyCheckIn(title = clean, targetMinutes = normalizedTarget)
        writableDatabase.insertOrThrow("daily_checkins", null, ContentValues().apply {
            put("id", item.id)
            put("title", item.title)
            put("target_minutes", item.targetMinutes)
            put("archived", 0)
            put("created_ms", item.createdAtMillis)
        })
        return item
    }

    fun listCheckIns(today: LocalDate = LocalDate.now()): List<DailyCheckIn> {
        val logsById = mutableMapOf<String, MutableMap<LocalDate, Int>>()
        readableDatabase.rawQuery(
            "SELECT checkin_id,date_iso,minutes FROM checkin_logs WHERE minutes > 0",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val date = runCatching { LocalDate.parse(c.getString(1)) }.getOrNull() ?: continue
                val mins = c.getInt(2)
                logsById.getOrPut(id) { mutableMapOf() }[date] = mins
            }
        }
        return readableDatabase.rawQuery(
            "SELECT id,title,target_minutes,archived,created_ms FROM daily_checkins WHERE archived=0 ORDER BY created_ms ASC",
            null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val target = c.getInt(2)
                    val logs = logsById[id].orEmpty()
                    val todayMins = logs[today] ?: 0
                    val completedDates = logs.filterValues { it >= target.coerceAtLeast(5) }.keys
                    add(
                        DailyCheckIn(
                            id = id,
                            title = c.getString(1),
                            targetMinutes = target,
                            todayMinutes = todayMins,
                            streakDays = FocusTimerEngine.computeStreak(completedDates, today),
                            last7Days = FocusTimerEngine.last7DaysMask(completedDates, today),
                            archived = c.getInt(3) != 0,
                            createdAtMillis = c.getLong(4)
                        )
                    )
                }
            }
        }
    }

    /** Adds or subtracts minutes for a check-in on [date]; supports instant Undo rollback. */
    fun adjustCheckInMinutes(checkInId: String, date: LocalDate, deltaMinutes: Int): Int {
        val key = date.toString()
        val current = readableDatabase.rawQuery(
            "SELECT minutes FROM checkin_logs WHERE checkin_id=? AND date_iso=?",
            arrayOf(checkInId, key)
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        val next = (current + deltaMinutes).coerceAtLeast(0)
        if (next == 0) {
            writableDatabase.delete("checkin_logs", "checkin_id=? AND date_iso=?", arrayOf(checkInId, key))
        } else {
            writableDatabase.insertWithOnConflict(
                "checkin_logs",
                null,
                ContentValues().apply {
                    put("checkin_id", checkInId)
                    put("date_iso", key)
                    put("minutes", next)
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
        }
        return next
    }

    fun deleteCheckIn(checkInId: String) {
        writableDatabase.update(
            "daily_checkins",
            ContentValues().apply { put("archived", 1) },
            "id=?",
            arrayOf(checkInId)
        )
    }

    // --- Focus Sessions -------------------------------------------------------------------------

    fun recordSession(session: FocusSessionRecord, zone: ZoneId = ZoneId.systemDefault()) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insertOrThrow("focus_sessions", null, ContentValues().apply {
                put("id", session.id)
                put("started_ms", session.startedAtMillis)
                put("ended_ms", session.endedAtMillis)
                put("duration_minutes", session.durationMinutes.coerceAtLeast(1))
                put("mode", session.mode.name)
                put("title", session.title)
                put("node_id", session.nodeId)
                put("checkin_id", session.checkInId)
                if (session.linkedEventSeq != null) put("linked_event_seq", session.linkedEventSeq)
                else putNull("linked_event_seq")
                put("completed", if (session.completed) 1 else 0)
                put("reflection", session.reflection.take(300))
            })
            if (session.nodeId != null) {
                addNodeMinutes(session.nodeId, session.durationMinutes)
            }
            if (session.checkInId != null) {
                val day = Instant.ofEpochMilli(session.endedAtMillis).atZone(zone).toLocalDate()
                adjustCheckInMinutes(session.checkInId, day, session.durationMinutes)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun recentSessions(limit: Int = 30): List<FocusSessionRecord> = readableDatabase.rawQuery(
        """SELECT id,started_ms,ended_ms,duration_minutes,mode,title,node_id,checkin_id,
                  linked_event_seq,completed,reflection
           FROM focus_sessions ORDER BY ended_ms DESC LIMIT ?""",
        arrayOf(limit.toString())
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    FocusSessionRecord(
                        id = c.getString(0),
                        startedAtMillis = c.getLong(1),
                        endedAtMillis = c.getLong(2),
                        durationMinutes = c.getInt(3),
                        mode = runCatching { FocusTimerMode.valueOf(c.getString(4)) }
                            .getOrDefault(FocusTimerMode.SCOUT),
                        title = c.getString(5),
                        nodeId = if (c.isNull(6)) null else c.getString(6),
                        checkInId = if (c.isNull(7)) null else c.getString(7),
                        linkedEventSeq = if (c.isNull(8)) null else c.getLong(8),
                        completed = c.getInt(9) != 0,
                        reflection = c.getString(10).orEmpty()
                    )
                )
            }
        }
    }

    fun todayFocusMinutes(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Int {
        val from = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(duration_minutes), 0) FROM focus_sessions WHERE ended_ms >= ? AND ended_ms < ?",
            arrayOf(from.toString(), to.toString())
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    fun overview(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): FocusOverviewSnapshot {
        val checkIns = listCheckIns(today)
        return FocusOverviewSnapshot(
            todayMinutes = todayFocusMinutes(today, zone),
            bestStreak = checkIns.maxOfOrNull { it.streakDays } ?: 0,
            activeChainTitle = activeChain()?.title,
            completedCheckInsToday = checkIns.count { it.completedToday },
            totalCheckIns = checkIns.size,
            today = today
        )
    }

    // --- Helpers --------------------------------------------------------------------------------

    private fun updateNodeSteps(node: FocusNode) {
        writableDatabase.update(
            "focus_nodes",
            ContentValues().apply { put("steps_json", encodeSteps(node.steps)) },
            "id=?",
            arrayOf(node.id)
        )
        touchChain(node.chainId)
    }

    private fun touchChain(chainId: String) {
        writableDatabase.update(
            "focus_chains",
            ContentValues().apply { put("updated_ms", System.currentTimeMillis()) },
            "id=?",
            arrayOf(chainId)
        )
    }

    private fun readChain(c: android.database.Cursor) = FocusChain(
        id = c.getString(0),
        title = c.getString(1),
        status = runCatching { ChainStatus.valueOf(c.getString(2)) }.getOrDefault(ChainStatus.ACTIVE),
        createdAtMillis = c.getLong(3),
        updatedAtMillis = c.getLong(4)
    )

    private fun encodeSteps(steps: List<FocusStep>): String = JSONArray().apply {
        steps.forEach { s ->
            put(JSONObject().put("id", s.id).put("title", s.title).put("done", s.done))
        }
    }.toString()

    private fun parseSteps(raw: String?): List<FocusStep> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                FocusStep(
                    id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                    title = obj.optString("title"),
                    done = obj.optBoolean("done", false)
                )
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        const val DATABASE_NAME = "powerfocus_focus.db"
        const val VERSION = 1

        @Volatile
        private var instance: FocusStore? = null

        fun get(context: Context): FocusStore = instance ?: synchronized(this) {
            instance ?: FocusStore(context.applicationContext).also { instance = it }
        }
    }
}
