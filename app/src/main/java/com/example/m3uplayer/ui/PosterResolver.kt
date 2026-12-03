package com.example.m3uplayer.ui

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import com.example.m3uplayer.security.DeviceActivation

object PosterResolver {

    private data class Entry(
        val url: String,
        val expires: Long
    )

    private val urls = ConcurrentHashMap<String, Entry>()
    private val limiter = Semaphore(2)

    suspend fun resolve(
        context: Context,
        logo: String
    ): String = withContext(Dispatchers.IO) {

        limiter.withPermit {
            val now = System.currentTimeMillis()

            urls[logo]?.let {
                if (it.expires > now) {
                    return@withPermit it.url
                }
            }

            val mid = logo
                .removePrefix("zorrillo://poster/")
                .toLong()

            val url = DeviceActivation
                .authorizeStream(mid, "poster")

            urls[logo] = Entry(
                url,
                now + 30 * 60 * 1000L
            )

            url
        }
    }
}
