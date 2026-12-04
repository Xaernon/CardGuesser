package com.example.cardguesser.net

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout

/**
 * The game's Cloudflare Worker (/report-worker): receives word reports and serves the word lists
 * published from the studio. Empty turns both off (reports stay queued, the bundled words are used).
 */
const val SERVER_URL = "https://cardguesser-reports.cardguesser.workers.dev"

/** One client for the whole app; the platform's engine (OkHttp, Darwin, browser fetch) is picked automatically. */
internal val httpClient by lazy {
    HttpClient {
        install(HttpTimeout) {
            requestTimeoutMillis = 20_000
            connectTimeoutMillis = 10_000
        }
        expectSuccess = false
    }
}
