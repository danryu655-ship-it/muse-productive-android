package com.danryu.museproductive

import android.content.Context
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import java.io.File

/**
 * Penyimpanan lokal: satu berkas JSON di penyimpanan internal aplikasi.
 * Hanya data aplikasi (nama, peran, riwayat grup, kalibrasi). Kata sandi
 * TIDAK PERNAH disimpan di sini — sesi login hidup di WebView tiap slot.
 * Tulis atomik (tmp + rename) supaya berkas tidak rusak bila aplikasi mati
 * di tengah tulis.
 */
class Store(context: Context) {
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()
    private val file: File = File(context.filesDir, FILE_NAME)
    private val diagDir: File = File(context.filesDir, "diag")

    @Synchronized
    fun load(): AppData {
        return try {
            val raw = file.readText(Charsets.UTF_8)
            val data = gson.fromJson(raw, AppData::class.java)
            require(data != null && data.groups.isNotEmpty())
            data
        } catch (e: Exception) {
            val fresh = AppData()
            save(fresh)
            fresh
        }
    }

    @Synchronized
    fun save(data: AppData) {
        val tmp = File(file.parent, "$FILE_NAME.tmp")
        tmp.writeText(gson.toJson(data), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    /** Tulis berkas diagnostik teks; nama disanitasi ke basename polos. */
    fun writeDiag(name: String, content: String): File? {
        return try {
            val safe = File(name).name.replace(Regex("[^\\w.\\-]+"), "-")
            if (safe.isBlank() || safe == "." || safe == "..") return null
            diagDir.mkdirs()
            val out = File(diagDir, safe)
            out.writeText(content, Charsets.UTF_8)
            out
        } catch (e: Exception) {
            null
        }
    }

    fun nextMessageId(data: AppData): Long =
        (data.messages.maxOfOrNull { it.id } ?: 0L) + 1

    fun nextMemberId(data: AppData): Long =
        (data.members.maxOfOrNull { it.id } ?: 0L) + 1

    fun nextGroupId(data: AppData): Long =
        (data.groups.maxOfOrNull { it.id } ?: 0L) + 1

    companion object {
        const val FILE_NAME = "muse-productive-data.json"
    }
}

/** Samaran token: awalan + titik-titik + 2 huruf terakhir. */
fun samarkanToken(token: String): String {
    if (token.length <= 6) return "••••••"
    return token.take(4) + "••••••" + token.takeLast(2)
}
