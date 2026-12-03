package com.example.cardguesser.report

import com.example.cardguesser.platform.SettingsStore
import com.example.cardguesser.platform.deviceLanguage
import com.example.cardguesser.platform.platformName
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Where reports go: the Cloudflare Worker in /report-worker. Empty keeps reports queued on the phone. */
const val REPORT_URL = "https://cardguesser-reports.cardguesser.workers.dev/report"

/** Sent with reports, so a problem can be traced to a version of the word lists. */
const val APP_VERSION = "1.0"

enum class ReportReason(val id: String) {
    Name("name"),
    Picture("picture"),
    Obscure("obscure"),
    Category("category"),
    Offensive("offensive"),
    Other("other"),
}

const val MAX_REPORT_COMMENT = 200

/**
 * Exactly what leaves the phone. The Worker refuses any other field, so adding one here means
 * adding it there too. Nothing in it identifies the player or the device.
 */
@Serializable
data class WordReport(
    val v: Int = 1,
    val category: String,
    val categoryName: String,
    val gameLanguage: String,
    val deviceLanguage: String,
    val platform: String,
    val appVersion: String,
    val words: List<ReportedWord>,
    val comment: String,
)

@Serializable
data class ReportedWord(val name: String, @SerialName("reason") val reason: String)

fun buildReport(
    categoryId: String,
    categoryName: String,
    gameLanguage: String,
    words: Map<String, ReportReason>,
    comment: String,
) = WordReport(
    category = categoryId,
    categoryName = categoryName.take(80),
    gameLanguage = gameLanguage,
    // Language only, no region ("fr", not "fr-BE"): enough to know who reads the words.
    deviceLanguage = deviceLanguage().substringBefore('-').substringBefore('_').lowercase()
        .takeIf { Regex("[a-z]{2,3}").matches(it) }.orEmpty(),
    platform = platformName,
    appVersion = APP_VERSION,
    words = words.entries.take(30).map { (name, reason) -> ReportedWord(name.take(100), reason.id) },
    comment = comment.trim().take(MAX_REPORT_COMMENT),
)

enum class SendResult {
    Sent,

    /** No connection (or no server yet): kept on the phone and sent on a later launch. */
    Queued,

    /** Too many reports from this connection lately. */
    Limited,

    /** The server refused it; it won't be retried. */
    Refused,
}

/** Sends reports, keeping the ones that couldn't go out (at most [MAX_QUEUED]) until the next launch. */
class ReportSender(private val store: SettingsStore) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    suspend fun send(report: WordReport): SendResult {
        val result = post(report)
        if (result == SendResult.Queued) queue(pending() + report)
        return result
    }

    /** Retries what's waiting. Called once when the app starts. */
    suspend fun flush() {
        val waiting = pending()
        if (waiting.isEmpty()) return
        val left = waiting.filter { post(it) == SendResult.Queued }
        queue(left)
    }

    private suspend fun post(report: WordReport): SendResult {
        if (REPORT_URL.isBlank()) return SendResult.Queued
        return try {
            val status = client.post(REPORT_URL) {
                setBody(TextContent(json.encodeToString(WordReport.serializer(), report), ContentType.Application.Json))
            }.status.value
            when {
                status in 200..299 -> SendResult.Sent
                status == 429 -> SendResult.Limited
                status in 400..499 -> SendResult.Refused
                else -> SendResult.Queued  // server trouble: try again later
            }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Throwable) {  // the web engine throws a JsError, which is not an Exception
            SendResult.Queued
        }
    }

    private fun pending(): List<WordReport> = runCatching {
        val text = store.getString(KEY_PENDING, "")
        if (text.isBlank()) emptyList() else json.decodeFromString<List<WordReport>>(text)
    }.getOrDefault(emptyList())

    private fun queue(reports: List<WordReport>) {
        store.putString(KEY_PENDING, json.encodeToString(reports.takeLast(MAX_QUEUED)))
    }

    private companion object {
        const val KEY_PENDING = "pending_reports"
        const val MAX_QUEUED = 10

        val client by lazy {
            HttpClient {
                install(HttpTimeout) {
                    requestTimeoutMillis = 15_000
                    connectTimeoutMillis = 10_000
                }
                expectSuccess = false
            }
        }
    }
}
