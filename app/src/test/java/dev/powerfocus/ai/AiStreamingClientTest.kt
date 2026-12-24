package dev.powerfocus.ai

import dev.powerfulcalendar.ai.AiChatMessage
import dev.powerfulcalendar.ai.AiSettings
import dev.powerfocus.focus.DailyCheckIn
import dev.powerfocus.focus.FocusChain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AiStreamingClientTest {
    @Test
    fun resolvesOpenAiCompatibleEndpointsCleanly() {
        assertEquals(
            "https://api.example.com/v1/chat/completions",
            AiStreamingClient.resolveEndpoint("https://api.example.com")
        )
        assertEquals(
            "https://api.example.com/v1/chat/completions",
            AiStreamingClient.resolveEndpoint("https://api.example.com/v1/")
        )
        assertEquals(
            "https://api.example.com/v1/chat/completions",
            AiStreamingClient.resolveEndpoint("https://api.example.com/v1/chat/completions")
        )
    }

    @Test
    fun parsesStreamingSseAndNonStreamJson() {
        val sse = """{"choices":[{"delta":{"content":"你好"}}]}"""
        assertEquals("你好", AiStreamingClient.parseSseDelta(sse))

        val plain = """{"choices":[{"message":{"content":"完整回答"}}]}"""
        assertEquals("完整回答", AiStreamingClient.extractNonStreamContent(plain))
    }

    @Test
    fun wrapsLocalContextInUserDataAndCapsImagesAtThree() {
        val client = AiStreamingClient(
            AiSettings(endpoint = "https://api.example.com/v1", model = "gpt-4o", apiKey = "k", enabled = true, shareContext = true)
        )
        val payload = client.buildRequestPayload(
            history = listOf(AiChatMessage(role = "user", content = "帮我看下图片")),
            imageDataUris = listOf("data:image/jpeg;base64,1", "data:image/jpeg;base64,2", "data:image/jpeg;base64,3", "data:image/jpeg;base64,4"),
            contextSnapshot = LocalContextSnapshot(
                activeChain = FocusChain(title = "毕业设计"),
                checkIns = listOf(DailyCheckIn(title = "英语", todayMinutes = 10, targetMinutes = 25, streakDays = 4)),
                todayFocusMinutes = 35
            )
        )
        val messages = payload.getJSONArray("messages")
        // system + user_data snapshot + actual user message
        assertEquals(3, messages.length())
        val snapshotContent = messages.getJSONObject(1).getString("content")
        assertTrue(snapshotContent.contains("<user_data>"))
        assertTrue(snapshotContent.contains("</user_data>"))
        assertTrue(snapshotContent.contains("毕业设计"))

        val lastContent = messages.getJSONObject(2).getJSONArray("content")
        // 1 text + max 3 images = 4 items
        assertEquals(4, lastContent.length())
    }
}
