package ovh.snet.grzybek.aocslack

import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import java.net.URI
import java.time.Duration

@Service
class NtfyNotifier(
    @Value("\${aoc.ntfy.url}") private val topicUrl: String,
    @Value("\${aoc.ntfy.token:}") private val token: String = ""
) {
    private val client = WebClient.builder().build()
    private val topicUri = URI.create(topicUrl.trim().trimEnd('/')).also {
        require(it.scheme in listOf("http", "https") && it.host != null &&
            !it.path.isNullOrBlank() && it.rawQuery == null && it.rawFragment == null && it.userInfo == null) {
            "AOC_NTFY_URL must be a full HTTP(S) topic URL, e.g. https://ntfy.sh/your-topic"
        }
    }

    fun sendMessage(title: String, message: String) {
        if (message.isBlank()) return
        val chunks = splitMessage(message)
        chunks.forEachIndexed { index, chunk ->
            val chunkTitle = if (chunks.size > 1) "$title (${index + 1}/${chunks.size})" else title
            client.post()
                .uri(topicUri)
                .contentType(MediaType("text", "plain", Charsets.UTF_8))
                .header("Title", chunkTitle)
                .headers { if (token.isNotBlank()) it.setBearerAuth(token) }
                .bodyValue(chunk)
                .retrieve()
                .toBodilessEntity()
                .block(Duration.ofSeconds(30))
        }
    }

    // ntfy treats messages over 4,096 UTF-8 bytes as attachments. Keep rankings
    // as readable notifications, preferring line boundaries and preserving Unicode.
    private fun splitMessage(message: String): List<String> {
        val chunks = mutableListOf<String>()
        var start = 0
        while (start < message.length) {
            var end = start
            var bytes = 0
            while (end < message.length) {
                val codePoint = message.codePointAt(end)
                val size = when {
                    codePoint <= 0x7F -> 1
                    codePoint <= 0x7FF -> 2
                    codePoint <= 0xFFFF -> 3
                    else -> 4
                }
                if (bytes + size > 4096) break
                bytes += size
                end += Character.charCount(codePoint)
            }
            if (end < message.length) {
                val newline = message.lastIndexOf('\n', end - 1)
                if (newline >= start) end = newline + 1
            }
            chunks.add(message.substring(start, end))
            start = end
        }
        return chunks
    }
}
