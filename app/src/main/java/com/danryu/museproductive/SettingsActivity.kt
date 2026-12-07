package com.danryu.museproductive

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.danryu.museproductive.databinding.ActivitySettingsBinding

/** Pengaturan: nama pemilik, alamat situs Muse, alamat hub + token. */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var store: Store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = Store(this)

        val data = store.load()
        binding.etNamaPemilik.setText(data.settings.ownerName)
        binding.etAlamatMuse.setText(data.settings.museUrl)
        binding.etAlamatHub.setText(data.settings.hubUrl)
        binding.etTokenHub.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        binding.etTokenHub.hint = if (data.settings.hubToken.isBlank()) {
            "Tempel token hub sekali"
        } else {
            "Tersimpan: ${samarkanToken(data.settings.hubToken)} — kosongkan bila tidak diganti"
        }
        val versi = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
        } catch (e: Exception) {
            "?"
        }
        binding.tvVersi.text = "Muse Multiverse Android v$versi"

        binding.btnBack.setOnClickListener { finish() }
        binding.btnSimpan.setOnClickListener {
            val lama = store.load()
            val tokenBaru = binding.etTokenHub.text.toString().trim()
            val token = when {
                binding.cbHapusToken.isChecked -> ""
                tokenBaru.isNotBlank() -> tokenBaru
                else -> lama.settings.hubToken
            }
            val baru = lama.settings.copy(
                ownerName = binding.etNamaPemilik.text.toString().trim().ifBlank { lama.settings.ownerName },
                museUrl = binding.etAlamatMuse.text.toString().trim().ifBlank { lama.settings.museUrl },
                hubUrl = binding.etAlamatHub.text.toString().trim(),
                hubToken = token
            )
            store.save(lama.copy(settings = baru))
            Toast.makeText(this, "Pengaturan tersimpan", Toast.LENGTH_SHORT).show()
            finish()
        }
        binding.btnBaterai.setOnClickListener {
            // Pengecualian baterai supaya Android tidak mematikan bel di latar.
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )
            try {
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(this, "Tidak bisa membuka pengaturan baterai di HP ini", Toast.LENGTH_LONG).show()
            }
        }
    }
}
