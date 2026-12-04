package com.example.cardguesser.data

import cardguesser.shared.generated.resources.Res
import com.example.cardguesser.net.SERVER_URL
import com.example.cardguesser.net.httpClient
import com.example.cardguesser.platform.SettingsStore
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.MissingResourceException

/**
 * The word lists. Each build carries its own copy (`files/words_<lang>.json`), so the game always works
 * offline. Lists published from the studio since then are downloaded at launch and kept on the device;
 * whichever copy has the newest `updated` time is the one played.
 */
object CategoryRepository {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): List<Category> = parseFile(text).playable()

    private fun parseFile(text: String): WordFile = json.decodeFromString<WordFile>(text)

    private fun WordFile.playable() = categories.filter { it.entries.isNotEmpty() }

    /** The newest list available without the network: the downloaded one if it's newer than the build's. */
    suspend fun load(language: AppLanguage, store: SettingsStore): List<Category> = newestLocal(language, store).playable()

    /**
     * Asks the server for a list newer than the one in use. Returns its categories when one was downloaded
     * (and saved for next time), or null when there's nothing newer, no connection, or the download was broken.
     */
    suspend fun refresh(language: AppLanguage, store: SettingsStore): List<Category>? {
        if (SERVER_URL.isBlank()) return null
        val current = newestLocal(language, store)
        return try {
            val response = httpClient.get("$SERVER_URL/words/${language.code}") { parameter("since", current.updated) }
            if (response.status.value != 200) return null
            val text = response.bodyAsText()
            val file = parseFile(text)
            // Only keep something that is really a newer, playable list in this language.
            if (file.language != language.code || file.updated <= current.updated || file.playable().isEmpty()) return null
            store.putString(cacheKey(language), text)
            file.playable()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Throwable) {  // offline, server trouble, or a list this version can't read
            null
        }
    }

    private suspend fun newestLocal(language: AppLanguage, store: SettingsStore): WordFile {
        val bundled = bundled(language)
        val cached = store.getString(cacheKey(language), "").takeIf { it.isNotBlank() }
            ?.let { runCatching { parseFile(it) }.getOrNull() }
        return if (cached != null && cached.updated > bundled.updated && cached.playable().isNotEmpty()) cached else bundled
    }

    /** The build's own list of [language], falling back to English if that file is missing. */
    @OptIn(ExperimentalResourceApi::class)
    private suspend fun bundled(language: AppLanguage): WordFile {
        val bytes = try {
            Res.readBytes(wordFile(language))
        } catch (e: MissingResourceException) {
            Res.readBytes(wordFile(AppLanguage.default))
        }
        return parseFile(bytes.decodeToString())
    }

    private fun cacheKey(language: AppLanguage) = "words_cache_${language.code}"

    private fun wordFile(language: AppLanguage) = "files/words_${language.code}.json"
}
