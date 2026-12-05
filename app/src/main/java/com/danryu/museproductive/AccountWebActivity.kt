package com.danryu.museproductive

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.danryu.museproductive.databinding.ActivityAccountBinding
import com.google.gson.Gson

/**
 * Jendela akun (terlihat) — jalan di proses :slotN milik akun itu.
 *
 * Di sinilah pemilik akun login sendiri ke situs Muse dan mengkalibrasi
 * relay (ketuk kolom ketik → tombol kirim → balon balasan). WebView di
 * sini berbagi sesi dengan WebView headless Service di proses yang sama,
 * jadi login di sini = login buat relay juga.
 */
open class AccountWebActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAccountBinding
    private lateinit var store: Store
    private var memberId: Long = 0L
    private var member: Member? = null
    private val gson = Gson()

    // Kalibrasi: 0 idle, 1 ketuk kolom ketik, 2 ketuk tombol kirim, 3 ketuk balon.
    private var calibStep: Int = 0
    private var pendingInputSel: String = ""
    private var pendingSendSel: String = ""
    private var pendingReplySel: String = ""

    companion object {
        const val EXTRA_MEMBER_ID = "memberId"
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAccountBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = Store(this)
        memberId = intent.getLongExtra(EXTRA_MEMBER_ID, 0L)
        SlotSession.currentMemberId = memberId

        val data = store.load()
        member = data.members.find { it.id == memberId }
        val m = member
        if (m == null) { finish(); return }

        binding.tvNama.text = m.name
        binding.tvPeran.text = m.role
        updateStatusLine(m)

        val wv = binding.webview
        SlotSession.activityWebView = wv
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.settings.databaseEnabled = true
        wv.settings.cacheMode = WebSettings.LOAD_DEFAULT
        wv.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        wv.settings.setSupportMultipleWindows(true)
        wv.addJavascriptInterface(MpBridge(), "MpBridge")
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                SlotSession.pageLoaded = true
                CookieManager.getInstance().flush()
                periksaStatus()
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            // Popup login pihak ketiga ("masuk dengan Google") dibuka di dialog.
            override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message?): Boolean {
                val popup = WebView(this@AccountWebActivity)
                popup.settings.javaScriptEnabled = true
                popup.settings.domStorageEnabled = true
                val dialog = AlertDialog.Builder(this@AccountWebActivity)
                    .setView(popup)
                    .setNegativeButton("Tutup") { d, _ -> d.dismiss() }
                    .create()
                popup.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(v: WebView?, url: String?) {
                        if (url != null && !url.contains("accounts.google.com")) dialog.dismiss()
                    }
                }
                dialog.show()
                val transport = resultMsg?.obj as? WebView.WebViewTransport
                transport?.webView = popup
                resultMsg?.sendToTarget()
                return true
            }
        }
        wv.loadUrl(if (m.relayChatUrl.isNotBlank()) m.relayChatUrl else data.settings.museUrl)

        binding.btnBack.setOnClickListener { finish() }
        binding.btnReload.setOnClickListener { wv.reload() }
        binding.btnKalibrasi.setOnClickListener { mulaiKalibrasi() }
        binding.btnBatalKalibrasi.setOnClickListener { batalKalibrasi() }
        binding.btnAturAkun.setOnClickListener { dialogAturAkun() }
    }

    override fun onDestroy() {
        if (SlotSession.activityWebView === binding.webview) SlotSession.activityWebView = null
        CookieManager.getInstance().flush()
        super.onDestroy()
    }

    private fun updateStatusLine(m: Member) {
        binding.tvStatus.text = if (m.calibration != null) getString(R.string.relay_dikonfigurasi)
            else getString(R.string.relay_belum_dikonfigurasi)
    }

    private fun periksaStatus() {
        val m = member ?: return
        val calib = m.calibration ?: return
        binding.webview.evaluateJavascript(RelayJs.checkLoginJs(calib.inputSelector)) { raw ->
            val parsed = try { gson.fromJson(RelayJs.unquoteJsResult(raw), Map::class.java) } catch (e: Exception) { null }
            val login = parsed?.get("login") == true
            runOnUiThread {
                binding.tvStatus.text = if (login) getString(R.string.relay_dikonfigurasi)
                    else getString(R.string.belum_login)
            }
        }
    }

    private fun mulaiKalibrasi() {
        calibStep = 1
        pendingInputSel = ""; pendingSendSel = ""; pendingReplySel = ""
        binding.bannerKalibrasi.visibility = View.VISIBLE
        binding.tvBanner.text = getString(R.string.kalibrasi_langkah1)
        suntikCapture(1)
        Toast.makeText(this, "Ketuk kolom ketik chat di halaman ini", Toast.LENGTH_LONG).show()
    }

    private fun batalKalibrasi() {
        calibStep = 0
        binding.bannerKalibrasi.visibility = View.GONE
        binding.webview.evaluateJavascript("if(window.__mpCap){document.removeEventListener('click',window.__mpCap,true);window.__mpCap=null;}", null)
    }

    private fun suntikCapture(step: Int) {
        binding.webview.evaluateJavascript(RelayJs.captureJs(step), null)
    }

    inner class MpBridge {
        @JavascriptInterface
        fun onCapture(step: Int, selector: String, text: String) {
            runOnUiThread { tanganiCapture(step, selector, text) }
        }
    }

    private fun tanganiCapture(step: Int, selector: String, text: String) {
        if (step != calibStep || selector.isBlank()) return
        when (step) {
            1 -> {
                pendingInputSel = selector
                calibStep = 2
                binding.tvBanner.text = getString(R.string.kalibrasi_langkah2)
                suntikCapture(2)
            }
            2 -> {
                pendingSendSel = selector
                calibStep = 3
                binding.tvBanner.text = getString(R.string.kalibrasi_langkah3)
                suntikCapture(3)
            }
            3 -> {
                pendingReplySel = selector
                val m = member ?: return
                binding.webview.evaluateJavascript(
                    RelayJs.fingerprintJs(pendingInputSel, pendingReplySel)
                ) { raw ->
                    val parsed = try { gson.fromJson(RelayJs.unquoteJsResult(raw), Map::class.java) } catch (e: Exception) { null }
                    val hash = parsed?.get("hash")?.toString() ?: ""
                    val data = store.load()
                    val updated = data.members.map {
                        if (it.id == memberId) it.copy(
                            calibration = Calibration(pendingInputSel, pendingSendSel, pendingReplySel, hash, System.currentTimeMillis())
                        ) else it
                    }
                    store.save(data.copy(members = updated))
                    member = updated.find { it.id == memberId }
                    runOnUiThread {
                        calibStep = 0
                        binding.bannerKalibrasi.visibility = View.GONE
                        binding.tvStatus.text = getString(R.string.kalibrasi_selesai)
                        Toast.makeText(this, "Kalibrasi selesai — chat terkunci", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun dialogAturAkun() {
        val m = member ?: return
        val wv = binding.webview
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }
        val etNama = EditText(this).apply { setText(m.name); hint = "Nama tampil" }
        val etPeran = EditText(this).apply { setText(m.role); hint = "Peran" }
        layout.addView(etNama); layout.addView(etPeran)
        AlertDialog.Builder(this)
            .setTitle("Atur akun")
            .setView(layout)
            .setPositiveButton("Simpan") { _, _ ->
                val data = store.load()
                val updated = data.members.map {
                    if (it.id == memberId) it.copy(name = etNama.text.toString().trim().ifBlank { it.name }, role = etPeran.text.toString().trim()) else it
                }
                store.save(data.copy(members = updated))
                member = updated.find { it.id == memberId }
                binding.tvNama.text = member?.name
                binding.tvPeran.text = member?.role
            }
            .setNeutralButton("Pakai chat ini sebagai Relay Grup") { _, _ ->
                val url = wv.url ?: ""
                if (url.isBlank()) {
                    Toast.makeText(this, "Buka dulu chat Relay Grup di akun ini", Toast.LENGTH_LONG).show()
                    return@setNeutralButton
                }
                val data = store.load()
                val updated = data.members.map { if (it.id == memberId) it.copy(relayChatUrl = url) else it }
                store.save(data.copy(members = updated))
                member = updated.find { it.id == memberId }
                Toast.makeText(this, "Chat Relay Grup dikunci ke halaman ini", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }
}

class Slot1Activity : AccountWebActivity()
class Slot2Activity : AccountWebActivity()
class Slot3Activity : AccountWebActivity()
class Slot4Activity : AccountWebActivity()
class Slot5Activity : AccountWebActivity()
class Slot6Activity : AccountWebActivity()
class Slot7Activity : AccountWebActivity()
class Slot8Activity : AccountWebActivity()
class Slot9Activity : AccountWebActivity()
class Slot10Activity : AccountWebActivity()
