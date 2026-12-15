package dev.hossain.remotenotify.notifier

import com.google.common.truth.Truth.assertThat
import dev.hossain.remotenotify.data.AlertFormatter
import dev.hossain.remotenotify.data.TelegramConfigDataStore
import dev.hossain.remotenotify.model.DeviceAlert
import dev.hossain.remotenotify.model.RemoteAlert
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TelegramNotificationSenderTest {
    private val telegramConfigDataStore = mockk<TelegramConfigDataStore>()
    private val okHttpClient = mockk<OkHttpClient>()
    private val alertFormatter = AlertFormatter()

    private lateinit var sender: TelegramNotificationSender

    @Before
    fun setUp() {
        sender =
            TelegramNotificationSender(
                telegramConfigDataStore = telegramConfigDataStore,
                okHttpClient = okHttpClient,
                alertFormatter = alertFormatter,
            )
        every { telegramConfigDataStore.botToken } returns flowOf(TEST_BOT_TOKEN)
        every { telegramConfigDataStore.chatId } returns flowOf(TEST_CHAT_ID)
    }

    @Test
    fun `sendNotification posts valid json with escaped extended text`() =
        runTest {
            // Fixed message avoids comparing two time-dependent AlertFormatter outputs.
            val fixedMessage =
                "ℹ️ Status Report: Battery\n\n" +
                    "📱 Device: Google Pixel 7\n" +
                    "🕒 Reported on: Tuesday, Dec 15, 2026 at 05:00:00"
            val alert = RemoteAlert.BatteryAlert(batteryPercentage = 20, currentBatteryLevel = 10)
            val mockFormatter = mockk<AlertFormatter>()
            every { mockFormatter.format(alert, DeviceAlert.FormatType.EXTENDED_TEXT) } returns fixedMessage
            val fixedSender =
                TelegramNotificationSender(
                    telegramConfigDataStore = telegramConfigDataStore,
                    okHttpClient = okHttpClient,
                    alertFormatter = mockFormatter,
                )
            val requestSlot = slot<Request>()
            val call = mockk<Call>()

            every { okHttpClient.newCall(capture(requestSlot)) } returns call
            every { call.execute() } returns response(code = 200, message = "OK")

            val result = fixedSender.sendNotification(alert)

            assertThat(result).isTrue()
            coVerify(exactly = 1) { mockFormatter.format(alert, DeviceAlert.FormatType.EXTENDED_TEXT) }
            val request = requestSlot.captured
            assertThat(request.method).isEqualTo("POST")
            assertThat(request.url.toString()).isEqualTo("https://api.telegram.org/bot$TEST_BOT_TOKEN/sendMessage")
            assertThat(request.body?.contentType().toString()).isEqualTo("application/json; charset=utf-8")

            val payload = request.bodyText()
            // Extended text contains literal newlines and emoji; they must be JSON-escaped.
            assertThat(payload).contains("\\n")
            assertThat(payload).doesNotContain("\n")
            val json = Json.parseToJsonElement(payload).jsonObject
            assertThat(json["chat_id"]?.jsonPrimitive?.content).isEqualTo(TEST_CHAT_ID)
            assertThat(json["text"]?.jsonPrimitive?.content).isEqualTo(fixedMessage)
        }

    @Test
    fun `sendNotification round-trips quotes backslashes and newlines in message text`() =
        runTest {
            val trickyMessage = "Battery \"critical\" \\ line1\nline2 🪫 \t tab"
            val alert = RemoteAlert.BatteryAlert(batteryPercentage = 20)
            val mockFormatter = mockk<AlertFormatter>()
            every { mockFormatter.format(alert, DeviceAlert.FormatType.EXTENDED_TEXT) } returns trickyMessage
            val trickySender =
                TelegramNotificationSender(
                    telegramConfigDataStore = telegramConfigDataStore,
                    okHttpClient = okHttpClient,
                    alertFormatter = mockFormatter,
                )
            val requestSlot = slot<Request>()
            val call = mockk<Call>()
            every { okHttpClient.newCall(capture(requestSlot)) } returns call
            every { call.execute() } returns response(code = 200, message = "OK")

            val result = trickySender.sendNotification(alert)

            assertThat(result).isTrue()
            coVerify(exactly = 1) { mockFormatter.format(alert, DeviceAlert.FormatType.EXTENDED_TEXT) }
            val json = Json.parseToJsonElement(requestSlot.captured.bodyText()).jsonObject
            assertThat(json["text"]?.jsonPrimitive?.content).isEqualTo(trickyMessage)
        }

    @Test
    fun `sendNotification returns false for unsuccessful response`() =
        runTest {
            val call = mockk<Call>()
            every { okHttpClient.newCall(any()) } returns call
            every { call.execute() } returns response(code = 500, message = "Server Error")

            val result = sender.sendNotification(RemoteAlert.BatteryAlert(batteryPercentage = 20))

            assertThat(result).isFalse()
        }

    private fun Request.bodyText(): String {
        val buffer = Buffer()
        requireNotNull(body).writeTo(buffer)
        return buffer.readUtf8()
    }

    private fun response(
        code: Int,
        message: String,
    ): Response =
        Response
            .Builder()
            .request(Request.Builder().url("https://api.telegram.org/bot$TEST_BOT_TOKEN/sendMessage").build())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(message)
            .build()

    private companion object {
        const val TEST_BOT_TOKEN = "123456:ABCDEF1234ghIkl-zyx57W2v1u123ew11"
        const val TEST_CHAT_ID = "123456789"
    }
}
