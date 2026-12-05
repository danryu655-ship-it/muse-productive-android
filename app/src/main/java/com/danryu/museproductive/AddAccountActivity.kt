package com.danryu.museproductive

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.danryu.museproductive.databinding.ActivityAddAccountBinding
import kotlin.random.Random

/** Tambah akun: nama + peran → slot kosong pertama → buka jendela akun buat login. */
class AddAccountActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAddAccountBinding
    private lateinit var store: Store

    private val WARNA = listOf("#e4572e", "#0e7c86", "#d9930d", "#7c4d9e", "#b83a6e", "#2f5233", "#1f6f8b", "#8b5e3c", "#4a6fa5", "#6b8e23")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddAccountBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = Store(this)

        binding.btnBatal.setOnClickListener { finish() }
        binding.btnTambah.setOnClickListener {
            val nama = binding.etNama.text.toString().trim()
            val peran = binding.etPeran.text.toString().trim()
            if (nama.isBlank()) {
                Toast.makeText(this, "Isi dulu nama akun", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val data = store.load()
            val slot = Slots.firstFreeSlot(data.members.map { it.slot }.toSet())
            if (slot == 0) {
                Toast.makeText(this, "Slot penuh (maks ${Slots.MAX_SLOTS} akun)", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val member = Member(
                id = store.nextMemberId(data),
                name = nama,
                role = peran.ifBlank { "Anggota" },
                color = WARNA[(slot - 1) % WARNA.size],
                slot = slot,
                persona = "Halo! Perkenalan dulu: di tim kami, nama kamu $nama dan peranmu ${peran.ifBlank { "anggota" }}. " +
                    "Mulai sekarang jawablah selalu sebagai $nama: santai, singkat seperti chat, Bahasa Indonesia.",
                hubSlug = MentionUtil.slugNama(nama)
            )
            store.save(data.copy(members = data.members + member))
            Toast.makeText(this, "Akun $nama dibuat di slot $slot — sekarang login di jendelanya", Toast.LENGTH_LONG).show()
            val intent = Intent(this, Slots.activityClassFor(slot))
            intent.putExtra(AccountWebActivity.EXTRA_MEMBER_ID, member.id)
            startActivity(intent)
            finish()
        }
    }
}
