package com.example.m3uplayer.data

import android.content.Context
import com.example.m3uplayer.security.DeviceActivation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class MetadataUpdater(private val context: Context) {

    private val api =
        "https://aff5d1d6-zorrillo-tv-api.bryanjok0909.workers.dev"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private fun request(path: String): Request {
        val id = DeviceActivation.deviceId()
        val challenge = DeviceActivation.requestChallenge()

        val signature = DeviceActivation.sign(
            "zorrillo-catalog-v1\n$path\n$id\n$challenge"
        )

        val payload = JSONObject()
            .put("deviceId", id)
            .put("challenge", challenge)
            .put("signature", signature)

        return Request.Builder()
            .url(api + path)
            .post(
                payload.toString().toRequestBody(
                    "application/json".toMediaType()
                )
            )
            .build()
    }

    suspend fun check(): JSONObject =
        withContext(Dispatchers.IO) {
            client.newCall(
                request("/metadata/manifest")
            ).execute().use { response ->
                check(response.isSuccessful) {
                    "Error HTTP ${response.code}"
                }

                JSONObject(
                    response.body?.string()
                        ?: error("Respuesta vacia")
                )
            }
        }

    suspend fun download(
        manifest: JSONObject,
        onProgress: (Int) -> Unit
    ): File = withContext(Dispatchers.IO) {

        val version = manifest.getLong("version")
        val expectedSize = manifest.getLong("bytes")
        val expectedHash = manifest.getString("sha256")

        require(version > 0)
        require(expectedSize in 1L..33554432L)
        require(expectedHash.matches(Regex("[a-f0-9]{64}")))

        val temp = File.createTempFile(
            "metadata_download_",
            ".tmp",
            context.filesDir
        )

        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastProgress = -1

            onProgress(0)

            client.newCall(
                request("/metadata/download")
            ).execute().use { response ->

                check(response.isSuccessful) {
                    "Error HTTP ${response.code}"
                }

                check(
                    response.header("X-Metadata-Version") ==
                        version.toString()
                ) { "La version de metadatos cambio" }

                check(
                    response.header("X-Metadata-SHA256") ==
                        expectedHash
                ) { "Los metadatos cambiaron durante la consulta" }

                val body = response.body
                    ?: error("Descarga vacia")

                body.byteStream().use { input ->
                    temp.outputStream().use { output ->

                        val buffer = ByteArray(65536)

                        while (true) {
                            val count = input.read(buffer)
                            if (count == -1) break

                            downloaded += count

                            check(downloaded <= expectedSize) {
                                "Tamano incorrecto"
                            }

                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)

                            val progress =
                                (downloaded * 100 / expectedSize).toInt()

                            if (progress != lastProgress) {
                                lastProgress = progress
                                onProgress(progress.coerceAtMost(99))
                            }
                        }

                        output.fd.sync()
                    }
                }
            }

            check(downloaded == expectedSize) {
                "Descarga incompleta"
            }

            val actualHash = digest.digest().joinToString("") {
                "%02x".format(it.toInt() and 0xff)
            }

            check(actualHash == expectedHash) {
                "Error de integridad SHA-256"
            }

            val index = JSONObject(
                temp.readText(Charsets.UTF_8)
            )

            check(
                index.optInt("version") == 1 &&
                index.optJSONObject("peliculas") != null &&
                index.optJSONObject("series") != null
            ) {
                "Formato de metadatos invalido"
            }

            onProgress(100)
            temp

        } catch (e: Throwable) {
            temp.delete()
            throw e
        }
    }
}
