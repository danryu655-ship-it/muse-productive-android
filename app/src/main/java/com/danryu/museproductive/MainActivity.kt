package com.danryu.museproductive

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.danryu.museproductive.databinding.ActivityMainBinding
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Layar utama — gaya baru "elegan" (nav pill Akun / Monitor / Sesi /
 * Pengaturan, kartu kaca, wallpaper, tema terang/gelap).
 *
 * - Akun: kartu akun (foto/huruf, Edit • Reset), Broadcast, Muse Talk,
 *   Tambahkan Akun, Grup & Riwayat.
 * - Monitor: ringkasan sesi + grafik 7 hari + kartu per akun. Semua angka
 *   dari pemakaian lokal di HP ini; kuota/token Muse TIDAK bisa dibaca.
 * - Sesi: daftar 10 slot, buka jendela / tambah akun.
 * - Pengaturan: Grid/List, wallpaper (4 bawaan + custom), tema, tentang.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: Store
    private lateinit var usage: UsageStore
    private var tab = 0
    private val pool = Executors.newCachedThreadPool()

    private val pickWallpaper = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val out = File(filesDir, "wallpaper-custom.jpg")
            contentResolver.openInputStream(uri)?.use { masuk ->
                out.outputStream().use { keluar -> masuk.copyTo(keluar) }
            }
            setWallpaper("custom")
            Toast.makeText(this, "Wallpaper custom dipasang", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal membaca gambar: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = Store(this)
        usage = UsageStore(this)

        binding.rvAkun.layoutManager = LinearLayoutManager(this)
        binding.rvGrup.layoutManager = LinearLayoutManager(this)
        binding.rvMonitor.layoutManager = LinearLayoutManager(this)
        binding.rvSesi.layoutManager = LinearLayoutManager(this)

        binding.tabAkun.setOnClickListener { tampilkanTab(0) }
        binding.tabMonitor.setOnClickListener { tampilkanTab(1) }
        binding.tabSesi.setOnClickListener { tampilkanTab(2) }
        binding.tabPengaturan.setOnClickListener { tampilkanTab(3) }

        binding.btnBroadcast.setOnClickListener {
            startActivity(Intent(this, BroadcastActivity::class.java))
        }
        binding.btnMuseTalk.setOnClickListener { bukaMuseTalk() }
        binding.btnTambahAkun.setOnClickListener {
            startActivity(Intent(this, AddAccountActivity::class.java))
        }
        binding.btnGrupBaru.setOnClickListener { dialogGrupBaru() }

        binding.btnGrid.setOnClickListener { setGrid(true) }
        binding.btnList.setOnClickListener { setGrid(false) }
        binding.ivWpBukit.setOnClickListener { setWallpaper("bukit") }
        binding.ivWpSenja.setOnClickListener { setWallpaper("senja") }
        binding.ivWpMalam.setOnClickListener { setWallpaper("malam") }
        binding.ivWpLavender.setOnClickListener { setWallpaper("lavender") }
        binding.btnWallpaperCustom.setOnClickListener { pickWallpaper.launch("image/*") }
        binding.btnTemaTerang.setOnClickListener { setTema("light") }
        binding.btnTemaGelap.setOnClickListener { setTema("dark") }
        binding.btnTemaSistem.setOnClickListener { setTema("system") }
        binding.btnLanjutan.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        tampilkanTab(0)
    }

    override fun onResume() {
        super.onResume()
        muatUlang()
    }

    override fun onDestroy() {
        pool.shutdownNow()
        super.onDestroy()
    }

    // ---------- Tab ----------

    private fun tampilkanTab(nomor: Int) {
        tab = nomor
        binding.headerAkun.visibility = if (nomor == 0) View.VISIBLE else View.GONE
        binding.viewAkun.visibility = if (nomor == 0) View.VISIBLE else View.GONE
        binding.viewMonitor.visibility = if (nomor == 1) View.VISIBLE else View.GONE
        binding.viewSesi.visibility = if (nomor == 2) View.VISIBLE else View.GONE
        binding.viewPengaturan.visibility = if (nomor == 3) View.VISIBLE else View.GONE
        aturNav(binding.tabAkun, binding.ivTabAkun, binding.tvTabAkun, nomor == 0)
        aturNav(binding.tabMonitor, binding.ivTabMonitor, binding.tvTabMonitor, nomor == 1)
        aturNav(binding.tabSesi, binding.ivTabSesi, binding.tvTabSesi, nomor == 2)
        aturNav(binding.tabPengaturan, binding.ivTabPengaturan, binding.tvTabPengaturan, nomor == 3)
    }

    private fun aturNav(wadah: LinearLayout, ikon: ImageView, label: TextView, aktif: Boolean) {
        wadah.setBackgroundResource(
            if (aktif) R.drawable.bg_nav_active else android.R.color.transparent
        )
        val warna = getColor(if (aktif) R.color.pill_text else R.color.teks_redup)
        ikon.imageTintList = ColorStateList.valueOf(warna)
        label.setTextColor(warna)
        label.setTypeface(null, if (aktif) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
    }

    // ---------- Muat ulang ----------

    private fun muatUlang() {
        val data = store.load()
        val pakai = usage.load()

        // Akun
        binding.rvAkun.adapter = MemberAdapter(data.members, pakai,
            onClick = { bukaAkun(it) },
            onLongClick = { dialogHapusAkun(it) },
            onEdit = { dialogEditAkun(it) },
            onReset = { dialogResetAkun(it) })
        binding.tvKosongAkun.visibility = if (data.members.isEmpty()) View.VISIBLE else View.GONE

        // Grup & Riwayat
        binding.rvGrup.adapter = GroupAdapter(data.groups, data.messages) { g ->
            val intent = Intent(this, GroupActivity::class.java)
            intent.putExtra(GroupActivity.EXTRA_GROUP_ID, g.id)
            startActivity(intent)
        }

        // Monitor
        val siap = data.members.count { it.calibration != null && it.relayChatUrl.isNotBlank() }
        val fmtHari = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val kal = Calendar.getInstance()
        var minggu = 0
        var total = 0
        val tujuhHari = mutableListOf<Pair<String, Int>>()
        for (i in 6 downTo 0) {
            kal.time = Date()
            kal.add(Calendar.DAY_OF_YEAR, -i)
            val kunci = fmtHari.format(kal.time)
            val label = SimpleDateFormat("EEE", Locale("id")).format(kal.time).take(3)
                .replaceFirstChar { it.uppercase() }
            var jumlah = 0
            for ((_, u) in pakai.members) {
                jumlah += u.byDay[kunci] ?: 0
                if (i == 6) total += u.totalOpens
            }
            minggu += jumlah
            tujuhHari.add(label to jumlah)
        }
        binding.tvSesiMinggu.text = "$minggu sesi minggu ini"
        binding.tvStatProfil.text = "${data.members.size} Akun"
        binding.tvStatSiap.text = "$siap/${data.members.size}"
        binding.tvStatMinggu.text = "$minggu"
        binding.tvStatTotal.text = "${total}x"
        gambarGrafik(tujuhHari)
        binding.rvMonitor.adapter = MonitorAdapter(data.members, pakai)

        // Sesi
        binding.rvSesi.adapter = SlotAdapter(data.members,
            onBuka = { bukaAkun(it) },
            onTambah = { startActivity(Intent(this, AddAccountActivity::class.java)) })

        // Pengaturan
        segarkanPengaturan(data.settings)
        terapkanWallpaper()
    }

    /** Grafik batang 7 hari, dibangun dari data pemakaian lokal. */
    private fun gambarGrafik(hari: List<Pair<String, Int>>) {
        val wadah = binding.llBarChart
        wadah.removeAllViews()
        val maks = (hari.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
        val tinggiMaksDp = 96
        val dens = resources.displayMetrics.density
        for ((label, jumlah) in hari) {
            val kolom = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            }
            val tvNilai = TextView(this).apply {
                text = "$jumlah"
                setTextColor(getColor(R.color.teks_redup))
                textSize = 11f
                gravity = android.view.Gravity.CENTER
            }
            val tinggi = ((jumlah.toFloat() / maks) * tinggiMaksDp * dens).toInt()
                .coerceAtLeast(if (jumlah > 0) (8 * dens).toInt() else 2)
            val batang = View(this).apply {
                setBackgroundResource(R.drawable.bg_bar)
                layoutParams = LinearLayout.LayoutParams((28 * dens).toInt(), tinggi).apply {
                    topMargin = (4 * dens).toInt()
                }
            }
            val tvHari = TextView(this).apply {
                text = label
                setTextColor(getColor(R.color.teks_redup))
                textSize = 11f
                gravity = android.view.Gravity.CENTER
                setPadding(0, (4 * dens).toInt(), 0, 0)
            }
            kolom.addView(tvNilai)
            kolom.addView(batang)
            kolom.addView(tvHari)
            wadah.addView(kolom)
        }
    }

    // ---------- Pengaturan (tampilan) ----------

    private fun segarkanPengaturan(s: Settings) {
        // Grid / List
        val aktifGrid = s.accountGrid
        binding.btnGrid.setBackgroundResource(if (aktifGrid) R.drawable.bg_segment_active else android.R.color.transparent)
        binding.btnGrid.setTextColor(getColor(if (aktifGrid) R.color.pill_text else R.color.teks))
        binding.btnList.setBackgroundResource(if (!aktifGrid) R.drawable.bg_segment_active else android.R.color.transparent)
        binding.btnList.setTextColor(getColor(if (!aktifGrid) R.color.pill_text else R.color.teks))
        binding.rvAkun.layoutManager =
            if (aktifGrid) GridLayoutManager(this, 2) else LinearLayoutManager(this)
        // Tema
        val mode = s.themeMode
        val peta = listOf(
            Triple(binding.btnTemaTerang, "light", mode == "light"),
            Triple(binding.btnTemaGelap, "dark", mode == "dark"),
            Triple(binding.btnTemaSistem, "system", mode == "system")
        )
        for ((btn, _, aktif) in peta) {
            btn.setBackgroundResource(if (aktif) R.drawable.bg_segment_active else android.R.color.transparent)
            btn.setTextColor(getColor(if (aktif) R.color.pill_text else R.color.teks))
            btn.setTypeface(null, if (aktif) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
        // Wallpaper
        val pilihan = mapOf(
            "bukit" to binding.ivWpBukit,
            "senja" to binding.ivWpSenja,
            "malam" to binding.ivWpMalam,
            "lavender" to binding.ivWpLavender
        )
        for ((nama, iv) in pilihan) {
            iv.setBackgroundResource(
                if (s.wallpaper == nama) R.drawable.bg_thumb_selected else R.drawable.bg_card_rounded
            )
        }
        binding.tvWallpaperAktif.text = when (s.wallpaper) {
            "bukit" -> "Wallpaper aktif: Bukit"
            "senja" -> "Wallpaper aktif: Senja"
            "malam" -> "Wallpaper aktif: Malam"
            "lavender" -> "Wallpaper aktif: Lavender"
            "custom" -> "Wallpaper aktif: Custom"
            else -> "Wallpaper aktif: Gradasi"
        }
        binding.tvVersi.text = "Tentang Muse Multiverse — Versi ${versiAplikasi()}"
    }

    private fun versiAplikasi(): String {
        return try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
        } catch (e: Exception) {
            "?"
        }
    }

    private fun simpanPengaturan(ubah: (Settings) -> Settings) {
        val data = store.load()
        store.save(data.copy(settings = ubah(data.settings)))
    }

    private fun setGrid(grid: Boolean) {
        simpanPengaturan { it.copy(accountGrid = grid) }
        muatUlang()
    }

    private fun setTema(mode: String) {
        simpanPengaturan { it.copy(themeMode = mode) }
        terapkanTema(mode)
        recreate()
    }

    private fun setWallpaper(nama: String) {
        simpanPengaturan { it.copy(wallpaper = nama) }
        terapkanWallpaper()
        segarkanPengaturan(store.load().settings)
    }

    private fun terapkanWallpaper() {
        val nama = store.load().settings.wallpaper
        val iv = binding.ivWallpaper
        when (nama) {
            "bukit" -> { iv.setImageResource(R.drawable.wallpaper_bukit); binding.vScrim.alpha = 0.45f }
            "senja" -> { iv.setImageResource(R.drawable.wallpaper_senja); binding.vScrim.alpha = 0.45f }
            "malam" -> { iv.setImageResource(R.drawable.wallpaper_malam); binding.vScrim.alpha = 0.45f }
            "lavender" -> { iv.setImageResource(R.drawable.wallpaper_lavender); binding.vScrim.alpha = 0.45f }
            "custom" -> {
                val file = File(filesDir, "wallpaper-custom.jpg")
                val bmp = if (file.exists()) {
                    android.graphics.BitmapFactory.decodeFile(file.absolutePath)
                } else null
                if (bmp != null) {
                    iv.setImageDrawable(BitmapDrawable(resources, bmp))
                    binding.vScrim.alpha = 0.45f
                } else {
                    iv.setImageResource(R.drawable.bg_gradient); binding.vScrim.alpha = 0f
                }
            }
            else -> { iv.setImageResource(R.drawable.bg_gradient); binding.vScrim.alpha = 0f }
        }
    }

    // ---------- Aksi akun ----------

    private fun bukaAkun(member: Member) {
        usage.recordOpen(member.id)
        val intent = Intent(this, Slots.activityClassFor(member.slot))
        intent.putExtra(AccountWebActivity.EXTRA_MEMBER_ID, member.id)
        startActivity(intent)
    }

    private fun bukaMuseTalk() {
        val data = store.load()
        val grup = data.groups.firstOrNull() ?: return
        val intent = Intent(this, GroupActivity::class.java)
        intent.putExtra(GroupActivity.EXTRA_GROUP_ID, grup.id)
        startActivity(intent)
    }

    private fun dialogEditAkun(member: Member) {
        val wadah = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 8)
        }
        val etNama = EditText(this).apply { setText(member.name); hint = "Nama akun" }
        val etPeran = EditText(this).apply { setText(member.role); hint = "Peran" }
        wadah.addView(etNama)
        wadah.addView(etPeran)
        AlertDialog.Builder(this)
            .setTitle("Edit akun")
            .setView(wadah)
            .setPositiveButton("Simpan") { _, _ ->
                val nama = etNama.text.toString().trim()
                val peran = etPeran.text.toString().trim()
                if (nama.isBlank()) {
                    Toast.makeText(this, "Nama tidak boleh kosong", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val data = store.load()
                val members = data.members.map {
                    if (it.id == member.id) it.copy(name = nama, role = peran) else it
                }
                store.save(data.copy(members = members))
                muatUlang()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun dialogResetAkun(member: Member) {
        AlertDialog.Builder(this)
            .setTitle("Reset kalibrasi ${member.name}?")
            .setMessage("Kalibrasi relay akun ini dihapus. Akun tidak terhapus — buka jendela akunnya untuk kalibrasi ulang.")
            .setPositiveButton("Reset") { _, _ ->
                val data = store.load()
                val members = data.members.map {
                    if (it.id == member.id) it.copy(calibration = null) else it
                }
                store.save(data.copy(members = members))
                Toast.makeText(this, "Kalibrasi ${member.name} direset", Toast.LENGTH_SHORT).show()
                muatUlang()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun dialogHapusAkun(member: Member) {
        AlertDialog.Builder(this)
            .setTitle("Hapus akun ${member.name}?")
            .setMessage("Akun ini dikeluarkan dari aplikasi (maks 10 akun). Sesi login di HP tidak dihapus, tapi jendela akun ini tidak bisa dibuka lagi.")
            .setPositiveButton("Hapus") { _, _ ->
                val data = store.load()
                val members = data.members.filterNot { it.id == member.id }
                val groups = data.groups.map { g ->
                    g.copy(memberIds = g.memberIds.filterNot { it == member.id })
                }
                store.save(data.copy(members = members, groups = groups))
                Toast.makeText(this, "Akun ${member.name} dihapus", Toast.LENGTH_SHORT).show()
                muatUlang()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun dialogGrupBaru() {
        val et = EditText(this).apply { hint = "Nama grup" }
        AlertDialog.Builder(this)
            .setTitle("Grup baru")
            .setView(et)
            .setPositiveButton("Buat") { _, _ ->
                val nama = et.text.toString().trim()
                if (nama.isBlank()) return@setPositiveButton
                val data = store.load()
                val g = Group(store.nextGroupId(data), nama)
                store.save(data.copy(groups = data.groups + g))
                val intent = Intent(this, GroupActivity::class.java)
                intent.putExtra(GroupActivity.EXTRA_GROUP_ID, g.id)
                startActivity(intent)
            }
            .setNegativeButton("Batal", null)
            .show()
    }
}

/** Terapkan mode malam dari pengaturan; dipanggil Application + saat ganti tema. */
fun terapkanTema(mode: String) {
    AppCompatDelegate.setDefaultNightMode(
        when (mode) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
    )
}

// ---------- Adapter ----------

class MemberAdapter(
    private val members: List<Member>,
    private val usage: UsageData,
    private val onClick: (Member) -> Unit,
    private val onLongClick: (Member) -> Unit,
    private val onEdit: (Member) -> Unit,
    private val onReset: (Member) -> Unit
) : RecyclerView.Adapter<MemberAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvNama: TextView = v.findViewById(R.id.tvNama)
        val tvPeran: TextView = v.findViewById(R.id.tvPeran)
        val tvStatus: TextView = v.findViewById(R.id.tvStatus)
        val tvAvatar: TextView = v.findViewById(R.id.tvAvatar)
        val ivFoto: ImageView = v.findViewById(R.id.ivFoto)
        val tvEdit: TextView = v.findViewById(R.id.tvEdit)
        val tvReset: TextView = v.findViewById(R.id.tvReset)
    }

    private val fmtJam = SimpleDateFormat("HH:mm", Locale.getDefault())

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_member, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = members.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        val m = members[pos]
        val u = usage.members[m.id.toString()]
        h.tvNama.text = m.name
        h.tvPeran.text = if (m.role.isBlank()) "Akun ${m.slot}" else m.role
        val siap = m.calibration != null && m.relayChatUrl.isNotBlank()
        if (siap) {
            h.tvStatus.text = if (u != null && u.lastOpenedAt > 0) {
                "Aktif, terakhir ${fmtJam.format(Date(u.lastOpenedAt))}"
            } else {
                "Siap menerima bel"
            }
            h.tvStatus.setTextColor(h.itemView.context.getColor(R.color.hijau))
        } else {
            h.tvStatus.text = "Belum dikalibrasi"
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
        h.itemView.setOnClickListener { onClick(m) }
        h.itemView.setOnLongClickListener { onLongClick(m); true }
        h.tvEdit.setOnClickListener { onEdit(m) }
        h.tvReset.setOnClickListener { onReset(m) }
    }
}

class GroupAdapter(
    private val groups: List<Group>,
    private val messages: List<ChatMessage>,
    private val onClick: (Group) -> Unit
) : RecyclerView.Adapter<GroupAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvNama: TextView = v.findViewById(R.id.tvNama)
        val tvTerakhir: TextView = v.findViewById(R.id.tvTerakhir)
        val tvWaktu: TextView = v.findViewById(R.id.tvWaktu)
        val tvAvatar: TextView = v.findViewById(R.id.tvAvatar)
    }

    private val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_chat, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = groups.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        val g = groups[pos]
        val last = messages.filter { it.groupId == g.id }.maxByOrNull { it.id }
        h.tvNama.text = g.name
        h.tvAvatar.text = g.name.firstOrNull()?.toString() ?: "?"
        h.tvTerakhir.text = last?.let { "${it.senderName}: ${it.body}" } ?: "(belum ada pesan)"
        h.tvWaktu.text = last?.let { fmt.format(Date(it.ts)) } ?: ""
        h.itemView.setOnClickListener { onClick(g) }
    }
}

class MonitorAdapter(
    private val members: List<Member>,
    private val usage: UsageData
) : RecyclerView.Adapter<MonitorAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvNama: TextView = v.findViewById(R.id.tvNama)
        val tvStatus: TextView = v.findViewById(R.id.tvStatus)
        val tvTerakhir: TextView = v.findViewById(R.id.tvTerakhir)
        val tvDibuka: TextView = v.findViewById(R.id.tvDibuka)
        val tvAvatar: TextView = v.findViewById(R.id.tvAvatar)
        val ivFoto: ImageView = v.findViewById(R.id.ivFoto)
    }

    private val fmtJam = SimpleDateFormat("HH:mm", Locale.getDefault())

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_monitor_akun, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = members.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        val m = members[pos]
        val u = usage.members[m.id.toString()]
        h.tvNama.text = m.name
        val siap = m.calibration != null && m.relayChatUrl.isNotBlank()
        if (siap) {
            h.tvStatus.text = "● Sudah masuk"
            h.tvStatus.setTextColor(h.itemView.context.getColor(R.color.hijau))
        } else {
            h.tvStatus.text = "○ Belum dikalibrasi"
            h.tvStatus.setTextColor(h.itemView.context.getColor(R.color.teks_redup))
        }
        h.tvTerakhir.text = if (u != null && u.lastOpenedAt > 0) {
            "Terakhir dibuka: ${fmtJam.format(Date(u.lastOpenedAt))}"
        } else {
            "Belum pernah dibuka"
        }
        h.tvDibuka.text = "Dibuka: ${u?.totalOpens ?: 0}x"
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
    }
}

class SlotAdapter(
    private val members: List<Member>,
    private val onBuka: (Member) -> Unit,
    private val onTambah: () -> Unit
) : RecyclerView.Adapter<SlotAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvSlot: TextView = v.findViewById(R.id.tvSlot)
        val tvNama: TextView = v.findViewById(R.id.tvNama)
        val tvStatus: TextView = v.findViewById(R.id.tvStatus)
        val btnAksi: android.widget.Button = v.findViewById(R.id.btnAksi)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_slot, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = 10

    override fun onBindViewHolder(h: VH, pos: Int) {
        val slot = pos + 1
        val m = members.find { it.slot == slot }
        h.tvSlot.text = "Slot $slot"
        if (m == null) {
            h.tvNama.text = "(kosong)"
            h.tvStatus.text = "Slot kosong"
            h.tvStatus.setTextColor(h.itemView.context.getColor(R.color.teks_redup))
            h.btnAksi.text = "Tambah"
            h.btnAksi.setOnClickListener { onTambah() }
        } else {
            h.tvNama.text = m.name
            val siap = m.calibration != null && m.relayChatUrl.isNotBlank()
            h.tvStatus.text = if (siap) "Siap menerima bel" else "Belum dikalibrasi"
            h.tvStatus.setTextColor(
                h.itemView.context.getColor(if (siap) R.color.hijau else R.color.teks_redup)
            )
            h.btnAksi.text = "Buka"
            h.btnAksi.setOnClickListener { onBuka(m) }
        }
    }
}
