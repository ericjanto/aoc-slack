package ovh.snet.grzybek.aocslack

import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.core.env.SystemEnvironmentPropertySource
import org.springframework.web.reactive.function.client.WebClientResponseException
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class NtfyNotifierTest {
    private lateinit var server: HttpServer
    private lateinit var topicUrl: String
    private val requests = CopyOnWriteArrayList<Request>()
    private val status = AtomicInteger(200)

    @BeforeEach
    fun startServer() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/aoc-test") { exchange ->
            requests.add(Request(
                exchange.requestMethod,
                exchange.requestURI.path,
                exchange.requestHeaders.getFirst("Content-Type"),
                exchange.requestHeaders.getFirst("Title"),
                exchange.requestHeaders.getFirst("Authorization"),
                exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            ))
            val response = "test response".toByteArray()
            exchange.sendResponseHeaders(status.get(), response.size.toLong())
            exchange.responseBody.use { it.write(response) }
            exchange.close()
        }
        server.start()
        topicUrl = "http://127.0.0.1:${server.address.port}/aoc-test"
    }

    @AfterEach
    fun stopServer() {
        server.stop(0)
    }

    @Test
    fun sendsUtf8PlainTextToTheTopic() {
        val message = "1) Zoë \"the best\": 42 points\n2) Anonymous user #123: 7 points 🎉"
        NtfyNotifier(topicUrl).sendMessage("Advent of Code leaderboard", message)

        assertThat(requests).hasSize(1)
        val request = requests.single()
        assertThat(request.method).isEqualTo("POST")
        assertThat(request.path).isEqualTo("/aoc-test")
        assertThat(request.contentType).isEqualTo("text/plain;charset=UTF-8")
        assertThat(request.title).isEqualTo("Advent of Code leaderboard")
        assertThat(request.authorization).isNull()
        assertThat(request.body).isEqualTo(message)
    }

    @Test
    fun wiresNtfyEnvironmentVariablesWithoutAnySlackWebhook() {
        ApplicationContextRunner()
            .withUserConfiguration(NtfyNotifier::class.java)
            .withInitializer { context ->
                context.environment.propertySources.addFirst(SystemEnvironmentPropertySource(
                    "test-env", mapOf("AOC_NTFY_URL" to topicUrl, "AOC_NTFY_TOKEN" to "tk_env_token")
                ))
            }
            .run { context ->
                assertThat(context).hasNotFailed()
                context.getBean(NtfyNotifier::class.java).sendMessage("Env test", "Configured from environment")
            }
        assertThat(requests.single().authorization).isEqualTo("Bearer tk_env_token")
    }

    @Test
    fun sendsBearerTokenForProtectedTopics() {
        NtfyNotifier("$topicUrl/", "tk_test_token").sendMessage("Stars", "A new star 🎉")
        assertThat(requests.single().authorization).isEqualTo("Bearer tk_test_token")
    }

    @Test
    fun doesNotPublishBlankMessages() {
        val notifier = NtfyNotifier(topicUrl)
        notifier.sendMessage("Stars", "")
        notifier.sendMessage("Stars", " \n ")
        assertThat(requests).isEmpty()
    }

    @Test
    fun propagatesHttpErrors() {
        status.set(500)
        assertThatThrownBy { NtfyNotifier(topicUrl).sendMessage("Stars", "New star") }
            .isInstanceOf(WebClientResponseException.InternalServerError::class.java)
        assertThat(requests).hasSize(1)
    }

    @Test
    fun keepsMessagesAtTheByteLimitInOneNotification() {
        val message = "a".repeat(4096)
        NtfyNotifier(topicUrl).sendMessage("Ranking", message)
        assertThat(requests).hasSize(1)
        assertThat(requests.single().title).isEqualTo("Ranking")
        assertThat(requests.single().body).isEqualTo(message)
    }

    @Test
    fun splitsLongUnicodeMessagesWithoutBreakingCharacters() {
        val message = "😀".repeat(1024) + "é"
        NtfyNotifier(topicUrl).sendMessage("Ranking", message)
        assertThat(requests).hasSize(2)
        assertThat(requests.map { it.title }).containsExactly("Ranking (1/2)", "Ranking (2/2)")
        assertThat(requests.map { it.body.toByteArray(Charsets.UTF_8).size }).containsExactly(4096, 2)
        assertThat(requests.joinToString("") { it.body }).isEqualTo(message)
    }

    @Test
    fun prefersLineBoundariesWhenSplittingRankings() {
        val line = "é".repeat(1000) + "\n"
        NtfyNotifier(topicUrl).sendMessage("Ranking", line.repeat(3))
        assertThat(requests).hasSize(2)
        assertThat(requests.map { it.body }).containsExactly(line.repeat(2), line)
    }

    @Test
    fun requiresAFullTopicUrl() {
        listOf("https://ntfy.sh/", "ntfy.sh/aoc", "ftp://ntfy.sh/aoc",
            "$topicUrl?token=secret", "$topicUrl#fragment", "https://user:password@ntfy.sh/aoc").forEach {
            assertThatThrownBy { NtfyNotifier(it) }.isInstanceOf(IllegalArgumentException::class.java)
        }
    }

    private data class Request(
        val method: String,
        val path: String,
        val contentType: String?,
        val title: String?,
        val authorization: String?,
        val body: String
    )
}
