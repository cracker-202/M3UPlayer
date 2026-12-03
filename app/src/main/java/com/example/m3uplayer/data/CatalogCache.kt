package com.example.m3uplayer.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

class CatalogCache(
    private val context: Context,
    private val client: OkHttpClient
) {
    private val file = File(
        context.filesDir,
        "zorrillo_catalog_v7.m3u"
    )

    private val ttl = 24 * 60 * 60 * 1000L
    // El ViewModel conserva las películas y series clasificadas.
    // Evitamos duplicar el catálogo completo en memoria.


    suspend fun installUpdate(temp: File) =
        withContext(Dispatchers.IO) {

            require(temp.exists() && temp.length() > 0)
            require(temp.parentFile == file.parentFile)

            val binary = File(
                file.parentFile,
                "zorrillo_catalog_v7.bin"
            )

            if (binary.exists() && !binary.delete()) {
                throw PlaylistException(
                    "No se pudo invalidar la cache"
                )
            }

            android.system.Os.rename(
                temp.absolutePath,
                file.absolutePath
            )
        }

    suspend fun needsRefresh(): Boolean =
        withContext(Dispatchers.IO) {
            !file.exists() ||
                System.currentTimeMillis() - file.lastModified() !in 0 until ttl
        }

    suspend fun load(
        source: String,
        preferCached: Boolean = false
    ): List<Channel> =
        withContext(Dispatchers.IO) {

            if (source == "asset:///catalogo.m3u" && !file.exists()) {
                val temp = File(file.parentFile, "catalogo_v7.tmp")
                try {
                    context.assets.open("catalogo.m3u").use { input ->
                        temp.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    if (!temp.renameTo(file)) {
                        throw PlaylistException("Error al guardar catalogo")
                    }
                } finally {
                    if (temp.exists()) temp.delete()
                }
            }

            val fresh = file.exists() &&
                System.currentTimeMillis() -
                file.lastModified() in 0 until ttl

            if (source != "asset:///catalogo.m3u" && !fresh && !(preferCached && file.exists())) {
                try {
                    val request = Request.Builder()
                        .url(source)
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw PlaylistException(
                                "Error HTTP ${response.code}"
                            )
                        }

                        val body = response.body
                            ?: throw PlaylistException("Catalogo vacio")

                        val temp = File(
                            file.parentFile,
                            "${file.name}.tmp"
                        )

                        try {
                            body.byteStream().use { input ->
                                temp.outputStream().use { output ->
                                    input.copyTo(output)
                                }
                            }

                            val valid = temp.bufferedReader().use { reader ->
                                reader.readLine()
                                    ?.trim()
                                    ?.trimStart('\uFEFF')
                                    ?.startsWith("#EXTM3U", ignoreCase = true) == true
                            }

                            if (!valid) {
                                throw PlaylistException("Formato M3U invalido")
                            }

                            if (!temp.renameTo(file)) {
                                throw PlaylistException("No se pudo guardar el catalogo")
                            }
                        } finally {
                            if (temp.exists()) temp.delete()
                        }
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    if (!file.exists()) throw e
                }
            }

            val binary = File(
                file.parentFile,
                "zorrillo_catalog_v7.bin"
            )

            if (binary.exists() &&
                binary.lastModified() >= file.lastModified()
            ) {
                CatalogBinaryCache.load(binary)?.let {
                    return@withContext it
                }
            }

            val catalog = file.bufferedReader().use { reader ->
                M3uParser.parseLines(reader.lineSequence())
            }

            try {
                CatalogBinaryCache.save(binary, catalog)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }

            catalog
        }
}
