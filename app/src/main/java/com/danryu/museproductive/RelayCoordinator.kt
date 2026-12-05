package com.danryu.museproductive

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import com.google.gson.Gson
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Koordinator relay di proses utama: mengikat Service tiap slot dan
 * mengirim perintah (LOAD / SEND / HARVEST / STATUS) lewat Messenger.
 * Satu ronde grup: kirim ke semua anggota dulu, lalu panen paralel —
 * balasan yang tiba duluan tampil duluan.
 */
class RelayCoordinator(private val context: Context) {

    private val gson = Gson()
    private val connections = ConcurrentHashMap<Int, SlotConn>()

    private class SlotConn(val messenger: Messenger, val connection: ServiceConnection)

    /** Hasil perintah: ok + isi, atau ok=false + sebab. */
    data class Hasil(val ok: Boolean, val isi: String = "", val galat: String = "")

    private fun bind(slot: Int): Messenger? {
        connections[slot]?.let { return it.messenger }
        val latch = CountDownLatch(1)
        var messenger: Messenger? = null
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                messenger = Messenger(binder)
                latch.countDown()
            }
            override fun onServiceDisconnected(name: ComponentName?) {
                connections.remove(slot)
            }
        }
        val intent = Intent(context, Slots.serviceClassFor(slot))
        try {
            if (!context.bindService(intent, conn, Context.BIND_AUTO_CREATE)) return null
        } catch (e: Exception) {
            return null
        }
        latch.await(10, TimeUnit.SECONDS)
        val m = messenger ?: return null
        connections[slot] = SlotConn(m, conn)
        return m
    }

    fun unbindAll() {
        for ((_, c) in connections) {
            try { context.unbindService(c.connection) } catch (e: Exception) { }
        }
        connections.clear()
    }

    /** Kirim satu perintah dan tunggu balasannya (maks timeoutMs). */
    fun perintah(slot: Int, data: Bundle, timeoutMs: Long = 120_000): Hasil {
        val target = bind(slot) ?: return Hasil(false, galat = "service slot $slot tidak bisa diikat")
        val latch = CountDownLatch(1)
        var hasil = Hasil(false, galat = "tidak ada balasan")
        val replyMessenger = Messenger(object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(msg: Message) {
                if (msg.what != RelayProtocol.MSG_RESULT) return
                val b = msg.data ?: Bundle()
                hasil = if (b.getBoolean(RelayProtocol.KEY_OK)) {
                    Hasil(true, isi = b.getString(RelayProtocol.KEY_RESULT, ""))
                } else {
                    Hasil(false, galat = b.getString(RelayProtocol.KEY_ERROR, "galat relay"))
                }
                latch.countDown()
            }
        })
        val msg = Message.obtain(null, RelayProtocol.MSG_CMD)
        msg.data = data
        msg.replyTo = replyMessenger
        try {
            target.send(msg)
        } catch (e: Exception) {
            return Hasil(false, galat = e.message ?: "gagal kirim perintah")
        }
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return hasil
    }

    private fun bundle(cmd: Int, member: Member, extra: Bundle.() -> Unit = {}): Bundle =
        Bundle().apply {
            putInt(RelayProtocol.KEY_CMD, cmd)
            putString(RelayProtocol.KEY_CHAT_URL, member.relayChatUrl)
            member.calibration?.let {
                putString(RelayProtocol.KEY_INPUT_SEL, it.inputSelector)
                putString(RelayProtocol.KEY_SEND_SEL, it.sendSelector)
                putString(RelayProtocol.KEY_REPLY_SEL, it.replySelector)
                putString(RelayProtocol.KEY_FINGERPRINT, it.fingerprint)
            }
            extra()
        }

    fun ping(slot: Int): Boolean {
        val b = Bundle().apply { putInt(RelayProtocol.KEY_CMD, RelayProtocol.CMD_PING) }
        return perintah(slot, b, 15_000).ok
    }

    fun muatChat(member: Member): Hasil =
        perintah(member.slot, bundle(RelayProtocol.CMD_LOAD, member), 40_000)

    fun kirim(member: Member, teks: String): Hasil =
        perintah(member.slot, bundle(RelayProtocol.CMD_SEND, member) {
            putString(RelayProtocol.KEY_TEXT, teks)
        }, 60_000)

    fun panen(member: Member, timeoutSec: Int = 90): List<String> {
        val h = perintah(member.slot, bundle(RelayProtocol.CMD_HARVEST, member) {
            putInt(RelayProtocol.KEY_TIMEOUT_SEC, timeoutSec)
        }, (timeoutSec + 30) * 1000L)
        if (!h.ok) return emptyList()
        return try {
            @Suppress("UNCHECKED_CAST")
            (gson.fromJson(h.isi, List::class.java) as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun status(member: Member): Pair<Boolean, Boolean> {
        val h = perintah(member.slot, bundle(RelayProtocol.CMD_STATUS, member), 40_000)
        if (!h.ok) return false to false
        return try {
            val m = gson.fromJson(h.isi, Map::class.java)
            (m?.get("login") == true) to (m?.get("locked") == true)
        } catch (e: Exception) {
            false to false
        }
    }
}
