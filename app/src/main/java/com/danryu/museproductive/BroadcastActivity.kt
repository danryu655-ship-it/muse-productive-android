package com.danryu.museproductive

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.danryu.museproductive.databinding.ActivityBroadcastBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Layar Broadcast: satu pesan ke banyak akun.
 *
 * Kirim: pesan diantar lewat relay ke chat Relay Grup tiap akun yang
 * dipilih (satu per satu), sama seperti ronde grup. Pesan + daftar
 * sasaran disimpan sebagai grup "Broadcast — HH:mm" supaya riwayatnya
 * bisa dibuka lagi dari tab Akun.
 *
 * Bangunkan Semua: memuat chat relay tiap akun terpilih (tanpa mengirim
 * pesan) — menghangatkan WebView relay-nya.
 */
class BroadcastActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBroadcastBinding
    private lateinit var store: Store
    private lateinit var coordinator: RelayCoordinator
    private var members: List<Member> = emptyList()
    private val dipilih = mutableSetOf<Long>()
    private val statusKirim = mutableMapOf<Long, String>()
    private val pool = Executors.newCachedThreadPool()
    private var sibuk = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBroadcastBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = Store(this)
        coordinator = RelayCoordinator(this)

        binding.rvAkun.layoutManager = LinearLayoutManager(this)
        binding.btnBack.setOnClickListener { finish() }
        binding.chipCek.setOnClickListener {
            binding.etPesan.setText("Cek Muse Talk ya, ada pesan baru di sana.")
        }
        binding.chipProgres.setOnClickListener {
            binding.etPesan.setText("Lapor progres terbaru ya.")
        }
        binding.chipStok.setOnClickListener {
            binding.etPesan.setText("Cek stok terbaru ya.")
        }
        binding.swSemua.setOnCheckedChangeListener { _, nyala ->
            if (nyala) dipilih.addAll(members.filter { siap(it) }.map { it.id })
            else dipilih.clear()
            segarkan()
        }
        binding.btnKirim.setOnClickListener { kirimBroadcast() }
        binding.btnBangunkan.setOnClickListener { bangunkanSemua() }
        muat()
    }

    override fun onDestroy() {
        coordinator.unbindAll()
        pool.shutdownNow()
        super.onDestroy()
    }

    private fun siap(m: Member): Boolean =
        m.calibration != null && m.relayChatUrl.isNotBlank()

    private fun muat() {
        val data = store.load()
        members = data.members
        if (dipilih.isEmpty()) dipilih.addAll(members.filter { siap(it) }.map { it.id })
        binding.swSemua.isChecked = members.filter { siap(it) }.all { it.id in dipilih }
        segarkan()
    }

    private fun segarkan() {
        val n = dipilih.size
        binding.tvDipilih.text = getString(R.string.dipilih, n)
        binding.btnKirim.text = getString(R.string.kirim_ke, n)
        binding.rvAkun.adapter = BroadcastAdapter(members, dipilih, statusKirim) { m ->
            if (m.id in dipilih) dipilih.remove(m.id) else dipilih.add(m.id)
            segarkan()
        }
    }

    private fun kirimBroadcast() {
        val teks = binding.etPesan.text.toString().trim()
        if (teks.isBlank()) {
            Toast.makeText(this, "Tulis dulu pesannya", Toast.LENGTH_SHORT).show()
            return
        }
        if (dipilih.isEmpty() || sibuk) return
        val data = store.load()
        val sasaran = data.members.filter { it.id in dipilih && siap(it) }
        if (sasaran.isEmpty()) {
            Toast.makeText(this, "Tidak ada akun yang siap — kalibrasi dulu akunnya", Toast.LENGTH_LONG).show()
            return
        }
        // Simpan sebagai grup supaya riwayatnya bisa dibuka lagi.
        val jam = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val grup = Group(store.nextGroupId(data), "Broadcast — $jam", "", sasaran.map { it.id })
        var dataBaru = data.copy(groups = data.groups + grup)
        val pesan = ChatMessage(0, grup.id, "owner", null, data.settings.ownerName, teks, verified = true)
        dataBaru = dataBaru.copy(messages = dataBaru.messages + pesan.copy(id = store.nextMessageId(dataBaru)))
        store.save(dataBaru)

        sibuk = true
        binding.btnKirim.isEnabled = false
        binding.btnBangunkan.isEnabled = false
        pool.execute {
            var terkirim = 0
            for (m in sasaran) {
                val h = coordinator.kirim(m, "[Broadcast — dari ${data.settings.ownerName}] $teks")
                if (h.ok) terkirim++
                statusKirim[m.id] = if (h.ok) "Terkirim ✓" else "Gagal: ${h.galat}"
                runOnUiThread { segarkan() }
            }
            runOnUiThread {
                sibuk = false
                binding.btnKirim.isEnabled = true
                binding.btnBangunkan.isEnabled = true
                Toast.makeText(
                    this,
                    "Terkirim ke $terkirim dari ${sasaran.size} akun",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun bangunkanSemua() {
        if (dipilih.isEmpty() || sibuk) return
        val data = store.load()
        val sasaran = data.members.filter { it.id in dipilih && siap(it) }
        if (sasaran.isEmpty()) {
            Toast.makeText(this, "Tidak ada akun yang siap — kalibrasi dulu akunnya", Toast.LENGTH_LONG).show()
            return
        }
        sibuk = true
        binding.btnKirim.isEnabled = false
        binding.btnBangunkan.isEnabled = false
        pool.execute {
            var bangun = 0
            for (m in sasaran) {
                val h = coordinator.muatChat(m)
                if (h.ok) bangun++
                statusKirim[m.id] = if (h.ok) "Dibangunkan ✓" else "Gagal bangun"
                runOnUiThread { segarkan() }
            }
            runOnUiThread {
                sibuk = false
                binding.btnKirim.isEnabled = true
                binding.btnBangunkan.isEnabled = true
                Toast.makeText(this, "Selesai membangunkan $bangun akun", Toast.LENGTH_LONG).show()
            }
        }
    }
}

class BroadcastAdapter(
    private val members: List<Member>,
    private val dipilih: Set<Long>,
    private val statusKirim: Map<Long, String>,
    private val onToggle: (Member) -> Unit
) : RecyclerView.Adapter<BroadcastAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvNama: TextView = v.findViewById(R.id.tvNama)
        val tvStatus: TextView = v.findViewById(R.id.tvStatus)
        val tvAvatar: TextView = v.findViewById(R.id.tvAvatar)
        val ivFoto: ImageView = v.findViewById(R.id.ivFoto)
        val cbPilih: CheckBox = v.findViewById(R.id.cbPilih)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_broadcast_akun, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = members.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        val m = members[pos]
        val siap = m.calibration != null && m.relayChatUrl.isNotBlank()
        h.tvNama.text = m.name
        val hasil = statusKirim[m.id]
        if (hasil != null) {
            h.tvStatus.text = hasil
            h.tvStatus.setTextColor(
                h.itemView.context.getColor(if (hasil.startsWith("Gagal")) R.color.merah else R.color.hijau)
            )
        } else if (siap) {
            h.tvStatus.text = "Siap kirim"
            h.tvStatus.setTextColor(h.itemView.context.getColor(R.color.hijau))
        } else {
            h.tvStatus.text = "Belum siap — kalibrasi dulu"
            h.tvStatus.setTextColor(h.itemView.context.getColor(R.color.teks_redup))
        }
        val foto = bitmapDariDataUrl(m.photoDataUrl)
        if (foto != null) {
            h.ivFoto.setImageBitmap(foto)
            h.ivFoto.visibility = View.VISIBLE
            h.tvAvatar.visibility = View.GONE
        } else {
            h.tvAvatar.text = m.name.firstOrNull()?.uppercase() ?: "?"
            val warnaAvatar = try { Color.parseColor(m.color) } catch (e: Exception) {
                h.itemView.context.getColor(R.color.aksen)
            }
            val bg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(warnaAvatar)
            }
            h.tvAvatar.background = bg
            h.tvAvatar.visibility = View.VISIBLE
            h.ivFoto.visibility = View.GONE
        }
        h.cbPilih.isEnabled = siap
        h.cbPilih.isChecked = m.id in dipilih
        h.cbPilih.setOnCheckedChangeListener { _, _ -> }
        h.cbPilih.setOnClickListener { onToggle(m) }
        h.itemView.setOnClickListener { if (siap) onToggle(m) }
    }
}
