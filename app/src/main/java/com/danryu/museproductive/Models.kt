package com.danryu.museproductive

/**
 * Model data Muse Productive Android.
 *
 * Satu akun = satu AKUN MUSE BENAR (bukan persona palsu). Pemilik akun
 * login sendiri di jendela akunnya; aplikasi tidak pernah melihat atau
 * menyimpan kata sandi — sesi login hidup di WebView proses slot itu.
 */
data class Member(
    val id: Long,
    val name: String,
    val role: String,
    val color: String,
    val slot: Int,               // 1..10 — menentukan proses :slotN
    val photoDataUrl: String? = null,
    val persona: String = "",    // teks perkenalan, dikirim sekali ke akun
    val personaSent: Boolean = false,
    val relayChatUrl: String = "", // URL chat "Relay Grup" di akun ini
    val calibration: Calibration? = null,
    val hubSlug: String = ""      // slug anggota di hub (bila Mode Hub)
)

data class Calibration(
    val inputSelector: String,
    val sendSelector: String,
    val replySelector: String,
    val fingerprint: String,      // hash sidik jari chat terkunci
    val calibratedAt: Long
)

data class Group(
    val id: Long,
    val name: String,
    val topic: String = "",
    val memberIds: List<Long> = emptyList(),
    val hubMode: Boolean = false, // false = Mode Relay, true = Mode Hub
    val routerOn: Boolean = false
)

data class ChatMessage(
    val id: Long,
    val groupId: Long,
    val senderType: String,       // "owner" | "member" | "system"
    val memberId: Long? = null,
    val senderName: String,
    val body: String,
    val ts: Long = System.currentTimeMillis(),
    val verified: Boolean = false,
    val round: Int = 1,
    val isChainReply: Boolean = false,
    val replyToId: Long? = null,
    val attachmentUrl: String? = null,
    val attachmentName: String? = null,
    val attachmentMime: String? = null,
    val attachmentSize: Long = 0,
    val failed: Boolean = false,
    val failReason: String? = null
)

data class Settings(
    val museUrl: String = "https://muse.ai/",
    val ownerName: String = "Pemilik",
    val ownerPhotoDataUrl: String? = null,
    val hubUrl: String = "",     // KOSONG bawaan — isi sendiri bila punya hub sendiri
    val hubToken: String = "",    // ditempel sekali, tampil tersamar, jangan di-commit
    val panelWidthDp: Int = 330,
    val accountGrid: Boolean = false, // daftar akun: false = list, true = grid 2 kolom
    val wallpaper: String = "gradient", // gradient | bukit | senja | malam | lavender | custom
    val themeMode: String = "system" // system | light | dark
)

data class AppData(
    val version: Int = 1,
    val settings: Settings = Settings(),
    val members: List<Member> = emptyList(),
    val groups: List<Group> = listOf(Group(1, "Grup Produksi", "Grup pertama")),
    val messages: List<ChatMessage> = emptyList()
)

/** Status hidup satu akun, dihitung dari sinyal WebView (bukan sekali ukur). */
enum class MemberStatus { ABU, MERAH, KUNING, HIJAU }

fun statusDariSinyal(webViewMuat: Boolean, sudahLogin: Boolean, terkunci: Boolean): MemberStatus =
    when {
        !webViewMuat -> MemberStatus.ABU
        !sudahLogin -> MemberStatus.MERAH
        !terkunci -> MemberStatus.KUNING
        else -> MemberStatus.HIJAU
    }
