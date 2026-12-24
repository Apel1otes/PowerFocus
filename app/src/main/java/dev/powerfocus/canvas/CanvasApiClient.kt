package dev.powerfocus.canvas

import org.json.JSONArray
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/**
 * Lightweight Canvas LMS REST API v1 client (zero third-party HTTP dependency).
 */
class CanvasApiClient(
    private val baseUrl: String,
    private val apiToken: String,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 25_000
) {
    fun fetchActiveCourses(): List<CanvasCourse> {
        val root = CanvasConfigStore.normalizeBaseUrl(baseUrl)
        require(root.isNotBlank()) { "Canvas 地址不能为空" }
        val json = getJsonArray("$root/api/v1/courses?enrollment_state=active&per_page=50")
        return buildList {
            for (i in 0 until json.length()) {
                val obj = json.optJSONObject(i) ?: continue
                val id = obj.optLong("id", -1L)
                val name = obj.optString("name").trim()
                if (id > 0L && name.isNotEmpty()) {
                    add(CanvasCourse(id = id, name = name, courseCode = obj.optString("course_code").trim()))
                }
            }
        }
    }

    fun fetchUpcomingAssignments(
        courses: List<CanvasCourse>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<CanvasAssignment> {
        val root = CanvasConfigStore.normalizeBaseUrl(baseUrl)
        val cutoffMillis = nowMillis - 30L * 24 * 60 * 60 * 1000L
        val out = mutableListOf<CanvasAssignment>()
        for (course in courses) {
            val url = "$root/api/v1/courses/${course.id}/assignments?per_page=50&order_by=due_at&include[]=submission"
            val array = runCatching { getJsonArray(url) }.getOrNull() ?: continue
            out += parseAssignmentsJson(course, array, cutoffMillis)
        }
        return out.sortedBy { it.dueAtMillis }
    }

    private fun getJsonArray(endpoint: String): JSONArray {
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            setRequestProperty("Authorization", "Bearer ${apiToken.trim()}")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Canvas HTTP $code：${body.take(160)}")
            }
            return JSONArray(body)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        internal fun parseAssignmentsJson(
            course: CanvasCourse,
            array: JSONArray,
            cutoffMillis: Long
        ): List<CanvasAssignment> = buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optLong("id", -1L)
                val title = obj.optString("name").trim()
                val dueRaw = obj.optString("due_at").trim()
                if (id <= 0L || title.isEmpty() || dueRaw.isEmpty() || dueRaw == "null") continue
                val dueMillis = runCatching { Instant.parse(dueRaw).toEpochMilli() }.getOrNull() ?: continue
                if (dueMillis < cutoffMillis) continue
                val submission = obj.optJSONObject("submission")
                val state = submission?.optString("workflow_state").orEmpty()
                val submitted = state in setOf("submitted", "graded", "pending_review")
                add(
                    CanvasAssignment(
                        courseId = course.id,
                        courseName = course.courseCode.ifBlank { course.name },
                        assignmentId = id,
                        title = title,
                        dueAtMillis = dueMillis,
                        htmlUrl = obj.optString("html_url").trim(),
                        submitted = submitted
                    )
                )
            }
        }
    }
}
