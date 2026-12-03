package com.example.m3uplayer.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

class MetadataCache(context: Context) {

    private val appContext = context.applicationContext

    private val cache = AtomicFile(
        File(appContext.filesDir, "smart_metadata.json")
    )

    private val updater = MetadataUpdater(appContext)

    private var currentHash = ""

    private fun hash(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") {
                "%02x".format(it.toInt() and 0xff)
            }
    }

    suspend fun load(): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val bytes = cache.readFully()

                MetadataIndex.load(
                    JSONObject(String(bytes, Charsets.UTF_8))
                )

                currentHash = hash(bytes)
                true
            } catch (e: Exception) {
                false
            }
        }

    suspend fun refresh(): Boolean =
        withContext(Dispatchers.IO) {

            val manifest = updater.check()
            val expectedHash = manifest.getString("sha256")

            if (expectedHash == currentHash) {
                return@withContext false
            }

            val downloaded = updater.download(manifest) {}

            try {
                val bytes = downloaded.readBytes()

                check(hash(bytes) == expectedHash)

                val json = JSONObject(
                    String(bytes, Charsets.UTF_8)
                )

                val output = cache.startWrite()

                try {
                    output.write(bytes)
                    cache.finishWrite(output)
                } catch (e: Throwable) {
                    cache.failWrite(output)
                    throw e
                }

                MetadataIndex.load(json)
                currentHash = expectedHash

                true

            } finally {
                downloaded.delete()
            }
        }
}
