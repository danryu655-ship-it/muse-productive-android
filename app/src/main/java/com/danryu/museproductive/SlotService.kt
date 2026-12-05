package com.danryu.museproductive

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.google.gson.Gson
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Service relay per slot — jalan di proses :slotN miliknya sendiri.
 *
 * Punya satu WebView headless (tidak terlihat) yang memegang sesi login
 * akun itu. Proses utama memerintahnya lewat Messenger: LOAD (buka chat
 * Relay Grup), SEND (antar pesan), HARVEST (tunggu + panen balasan),
 * STATUS (cek login + kunci sidik jari). Semua evaluasi JS jalan di
 * thread utama proses ini; perintah dari proses utama dikerjakan di
 * worker thread supaya polling 90 detik tidak memblokir apa pun.
 */
open class AccountRelayService : Service() {

    private lateinit var worker: HandlerThread
    private lateinit var workerHandler: Handler
    private val mainHandler = Handler(Looper.getMainLooper())
    private val gson = Gson()
    private val messenger = Messenger(IncomingHandler())
    private var loadLatch: CountDownLatch? = null

    // Diingat antar perintah: cuplikan sebelum kirim + teks yang dikirim.
    private var beforeTexts: Set<String> = emptySet()
    private var lastSentText: String = ""

    override fun onCreate() {
        super.onCreate()
        worker = HandlerThread("relay-worker").apply { start() }
        workerHandler = Handler(worker.looper)
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onDestroy() {
        try { SlotSession.serviceWebView?.destroy() } catch (e: Exception) { }
        SlotSession.serviceWebView = null
        worker.quitSafely()
        super.onDestroy()
    }

    private inner class IncomingHandler : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (msg.what != RelayProtocol.MSG_CMD) return
            val data = msg.data ?: Bundle()
            val replyTo = msg.replyTo
            workerHandler.post {
                val out = Bundle()
                try {
                    val result = runCommand(data)
                    out.putBoolean(RelayProtocol.KEY_OK, true)
                    out.putString(RelayProtocol.KEY_RESULT, result)
                } catch (e: Exception) {
                    out.putBoolean(RelayProtocol.KEY_OK, false)
                    out.putString(RelayProtocol.KEY_ERROR, e.message ?: "galat relay")
                }
                try {
                    val reply = Message.obtain(null, RelayProtocol.MSG_RESULT)
                    reply.data = out
                    replyTo?.send(reply)
                } catch (e: Exception) { }
            }
        }
    }

    private fun runCommand(data: Bundle): String {
        return when (data.getInt(RelayProtocol.KEY_CMD)) {
            RelayProtocol.CMD_PING -> "pong"
            RelayProtocol.CMD_LOAD -> {
                loadChat(data.getString(RelayProtocol.KEY_CHAT_URL, ""))
                "loaded"
            }
            RelayProtocol.CMD_SEND -> {
                val chatUrl = data.getString(RelayProtocol.KEY_CHAT_URL, "")
                val text = data.getString(RelayProtocol.KEY_TEXT, "")
                val inputSel = data.getString(RelayProtocol.KEY_INPUT_SEL, "")
                val sendSel = data.getString(RelayProtocol.KEY_SEND_SEL, "")
                val replySel = data.getString(RelayProtocol.KEY_REPLY_SEL, "")
                loadChat(chatUrl)
                beforeTexts = snapshotTexts(replySel)
                lastSentText = text
                val sent = evalSync(RelayJs.sendJs(inputSel, sendSel, text)) ?: ""
                val parsed = gson.fromJson(sent, Map::class.java)
                if (parsed?.get("ok") != true) {
                    throw IllegalStateException(parsed?.get("error")?.toString() ?: "gagal mengirim")
                }
                // Verifikasi: teks terkirim harus tampil di DOM (maks 12 detik).
                var visible = false
                val deadline = System.currentTimeMillis() + 12_000
                while (System.currentTimeMillis() < deadline) {
                    val v = evalSync(RelayJs.sentVisibleJs(text)) ?: ""
                    if (gson.fromJson(v, Map::class.java)?.get("found") == true) { visible = true; break }
                    Thread.sleep(1000)
                }
                if (!visible) throw IllegalStateException("teks terkirim tidak tampil di DOM")
                "sent"
            }
            RelayProtocol.CMD_HARVEST -> {
                val replySel = data.getString(RelayProtocol.KEY_REPLY_SEL, "")
                val timeoutSec = data.getInt(RelayProtocol.KEY_TIMEOUT_SEC, 90)
                val deadline = System.currentTimeMillis() + timeoutSec * 1000L
                var found: List<String> = emptyList()
                while (System.currentTimeMillis() < deadline) {
                    val now = snapshotTexts(replySel)
                    val baru = now.filter { it !in beforeTexts && it != lastSentText && it.isNotBlank() }
                    if (baru.isNotEmpty()) { found = baru; break }
                    Thread.sleep(2000)
                }
                gson.toJson(found)
            }
            RelayProtocol.CMD_STATUS -> {
                val inputSel = data.getString(RelayProtocol.KEY_INPUT_SEL, "")
                val replySel = data.getString(RelayProtocol.KEY_REPLY_SEL, "")
                val wantFp = data.getString(RelayProtocol.KEY_FINGERPRINT, "")
                val loginRaw = evalSync(RelayJs.checkLoginJs(inputSel)) ?: "{}"
                val fpRaw = evalSync(RelayJs.fingerprintJs(inputSel, replySel)) ?: "{}"
                val login = gson.fromJson(loginRaw, Map::class.java)?.get("login") == true
                val fp = gson.fromJson(fpRaw, Map::class.java)
                val locked = login && wantFp.isNotEmpty() && fp?.get("hash")?.toString() == wantFp
                gson.toJson(mapOf("login" to login, "locked" to locked))
            }
            else -> throw IllegalArgumentException("perintah relay tidak dikenal")
        }
    }

    private fun snapshotTexts(replySelector: String): Set<String> {
        if (replySelector.isBlank()) return emptySet()
        val raw = evalSync(RelayJs.snapshotJs(replySelector)) ?: return emptySet()
        return try {
            val parsed = gson.fromJson(raw, Map::class.java)
            @Suppress("UNCHECKED_CAST")
            (parsed?.get("texts") as? List<*>)?.mapNotNull { it?.toString()?.trim() }?.toSet() ?: emptySet()
        } catch (e: Exception) {
            emptySet()
        }
    }

    private fun loadChat(url: String) {
        val wv = ensureWebView()
        if (url.isBlank()) throw IllegalStateException("URL chat relay belum diatur")
        if (SlotSession.currentChatUrl == url && SlotSession.pageLoaded) return
        loadLatch = CountDownLatch(1)
        SlotSession.pageLoaded = false
        mainHandler.post { wv.loadUrl(url) }
        loadLatch?.await(25, TimeUnit.SECONDS)
        CookieManager.getInstance().flush()
        SlotSession.currentChatUrl = url
        Thread.sleep(800) // beri waktu SPA merender
    }

    private fun ensureWebView(): WebView {
        SlotSession.serviceWebView?.let { return it }
        val latch = CountDownLatch(1)
        var created: WebView? = null
        mainHandler.post {
            val wv = WebView(applicationContext)
            wv.settings.javaScriptEnabled = true
            wv.settings.domStorageEnabled = true
            wv.settings.databaseEnabled = true
            wv.settings.cacheMode = WebSettings.LOAD_DEFAULT
            wv.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            wv.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    SlotSession.pageLoaded = true
                    loadLatch?.countDown()
                }
            }
            wv.webChromeClient = WebChromeClient()
            SlotSession.serviceWebView = wv
            created = wv
            latch.countDown()
        }
        latch.await(10, TimeUnit.SECONDS)
        return created ?: throw IllegalStateException("WebView relay tidak bisa dibuat")
    }

    /** Evaluasi JS sinkron dari worker thread (jalan di UI thread proses ini). */
    private fun evalSync(js: String, timeoutMs: Long = 30_000): String? {
        val wv = SlotSession.serviceWebView ?: return null
        val latch = CountDownLatch(1)
        var result: String? = null
        mainHandler.post {
            try {
                wv.evaluateJavascript(js) { value ->
                    result = RelayJs.unquoteJsResult(value)
                    latch.countDown()
                }
            } catch (e: Exception) {
                latch.countDown()
            }
        }
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return result
    }
}

class Slot1Service : AccountRelayService()
class Slot2Service : AccountRelayService()
class Slot3Service : AccountRelayService()
class Slot4Service : AccountRelayService()
class Slot5Service : AccountRelayService()
class Slot6Service : AccountRelayService()
class Slot7Service : AccountRelayService()
class Slot8Service : AccountRelayService()
class Slot9Service : AccountRelayService()
class Slot10Service : AccountRelayService()
