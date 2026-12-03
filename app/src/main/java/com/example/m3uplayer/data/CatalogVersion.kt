package com.example.m3uplayer.data

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

class CatalogVersion(context: Context) {

    private val prefs = context.getSharedPreferences(
        "zorrillo_catalog_updates_v7",
        Context.MODE_PRIVATE
    )

    private val file = File(
        context.filesDir,
        "zorrillo_catalog_v7.m3u"
    )

    fun isInstalled(manifest: JSONObject): Boolean {
        if (!file.exists()) return false

        if (file.length() != manifest.getLong("size")) {
            return false
        }

        val digest = MessageDigest.getInstance("SHA-256")

        file.inputStream().use { input ->
            val buffer = ByteArray(65536)

            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                digest.update(buffer, 0, count)
            }
        }

        val hash = digest.digest().joinToString("") {
            "%02x".format(it.toInt() and 0xff)
        }

        return hash == manifest.getString("sha256")
    }

    fun installedVersion(): Long =
        prefs.getLong("version", 0L)

    fun save(manifest: JSONObject) {
        prefs.edit()
            .putLong("version", manifest.getLong("version"))
            .putString("sha256", manifest.getString("sha256"))
            .apply()
    }
}
