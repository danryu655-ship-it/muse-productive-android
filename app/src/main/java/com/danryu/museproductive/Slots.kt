package com.danryu.museproductive

import android.webkit.WebView

/**
 * Slot = satu akun = satu proses Android (:slotN).
 *
 * Android WebView berbagi cookie per proses, jadi satu-satunya cara tiap
 * akun Muse punya sesi login sendiri adalah tiap slot jalan di prosesnya
 * sendiri. Slot N memakai SlotNActivity (WebView terlihat, buat login +
 * kalibrasi + lihat manual) dan SlotNService (WebView headless, buat
 * relay) — keduanya di proses yang sama, jadi sesinya sama.
 */
object Slots {
    const val MAX_SLOTS = 10

    fun activityClassFor(slot: Int): Class<out AccountWebActivity> = when (slot) {
        1 -> Slot1Activity::class.java
        2 -> Slot2Activity::class.java
        3 -> Slot3Activity::class.java
        4 -> Slot4Activity::class.java
        5 -> Slot5Activity::class.java
        6 -> Slot6Activity::class.java
        7 -> Slot7Activity::class.java
        8 -> Slot8Activity::class.java
        9 -> Slot9Activity::class.java
        else -> Slot10Activity::class.java
    }

    fun serviceClassFor(slot: Int): Class<out AccountRelayService> = when (slot) {
        1 -> Slot1Service::class.java
        2 -> Slot2Service::class.java
        3 -> Slot3Service::class.java
        4 -> Slot4Service::class.java
        5 -> Slot5Service::class.java
        6 -> Slot6Service::class.java
        7 -> Slot7Service::class.java
        8 -> Slot8Service::class.java
        9 -> Slot9Service::class.java
        else -> Slot10Service::class.java
    }

    /** Slot kosong pertama (1..10), atau 0 bila penuh. */
    fun firstFreeSlot(used: Set<Int>): Int {
        for (i in 1..MAX_SLOTS) if (i !in used) return i
        return 0
    }

    fun processSuffix(slot: Int): String = "slot$slot"
}

/** Protokol Messenger antara proses utama dan proses slot. */
object RelayProtocol {
    const val MSG_CMD = 1
    const val MSG_RESULT = 2

    const val CMD_PING = 1
    const val CMD_LOAD = 2
    const val CMD_SEND = 3
    const val CMD_HARVEST = 4
    const val CMD_STATUS = 5

    const val KEY_CMD = "cmd"
    const val KEY_TEXT = "text"
    const val KEY_CHAT_URL = "chatUrl"
    const val KEY_INPUT_SEL = "inputSel"
    const val KEY_SEND_SEL = "sendSel"
    const val KEY_REPLY_SEL = "replySel"
    const val KEY_FINGERPRINT = "fingerprint"
    const val KEY_TIMEOUT_SEC = "timeoutSec"
    const val KEY_OK = "ok"
    const val KEY_RESULT = "result"
    const val KEY_ERROR = "error"
}

/**
 * Registry dalam proses slot: WebView headless milik Service dan WebView
 * terlihat milik Activity hidup berdampingan — sesinya sama karena
 * prosesnya sama.
 */
object SlotSession {
    @Volatile var serviceWebView: WebView? = null
    @Volatile var activityWebView: WebView? = null
    @Volatile var currentMemberId: Long = 0L
    @Volatile var currentChatUrl: String = ""
    @Volatile var pageLoaded: Boolean = false
}
