package com.danryu.museproductive

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.danryu.museproductive.databinding.ActivityGroupBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Layar grup: feed + composer.
 *
 * Mode Relay (bawaan): pesan pemilik diantar ke chat Relay Grup tiap
 * anggota sasaran (semua, atau hanya yang di-@), balasan dipanen dan
 * tampil di feed. Router menyala → balasan yang me-@ anggota lain
 * diteruskan lagi (maks 6 lompatan / 12 antar / 15 menit).
 *
 * Mode Hub: feed + kirim lewat server hub (polling 5 detik); tiap kirim
 * JUGA membangunkan anggota sasaran lewat relay (antar-bangun, tanpa
 * panen — balasan mereka dibaca dari hub).
 */
class GroupActivity : AppCompatActivity() {

    private lateinit var binding: ActivityGroupBinding
    private lateinit var store: Store
    private lateinit var coordinator: RelayCoordinator
    private var groupId: Long = 0L
    private var group: Group? = null
    private val uiHandler = Handler(Looper.getMainLooper())
    private val pollHandler = Handler(Looper.getMainLooper())
    private var hubLastId: Long = 0L
    private var roundBusy = false
    private val pool = Executors.newCachedThreadPool()

    companion object {
        const val EXTRA_GROUP_ID = "groupId"
        const val MAKS_LOMPATAN = 6
        const val MAKS_ANTAR = 12
        const val UMUR_RANTAI_MS = 15 * 60 * 1000L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityGroupBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = Store(this)
        coordinator = RelayCoordinator(this)
        groupId = intent.getLongExtra(EXTRA_GROUP_ID, 0L)

        binding.rvPesan.layoutManager = LinearLayoutManager(this)
        binding.btnBack.setOnClickListener { finish() }
        binding.btnKirim.setOnClickListener { kirimPesan() }
        binding.switchHub.setOnCheckedChangeListener { _, nyala -> setHubMode(nyala) }
        binding.switchRouter.setOnCheckedChangeListener { _, nyala -> setRouter(nyala) }
        muatGrup()
    }

    override fun onResume() {
        super.onResume()
        muatGrup()
        mulaiPollingHub()
    }

    override fun onPause() {
        pollHandler.removeCallbacksAndMessages(null)
        super.onPause()
    }

    override fun onDestroy() {
        coordinator.unbindAll()
        pool.shutdownNow()
        super.onDestroy()
    }

    private fun muatGrup() {
        val data = store.load()
        group = data.groups.find { it.id == groupId } ?: run { finish(); return }
        val g = group!!
        binding.tvNamaGrup.text = g.name
        val anggota = data.members.filter { it.id in g.memberIds }
        binding.tvAnggota.text = anggota.joinToString(", ") { it.name }
        binding.switchHub.isChecked = g.hubMode
        binding.switchRouter.isChecked = g.routerOn
        tampilkanFeed(data.messages.filter { it.groupId == groupId })
    }

    private fun tampilkanFeed(pesan: List<ChatMessage>) {
        val data = store.load()
        binding.rvPesan.adapter = MessageAdapter(pesan, data.settings.ownerName)
        binding.rvPesan.scrollToPosition(maxOf(0, pesan.size - 1))
    }

    private fun tambahPesan(data: AppData, pesan: ChatMessage): AppData {
        val penuh = pesan.copy(id = store.nextMessageId(data))
        val baru = data.copy(messages = data.messages + penuh)
        store.save(baru)
        runOnUiThread { tampilkanFeed(baru.messages.filter { it.groupId == groupId }) }
        return baru
    }

    private fun setHubMode(nyala: Boolean) {
        val data = store.load()
        val g = group ?: return
        if (nyala) {
            val hub = HubClient(data.settings.hubUrl, data.settings.hubToken)
            if (!hub.siap()) {
                Toast.makeText(this, "Isi dulu alamat hub + token di Pengaturan", Toast.LENGTH_LONG).show()
                binding.switchHub.isChecked = false
                return
            }
        }
        val groups = data.groups.map { if (it.id == groupId) it.copy(hubMode = nyala) else it }
        store.save(data.copy(groups = groups))
        group = group?.copy(hubMode = nyala)
        hubLastId = 0L
        val sistem = ChatMessage(0, groupId, "system", null, "Sistem",
            if (nyala) "Mode Hub DINYALAKAN — feed dibaca dari hub." else "Mode Hub DIMATIKAN — kembali ke Mode Relay.")
        tambahPesan(store.load(), sistem)
    }

    private fun setRouter(nyala: Boolean) {
        val data = store.load()
        val groups = data.groups.map { if (it.id == groupId) it.copy(routerOn = nyala) else it }
        store.save(data.copy(groups = groups))
        group = group?.copy(routerOn = nyala)
        val sistem = ChatMessage(0, groupId, "system", null, "Sistem",
            if (nyala) "Router agen-ke-agen DINYALAKAN." else "Router agen-ke-agen DIMATIKAN.")
        tambahPesan(store.load(), sistem)
    }

    private fun kirimPesan() {
        val teks = binding.etPesan.text.toString().trim()
        if (teks.isBlank() || roundBusy) return
        binding.etPesan.setText("")
        val data = store.load()
        val g = group ?: return
        val saya = ChatMessage(0, groupId, "owner", null, data.settings.ownerName, teks, verified = true)
        var dataBaru = tambahPesan(data, saya)
        val anggota = dataBaru.members.filter { it.id in g.memberIds }
        if (anggota.isEmpty()) {
            Toast.makeText(this, "Grup ini belum punya anggota", Toast.LENGTH_LONG).show()
            return
        }
        roundBusy = true
        if (g.hubMode) {
            pool.execute { kirimHub(dataBaru, g, anggota, teks) }
        } else {
            pool.execute { rondeRelay(dataBaru, g, anggota, teks) }
        }
    }

    // ---------- Mode Hub ----------

    private fun kirimHub(data: AppData, g: Group, anggota: List<Member>, teks: String) {
        val hub = HubClient(data.settings.hubUrl, data.settings.hubToken)
        val channel = HubClient.slugChannel(g.name)
        try {
            hub.kirimPesan(channel, teks)
        } catch (e: Exception) {
            val gagal = ChatMessage(0, groupId, "system", null, "Sistem",
                "GAGAL kirim ke hub: ${e.message}")
            tambahPesan(store.load(), gagal)
            roundBusy = false
            return
        }
        // Antar-bangun: bangunkan sasaran lewat relay (tanpa panen).
        val pindai = MentionUtil.pindaiMention(teks, anggota, null)
        val sasaran = if (pindai.semua || pindai.sasaran.isEmpty()) anggota
            else anggota.filter { it.id in pindai.sasaran }
        val bangun = "[Hub — dari ${data.settings.ownerName}] $teks\n" +
            "Baca transkrip hub channel $channel buat konteks lengkapnya, lalu balas DI HUB (bukan di chat ini)."
        for (a in sasaran) {
            if (a.calibration == null || a.relayChatUrl.isBlank()) continue
            if (MentionUtil.konfirmasiKosong(teks)) continue
            pool.execute {
                try { coordinator.kirim(a, bangun) } catch (e: Exception) { }
            }
        }
        roundBusy = false
    }

    private fun mulaiPollingHub() {
        pollHandler.removeCallbacksAndMessages(null)
        val g = group ?: return
        if (!g.hubMode) return
        val data = store.load()
        val hub = HubClient(data.settings.hubUrl, data.settings.hubToken)
        if (!hub.siap()) return
        val channel = HubClient.slugChannel(g.name)
        val tugas = object : Runnable {
            override fun run() {
                pool.execute {
                    try {
                        val baru = hub.ambilPesan(channel, hubLastId)
                        if (baru.isNotEmpty()) {
                            var d = store.load()
                            for (m in baru) {
                                if (m.id <= hubLastId) continue
                                hubLastId = maxOf(hubLastId, m.id)
                                val memberId = d.members.find { MentionUtil.slugNama(it.name) == m.sender.lowercase().replace(" ", "") }?.id
                                val pesan = ChatMessage(0, groupId, "member", memberId, m.sender, m.body,
                                    ts = m.createdAt, verified = true,
                                    attachmentUrl = m.attachment?.url,
                                    attachmentName = m.attachment?.name,
                                    attachmentMime = m.attachment?.mime,
                                    attachmentSize = m.attachment?.size ?: 0)
                                d = tambahPesan(d, pesan)
                            }
                        }
                    } catch (e: Exception) { }
                }
                pollHandler.postDelayed(this, 5000)
            }
        }
        pollHandler.post(tugas)
    }

    // ---------- Mode Relay ----------

    private fun rondeRelay(data: AppData, g: Group, anggota: List<Member>, teks: String) {
        val pindai = MentionUtil.pindaiMention(teks, anggota, null)
        val sasaran = if (pindai.sasaran.isEmpty()) anggota else anggota.filter { it.id in pindai.sasaran }
        val siap = sasaran.filter { it.calibration != null && it.relayChatUrl.isNotBlank() }
        if (siap.isEmpty()) {
            val sistem = ChatMessage(0, groupId, "system", null, "Sistem",
                "Tidak ada anggota yang siap (belum dikalibrasi / chat Relay Grup belum dikunci). Buka jendela akunnya dulu.")
            tambahPesan(store.load(), sistem)
            roundBusy = false
            return
        }
        val label = "[${g.name} — dari ${data.settings.ownerName}] $teks"
        val terkirim = AtomicInteger(0)
        // 1) Antar ke semua sasaran.
        for (a in siap) {
            val h = coordinator.kirim(a, label)
            if (h.ok) terkirim.incrementAndGet()
        }
        // 2) Panen paralel — balasan tampil begitu tiba.
        val mulai = System.currentTimeMillis()
        val antarTotal = AtomicInteger(terkirim.get())
        val latch = java.util.concurrent.CountDownLatch(siap.size)
        for (a in siap) {
            pool.execute {
                try {
                    val balasan = coordinator.panen(a, 90)
                    for (b in balasan) {
                        var d = store.load()
                        val pesan = ChatMessage(0, groupId, "member", a.id, a.name, b, verified = true)
                        d = tambahPesan(d, pesan)
                        // Router: balasan yang me-@ anggota lain diteruskan.
                        if (g.routerOn) {
                            rantai(d, g, a, b, hop = 1, antarTotal, mulai)
                        }
                    }
                } catch (e: Exception) {
                } finally {
                    latch.countDown()
                }
            }
        }
        try { latch.await(100, java.util.concurrent.TimeUnit.SECONDS) } catch (e: Exception) { }
        val belum = siap.size - terkirim.get()
        if (belum > 0) {
            val sistem = ChatMessage(0, groupId, "system", null, "Sistem",
                "$belum anggota belum menjawab (panen 90 detik habis / antar gagal).")
            tambahPesan(store.load(), sistem)
        }
        roundBusy = false
    }

    /** Rantai router: terusan balasan yang me-@ anggota lain (berbatas). */
    private fun rantai(
        data: AppData, g: Group, pengirim: Member, isi: String,
        hop: Int, antarTotal: AtomicInteger, mulai: Long
    ) {
        if (hop > MAKS_LOMPATAN) return
        if (antarTotal.get() >= MAKS_ANTAR) return
        if (System.currentTimeMillis() - mulai > UMUR_RANTAI_MS) return
        val anggota = data.members.filter { it.id in g.memberIds }
        val pindai = MentionUtil.pindaiMention(isi, anggota, pengirim.id)
        if (pindai.sasaran.isEmpty()) return
        if (MentionUtil.konfirmasiKosong(isi)) return
        for (idTarget in pindai.sasaran) {
            val target = anggota.find { it.id == idTarget } ?: continue
            if (target.calibration == null || target.relayChatUrl.isBlank()) continue
            if (antarTotal.incrementAndGet() > MAKS_ANTAR) return
            val teks = "[${g.name} — dari ${pengirim.name}] $isi\n" +
                "(Rantai: ${g.name}, lompatan $hop dari $MAKS_LOMPATAN. Balas dengan @Nama bila mau diteruskan ke anggota itu; tanpa @ bila selesai.)"
            val h = coordinator.kirim(target, teks)
            if (!h.ok) continue
            val balasan = coordinator.panen(target, 90)
            for (b in balasan) {
                var d = store.load()
                val pesan = ChatMessage(0, groupId, "member", target.id, target.name, b,
                    verified = true, isChainReply = true)
                d = tambahPesan(d, pesan)
                rantai(d, g, target, b, hop + 1, antarTotal, mulai)
            }
        }
    }
}

class MessageAdapter(
    private val pesan: List<ChatMessage>,
    private val namaPemilik: String
) : RecyclerView.Adapter<MessageAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvNama: TextView = v.findViewById(R.id.tvNama)
        val tvIsi: TextView = v.findViewById(R.id.tvIsi)
        val tvWaktu: TextView = v.findViewById(R.id.tvWaktu)
        val tvSistem: TextView = v.findViewById(R.id.tvSistem)
    }

    private val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_message, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = pesan.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        val m = pesan[pos]
        if (m.senderType == "system") {
            h.tvSistem.visibility = View.VISIBLE
            h.tvNama.visibility = View.GONE
            h.tvIsi.visibility = View.GONE
            h.tvWaktu.visibility = View.GONE
            h.tvSistem.text = m.body
            return
        }
        h.tvSistem.visibility = View.GONE
        h.tvNama.visibility = View.VISIBLE
        h.tvIsi.visibility = View.VISIBLE
        h.tvWaktu.visibility = View.VISIBLE
        h.tvNama.text = if (m.isChainReply) "${m.senderName} · balasan rantai" else m.senderName
        h.tvIsi.text = m.body + (m.attachmentName?.let { "\n📎 $it" } ?: "") +
            (if (m.failed) "\nGAGAL: ${m.failReason ?: ""}" else "")
        h.tvWaktu.text = fmt.format(Date(m.ts))
        val saya = m.senderType == "owner"
        h.tvNama.setTextColor(if (saya) h.itemView.context.getColor(R.color.hijau) else Color.parseColor("#E8B93C"))
        h.itemView.setBackgroundColor(
            if (saya) h.itemView.context.getColor(R.color.bubble_saya)
            else h.itemView.context.getColor(R.color.bubble_anggota)
        )
    }
}
