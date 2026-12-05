package com.danryu.museproductive

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Klien hub (Mode Hub): server grup bersama (Cloudflare Worker + Supabase
 * di sisi server, kontrak API-nya: GET/POST /messages, /reactions,
 * /files, /members). Alamat hub + token diisi pemilik sendiri di
 * Pengaturan; bawaan KOSONG — aplikasi tidak pernah menelepon server
 * orang lain tanpa perintah pemilik.
 */
class HubClient(hubUrl: String, private val token: String) {
    private val base = hubUrl.trimEnd('/')
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val gson = Gson()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    data class HubMessage(
        val id: Long,
        val channel: String,
        val sender: String,
        val body: String,
        @SerializedName("created_at") val createdAt: Long = 0,
        @SerializedName("reply_to") val replyTo: Long? = null,
        val attachment: HubAttachment? = null
    )

    data class HubAttachment(
        val url: String,
        val name: String,
        val mime: String,
        val size: Long
    )

    data class HubReaction(
        val messageId: Long,
        val emoji: String,
        val sender: String
    )

    private fun get(path: String): String {
        val req = Request.Builder()
            .url(base + path)
            .header("Authorization", "Bearer $token")
            .get().build()
        http.newCall(req).execute().use { res ->
            val body = res.body?.string() ?: ""
            if (!res.isSuccessful) throw IllegalStateException("hub HTTP ${res.code}: $body")
            return body
        }
    }

    private fun post(path: String, json: String): String {
        val req = Request.Builder()
            .url(base + path)
            .header("Authorization", "Bearer $token")
            .post(json.toRequestBody(jsonType)).build()
        http.newCall(req).execute().use { res ->
            val body = res.body?.string() ?: ""
            if (!res.isSuccessful) throw IllegalStateException("hub HTTP ${res.code}: $body")
            return body
        }
    }

    fun siap(): Boolean = base.isNotBlank() && token.isNotBlank()

    /** Ambil pesan channel sesudah id tertentu (polling). */
    fun ambilPesan(channel: String, since: Long): List<HubMessage> {
        val raw = get("/messages?channel=$channel&since=$since")
        val parsed = gson.fromJson(raw, Map::class.java)
        @Suppress("UNCHECKED_CAST")
        val list = parsed?.get("messages") as? List<*> ?: return emptyList()
        return list.mapNotNull { item ->
            try { gson.fromJson(gson.toJson(item), HubMessage::class.java) } catch (e: Exception) { null }
        }
    }

    /** Kirim pesan sebagai pemilik (field isi = "body", BUKAN "content"). */
    fun kirimPesan(channel: String, body: String, replyTo: Long? = null, attachment: HubAttachment? = null): HubMessage {
        val payload = mutableMapOf<String, Any>("channel" to channel, "body" to body)
        replyTo?.let { payload["reply_to"] = it }
        attachment?.let { payload["attachment"] = it }
        val raw = post("/messages", gson.toJson(payload))
        return gson.fromJson(raw, HubMessage::class.java)
    }

    /** Unggah berkas (maks 30 MB) → hub mengembalikan tautan publik. */
    fun unggahBerkas(nama: String, mime: String, dataBase64: String): HubAttachment {
        val raw = post("/files", gson.toJson(mapOf("name" to nama, "mime" to mime, "data" to dataBase64)))
        val parsed = gson.fromJson(raw, Map::class.java)
        @Suppress("UNCHECKED_CAST")
        val att = parsed?.get("attachment") as? Map<*, *>
            ?: throw IllegalStateException("hub tidak mengembalikan attachment")
        return HubAttachment(
            url = att["url"].toString(),
            name = att["name"].toString(),
            mime = att["mime"].toString(),
            size = (att["size"] as? Number)?.toLong() ?: 0L
        )
    }

    /** Toggle reaksi (kirim emoji yang sama 2x = lepas). */
    fun kirimReaksi(channel: String, messageId: Long, emoji: String) {
        post("/reactions", gson.toJson(mapOf("channel" to channel, "message_id" to messageId, "emoji" to emoji)))
    }

    /** Semua reaksi satu channel dalam satu panggilan. */
    fun ambilReaksi(channel: String): List<HubReaction> {
        val raw = get("/reactions?channel=$channel")
        val parsed = gson.fromJson(raw, Map::class.java)
        @Suppress("UNCHECKED_CAST")
        val list = parsed?.get("reactions") as? List<*> ?: return emptyList()
        return list.mapNotNull { item ->
            try { gson.fromJson(gson.toJson(item), HubReaction::class.java) } catch (e: Exception) { null }
        }
    }

    companion object {
        /** Pemetaan nama grup → slug channel (3 grup tetap + slug umum). */
        fun slugChannel(namaGrup: String): String = when (namaGrup) {
            "Grup Produksi" -> "grup-produksi"
            "Produksi YT Cerita Pian" -> "produksi-cerita-pian"
            "Produksi YT Katanya" -> "produksi-katanya"
            else -> namaGrup.lowercase()
                .replace(" ", "-")
                .replace(Regex("[^a-z0-9-]"), "")
        }
    }
}
