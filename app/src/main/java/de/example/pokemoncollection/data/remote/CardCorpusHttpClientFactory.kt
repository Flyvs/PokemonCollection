package de.example.pokemoncollection.data.remote

import android.content.Context
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl
import de.example.pokemoncollection.data.network.NetworkMonitor

/** Gemeinsame Cache- und Offline-Regeln für CardCorpus-Metadaten und Preise. */
object CardCorpusHttpClientFactory {

    private const val METADATA_CACHE_BYTES = 96L * 1024L * 1024L
    private const val PRICE_CACHE_BYTES = 32L * 1024L * 1024L
    private const val METADATA_MAX_AGE_SECONDS = 7L * 24L * 60L * 60L
    private const val PRICE_MAX_AGE_SECONDS = 6L * 60L * 60L
    private const val HISTORY_MAX_AGE_SECONDS = 7L * 24L * 60L * 60L
    private const val METADATA_MAX_STALE_DAYS = 30
    // Aktuelle Preise dürfen nicht lange veraltet in Room zurückgeschrieben werden.
    // Bis 6 Stunden alte Antworten sind ohnehin noch frisch; danach bleiben die
    // zuletzt dauerhaft gespeicherten Room-Preise maßgeblich.
    private const val PRICE_MAX_STALE_DAYS = 0
    private const val HISTORY_MAX_STALE_DAYS = 30

    fun createMetadataClient(context: Context): OkHttpClient = createClient(
        context = context,
        cacheDirectoryName = "cardcorpus_metadata_http_cache",
        cacheSizeBytes = METADATA_CACHE_BYTES
    )

    fun createPriceClient(context: Context): OkHttpClient = createClient(
        context = context,
        cacheDirectoryName = "cardcorpus_price_http_cache",
        cacheSizeBytes = PRICE_CACHE_BYTES
    )

    private fun createClient(
        context: Context,
        cacheDirectoryName: String,
        cacheSizeBytes: Long
    ): OkHttpClient {
        val cacheDirectory = File(context.cacheDir, cacheDirectoryName).apply {
            if (!exists()) mkdirs()
        }
        val responseCache = Cache(cacheDirectory, cacheSizeBytes)

        return OkHttpClient.Builder()
            .cache(responseCache)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(18, TimeUnit.SECONDS)
            // Ist Android offline oder schlägt ein Netzwerkabruf fehl, wird ein
            // vorhandener, begrenzt veralteter GET-Cacheeintrag verwendet.
            .addInterceptor { chain ->
                val request = chain.request()
                val maxStaleDays = maxStaleDays(request.url)
                val cachedRequest = request.withStaleCache(maxStaleDays)

                if (!NetworkMonitor.hasValidatedInternet(context)) {
                    return@addInterceptor chain.proceed(cachedRequest)
                }

                try {
                    val networkResponse = chain.proceed(request)
                    if (networkResponse.code !in 500..599 &&
                        networkResponse.code != 408 &&
                        networkResponse.code != 429
                    ) {
                        return@addInterceptor networkResponse
                    }

                    // Bei Serverfehlern oder Rate-Limits darf ein vorhandener
                    // Cacheeintrag ebenfalls einspringen.
                    val cachedResponse = try {
                        chain.proceed(cachedRequest)
                    } catch (_: IOException) {
                        null
                    }
                    if (cachedResponse == null || cachedResponse.code == 504) {
                        cachedResponse?.close()
                        networkResponse
                    } else {
                        networkResponse.close()
                        cachedResponse
                    }
                } catch (exception: IOException) {
                    if (chain.call().isCanceled()) throw exception

                    val cachedResponse = chain.proceed(cachedRequest)
                    if (cachedResponse.code == 504) {
                        cachedResponse.close()
                        throw exception
                    }
                    cachedResponse
                }
            }
            // CardCorpus liefert nicht für alle Endpunkte Cache-Control-Header.
            // Erfolgreiche Antworten erhalten deshalb eine passende Lebensdauer.
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                applyCachePolicy(response, chain.request().url)
            }
            .build()
    }

    private fun Request.withStaleCache(maxStaleDays: Int): Request = newBuilder()
        .cacheControl(
            CacheControl.Builder()
                .onlyIfCached()
                .maxStale(maxStaleDays, TimeUnit.DAYS)
                .build()
        )
        .build()

    private fun maxStaleDays(url: HttpUrl): Int = when {
        url.host == "prices.cardcorpus.com" && url.encodedPath.startsWith("/history/") ->
            HISTORY_MAX_STALE_DAYS

        url.host == "prices.cardcorpus.com" -> PRICE_MAX_STALE_DAYS
        else -> METADATA_MAX_STALE_DAYS
    }

    private fun applyCachePolicy(response: Response, url: HttpUrl): Response {
        if (!response.isSuccessful) return response

        // Vorhandene Cache-Regeln des Servers (auch no-cache/private/no-store oder
        // Expires) haben Vorrang. Nur Antworten ohne eigene Vorgabe erhalten
        // unsere Offline-Cache-Lebensdauer.
        if (response.header("Cache-Control") != null || response.header("Expires") != null) {
            return response
        }

        val maxAgeSeconds = when {
            url.host == "prices.cardcorpus.com" && url.encodedPath.startsWith("/history/") ->
                HISTORY_MAX_AGE_SECONDS

            url.host == "prices.cardcorpus.com" -> PRICE_MAX_AGE_SECONDS
            else -> METADATA_MAX_AGE_SECONDS
        }

        return response.newBuilder()
            .header("Cache-Control", "public, max-age=$maxAgeSeconds")
            .build()
    }
}
