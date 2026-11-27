package com.example.m3uplayer.data

import java.io.*

object CatalogBinaryCache {

    private const val VERSION = 1

    private fun writeString(out: DataOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        out.writeInt(bytes.size)
        out.write(bytes)
    }

    private fun readString(input: DataInputStream): String {
        val size = input.readInt()
        require(size in 0..4_000_000)
        val bytes = ByteArray(size)
        input.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    fun save(file: File, channels: List<Channel>) {
        val temp = File(file.parentFile, file.name + ".tmp")

        try {
            DataOutputStream(
                BufferedOutputStream(temp.outputStream(), 65536)
            ).use { out ->
                out.writeInt(VERSION)
                out.writeInt(channels.size)

                for (ch in channels) {
                    writeString(out, ch.id)
                    writeString(out, ch.name)
                    writeString(out, ch.url)
                    writeString(out, ch.logo.orEmpty())
                    writeString(out, ch.group)
                }
            }

            check(temp.renameTo(file))
        } finally {
            temp.delete()
        }
    }

    fun load(file: File): List<Channel>? {
        if (!file.exists()) return null

        return try {
            DataInputStream(
                BufferedInputStream(file.inputStream(), 65536)
            ).use { input ->
                require(input.readInt() == VERSION)

                val count = input.readInt()
                require(count in 0..1_000_000)

                List(count) {
                    Channel(
                        id = readString(input),
                        name = readString(input),
                        url = readString(input),
                        logo = readString(input).ifEmpty { null },
                        group = readString(input)
                    )
                }
            }
        } catch (e: Exception) {
            null
        }
    }
}
