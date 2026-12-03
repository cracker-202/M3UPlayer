package com.example.m3uplayer.update

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers\nimport kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class UpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val notes: String
)

object UpdateManager {

    private const val BASE =
        "https://pub-90a35ea33eb044fb83410d8889a780da.r2.dev"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    @Suppress("DEPRECATION")
    fun installedVersion(context: Context): Long {
        val info = context.packageManager
            .getPackageInfo(context.packageName, 0)

        return if (Build.VERSION.SDK_INT >= 28)
            info.longVersionCode
        else info.versionCode.toLong()
    }

    suspend fun check(context: Context): UpdateInfo? =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("$BASE/version.json")
                    .header("Cache-Control", "no-cache")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful)
                        return@withContext null

                    val json = JSONObject(
                        response.body?.string() ?: return@withContext null
                    )

                    val update = UpdateInfo(
                        json.getLong("versionCode"),
                        json.getString("versionName"),
                        json.getString("apkUrl"),
                        json.getString("sha256"),
                        json.optString("notes")
                    )

                    if (!update.apkUrl.startsWith("$BASE/") ||
                        !update.sha256.matches(Regex("[a-fA-F0-9]{64}")))
                        return@withContext null

                    if (update.versionCode > installedVersion(context))
                        update
                    else null
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }

    @Suppress("DEPRECATION")
    private fun verifyApk(
        context: Context,
        file: java.io.File,
        update: UpdateInfo
    ) {
        val pm = context.packageManager

        val archive = pm.getPackageArchiveInfo(
            file.absolutePath,
            android.content.pm.PackageManager.GET_SIGNATURES
        ) ?: error("APK invalida")

        val installed = pm.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_SIGNATURES
        )

        require(archive.packageName == context.packageName) {
            "Aplicacion incorrecta"
        }

        val version = if (Build.VERSION.SDK_INT >= 28)
            archive.longVersionCode
        else archive.versionCode.toLong()

        require(version == update.versionCode &&
            version > installedVersion(context)) {
            "Version incorrecta"
        }

        val original = installed.signatures
            ?.map { it.toCharsString() }?.toSet()

        val incoming = archive.signatures
            ?.map { it.toCharsString() }?.toSet()

        require(!original.isNullOrEmpty() && original == incoming) {
            "Firma digital incorrecta"
        }
    }

    suspend fun download(
        context: Context,
        update: UpdateInfo,
        onProgress: (Int) -> Unit
    ): java.io.File = withContext(Dispatchers.IO) {

        val dir = java.io.File(context.cacheDir, "updates")
        dir.mkdirs()

        val temp = java.io.File(dir, "update.part")
        val apk = java.io.File(dir, "update.apk")

        temp.delete()
        apk.delete()

        val digest = java.security.MessageDigest
            .getInstance("SHA-256")

        try {
            val request = Request.Builder()
                .url(update.apkUrl)
                .build()

            client.newCall(request).execute().use { response ->
                check(response.isSuccessful) {
                    "Error de descarga"
                }

                val body = response.body
                    ?: error("Archivo no disponible")

                val total = body.contentLength()
                val limit = 150L * 1024 * 1024

                require(total <= limit) {
                    "Archivo demasiado grande"
                }

                var received = 0L
                var lastProgress = -1

                body.byteStream().use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(65536)

                        while (true) {
                            kotlinx.coroutines.currentCoroutineContext()
                                .ensureActive()

                            val count = input.read(buffer)
                            if (count < 0) break

                            received += count

                            require(received <= limit) {
                                "Limite de descarga excedido"
                            }

                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)

                            if (total > 0) {
                                val progress =
                                    (received * 100 / total).toInt()

                                if (progress != lastProgress) {
                                    lastProgress = progress
                                    withContext(Dispatchers.Main) {
                                        onProgress(progress)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val hash = digest.digest().joinToString("") {
                "%02x".format(it.toInt() and 255)
            }

            require(hash.equals(update.sha256, true)) {
                "Archivo corrupto o modificado"
            }

            verifyApk(context, temp, update)

            check(temp.renameTo(apk)) {
                "No se pudo guardar la APK"
            }

            withContext(Dispatchers.Main) {
                onProgress(100)
            }

            apk

        } finally {
            temp.delete()
        }
    }
}
