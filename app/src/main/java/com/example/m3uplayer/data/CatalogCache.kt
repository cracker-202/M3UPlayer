package com.example.m3uplayer.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class CatalogCache(
    context: Context
) {
    private val file = File(
        context.filesDir,
        "zorrillo_catalog_v7.m3u"
    )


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

    // The authenticated updater owns all catalog downloads.
    suspend fun readInstalled(): List<Channel> =
        withContext(Dispatchers.IO) {
            if (!file.isFile || file.length() == 0L) return@withContext emptyList()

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

