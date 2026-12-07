package com.danryu.museproductive

import android.app.Application
import android.os.Build
import android.webkit.WebView

/**
 * WAJIB buat multi-proses WebView: tiap proses non-utama yang memakai
 * WebView harus memanggil setDataDirectorySuffix SEBELUM WebView pertama
 * dibuat, kalau tidak aplikasi crash. Dipanggil di sini, di onCreate,
 * sebelum komponen apa pun sempat membuat WebView.
 */
class MpApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Terapkan tema tersimpan (Terang/Gelap/Ikuti sistem) sebelum layar
        // pertama dibuat.
        try {
            val mode = Store(this).load().settings.themeMode
            terapkanTema(mode)
        } catch (e: Exception) {
        }
        val proc: String? = if (Build.VERSION.SDK_INT >= 28) {
            Application.getProcessName()
        } else {
            null
        }
        if (proc != null && proc.contains(":slot")) {
            val suffix = proc.substringAfter(":")
            try {
                WebView.setDataDirectorySuffix(suffix)
            } catch (e: Exception) {
                // Sudah dipanggil / tidak didukung: lanjut apa adanya.
            }
        }
    }
}
