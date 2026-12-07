package com.danryu.museproductive

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.danryu.museproductive.databinding.ActivityMainBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Layar utama: daftar chat grup + daftar akun + ringkasan pengaturan. */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: Store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = Store(this)

        binding.rvChat.layoutManager = LinearLayoutManager(this)
        binding.rvAkun.layoutManager = LinearLayoutManager(this)

        binding.btnTabChat.setOnClickListener { tampilkanTab(0) }
        binding.btnTabAkun.setOnClickListener { tampilkanTab(1) }
        binding.btnTabPengaturan.setOnClickListener { tampilkanTab(2) }
        binding.btnBroadcast.setOnClickListener { tampilkanTab(0) }
        binding.btnKalibrasiRelay.setOnClickListener { bukaKalibrasiAkunPertama() }
        binding.fabTambah.setOnClickListener {
            startActivity(Intent(this, AddAccountActivity::class.java))
        }
        binding.btnTambahAkun.setOnClickListener {
            startActivity(Intent(this, AddAccountActivity::class.java))
        }
        binding.btnBukaPengaturan.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.btnGrupBaru.setOnClickListener { dialogGrupBaru() }
    }

    override fun onResume() {
        super.onResume()
        muatUlang()
    }

    private fun tampilkanTab(tab: Int) {
        binding.viewChat.visibility = if (tab == 0) View.VISIBLE else View.GONE
        binding.viewAkun.visibility = if (tab == 1) View.VISIBLE else View.GONE
        binding.viewPengaturan.visibility = if (tab == 2) View.VISIBLE else View.GONE
        aturNav(binding.btnTabChat, tab == 0)
        aturNav(binding.btnTabAkun, tab == 1)
        aturNav(binding.btnTabPengaturan, tab == 2)
    }

    /** Tab aktif: pill putih + teks gelap; tab lain: transparan + teks redup. */
    private fun aturNav(btn: android.widget.Button, aktif: Boolean) {
        if (aktif) {
            btn.setBackgroundResource(R.drawable.bg_nav_active)
            btn.setTextColor(getColor(R.color.gelap))
        } else {
            btn.setBackgroundResource(android.R.color.transparent)
            btn.setTextColor(getColor(R.color.teks_redup))
        }
    }

    /** Kalibrasi relay hidup di jendela akun — buka akun pertama bila ada. */
    private fun bukaKalibrasiAkunPertama() {
        val pertama = store.load().members.firstOrNull()
        if (pertama == null) {
            startActivity(Intent(this, AddAccountActivity::class.java))
            return
        }
        val intent = Intent(this, Slots.activityClassFor(pertama.slot))
        intent.putExtra(AccountWebActivity.EXTRA_MEMBER_ID, pertama.id)
        startActivity(intent)
    }

    private fun muatUlang() {
        val data = store.load()
        binding.rvChat.adapter = GroupAdapter(data.groups, data.messages) { group ->
            val intent = Intent(this, GroupActivity::class.java)
            intent.putExtra(GroupActivity.EXTRA_GROUP_ID, group.id)
            startActivity(intent)
        }
        binding.rvAkun.adapter = MemberAdapter(data.members,
            onClick = { member ->
                val intent = Intent(this, Slots.activityClassFor(member.slot))
                intent.putExtra(AccountWebActivity.EXTRA_MEMBER_ID, member.id)
                startActivity(intent)
            },
            onLongClick = { member -> dialogHapusAkun(member) }
        )
        binding.tvPengaturanRingkasan.text =
            "Pemilik: ${data.settings.ownerName}\n" +
            "Situs Muse: ${data.settings.museUrl}\n" +
            "Alamat hub: ${data.settings.hubUrl.ifBlank { "(belum diatur — Mode Hub mati)" }}\n" +
            "Token hub: ${if (data.settings.hubToken.isBlank()) "(belum ada)" else "Tersimpan: " + samarkanToken(data.settings.hubToken)}\n" +
            "Akun: ${data.members.size} / ${Slots.MAX_SLOTS} slot"
        binding.tvKosongAkun.visibility = if (data.members.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun dialogGrupBaru() {
        val input = android.widget.EditText(this).apply { hint = "Nama grup baru" }
        AlertDialog.Builder(this)
            .setTitle("Grup baru")
            .setView(input)
            .setPositiveButton("Buat") { _, _ ->
                val nama = input.text.toString().trim()
                if (nama.isBlank()) return@setPositiveButton
                val data = store.load()
                val grup = Group(store.nextGroupId(data), nama)
                store.save(data.copy(groups = data.groups + grup))
                muatUlang()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun dialogHapusAkun(member: Member) {
        AlertDialog.Builder(this)
            .setTitle("Keluarkan akun?")
            .setMessage("${member.name} dikeluarkan dari daftar. Sesi login di HP ini TIDAK ikut terhapus — logout dari situs Muse di jendela akun bila mau memutusnya.")
            .setPositiveButton("Keluarkan") { _, _ ->
                val data = store.load()
                val members = data.members.filter { it.id != member.id }
                val groups = data.groups.map { g -> g.copy(memberIds = g.memberIds - member.id) }
                store.save(data.copy(members = members, groups = groups))
                muatUlang()
            }
            .setNegativeButton("Batal", null)
            .show()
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

class MemberAdapter(
    private val members: List<Member>,
    private val onClick: (Member) -> Unit,
    private val onLongClick: (Member) -> Unit
) : RecyclerView.Adapter<MemberAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvNama: TextView = v.findViewById(R.id.tvNama)
        val tvPeran: TextView = v.findViewById(R.id.tvPeran)
        val tvStatus: TextView = v.findViewById(R.id.tvStatus)
        val tvAvatar: TextView = v.findViewById(R.id.tvAvatar)
        val dot: View = v.findViewById(R.id.dotStatus)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_member, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = members.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        val m = members[pos]
        h.tvNama.text = m.name
        h.tvPeran.text = m.role
        h.tvAvatar.text = m.name.firstOrNull()?.toString() ?: "?"
        val warnaAvatar = try { Color.parseColor(m.color) } catch (e: Exception) {
            h.itemView.context.getColor(R.color.aksen)
        }
        h.tvAvatar.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(warnaAvatar)
        }
        val terkunci = m.calibration != null
        h.tvStatus.text = if (terkunci) "Siap menerima bel" else "Belum dikalibrasi"
        h.dot.setBackgroundColor(
            if (terkunci) h.itemView.context.getColor(R.color.hijau)
            else h.itemView.context.getColor(R.color.abu)
        )
        h.itemView.setOnClickListener { onClick(m) }
        h.itemView.setOnLongClickListener { onLongClick(m); true }
    }
}
