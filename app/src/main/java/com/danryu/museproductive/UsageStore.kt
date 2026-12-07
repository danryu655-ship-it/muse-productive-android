package com.danryu.museproductive

import android.content.Context
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Statistik pemakaian lokal: kapan tiap akun terakhir dibuka, berapa kali
 * dibuka, dan hitungan buka per hari (7 hari terakhir). Data ini HANYA
 * dari pemakaian aplikasi ini di HP ini — bukan data pemakaian Muse
 * (kuota/token akun tidak bisa dibaca aplikasi).
 */
data class MemberUsage(
    val lastOpenedAt: Long = 0L,
    val totalOpens: Int = 0,
    val byDay: Map<String, Int> = emptyMap()
)

data class UsageData(
    val members: Map<String, MemberUsage> = emptyMap()
)

class UsageStore(context: Context) {
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()
    private val file: File = File(context.filesDir, FILE_NAME)
    private val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    @Synchronized
    fun load(): UsageData {
        return try {
            val raw = file.readText(Charsets.UTF_8)
            gson.fromJson(raw, UsageData::class.java) ?: UsageData()
        } catch (e: Exception) {
            UsageData()
        }
    }

    @Synchronized
    fun recordOpen(memberId: Long) {
        val now = System.currentTimeMillis()
        val today = dayFmt.format(Date(now))
        val data = load()
        val key = memberId.toString()
        val lama = data.members[key] ?: MemberUsage()
        val byDay = lama.byDay.toMutableMap()
        byDay[today] = (byDay[today] ?: 0) + 1
        // Simpan 7 hari terakhir saja.
        val batas = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
        val byDayBaru = byDay.filter { (hari, _) ->
            try { dayFmt.parse(hari)?.time ?: 0L >= batas } catch (e: Exception) { false }
        }
        val baru = lama.copy(lastOpenedAt = now, totalOpens = lama.totalOpens + 1, byDay = byDayBaru)
        val membersBaru = data.members.toMutableMap()
        membersBaru[key] = baru
        save(UsageData(membersBaru))
    }

    private fun save(data: UsageData) {
        try {
            val tmp = File(file.parent, "$FILE_NAME.tmp")
            tmp.writeText(gson.toJson(data), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        } catch (e: Exception) { }
    }

    companion object {
        const val FILE_NAME = "muse-multiverse-usage.json"
    }
}
