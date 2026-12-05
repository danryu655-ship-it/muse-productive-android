package com.danryu.museproductive

/**
 * Util mention + anti-loop (logika murni, bisa diuji tanpa Android).
 *
 * - @Nama / @NamaDepan / @all / @semua di pesan → sasaran bel.
 * - Konfirmasi kosong ("Siap", "Oke", "Hadir" … 1–4 kata saja) TIDAK PERNAH
 *   membel/membangunkan — obat rantai "Siap @luna" → "Siap @ariel" tanpa henti.
 */
object MentionUtil {

    private val KONFIRMASI = setOf(
        "siap", "oke", "ok", "hadir", "aman", "masuk", "diterima", "tes",
        "beb", "ya", "iya", "baik", "beres", "noted", "mantap"
    )

    /** Slug dari nama tampil: huruf kecil, spasi → tidak ada, sisanya dibuang. */
    fun slugNama(nama: String): String =
        nama.lowercase().replace(" ", "").replace(Regex("[^a-z0-9]"), "")

    /** Nama depan (kata pertama nama tampil). */
    fun namaDepan(nama: String): String = nama.trim().split(" ").firstOrNull() ?: nama

    data class HasilPindai(val semua: Boolean, val sasaran: Set<Long>)

    /**
     * Pindai @ di pesan. @all/@semua → semua anggota kecuali pengirim.
     * @Nama (lengkap/depan) → anggota itu. Diri sendiri, nama asing, dan
     * @pemilik tidak pernah jadi sasaran.
     */
    fun pindaiMention(
        teks: String,
        anggota: List<Member>,
        pengirimId: Long?,
        idPemilik: Long = -1L
    ): HasilPindai {
        val lower = teks.lowercase()
        val tokenAll = Regex("@(all|semua)(?![a-z0-9])").containsMatchIn(lower)
        if (tokenAll) {
            return HasilPindai(true, anggota.map { it.id }.toSet() - setOfNotNull(pengirimId))
        }
        val sasaran = mutableSetOf<Long>()
        for (a in anggota) {
            if (a.id == pengirimId || a.id == idPemilik) continue
            val slug = slugNama(a.name)
            val depan = slugNama(namaDepan(a.name))
            val pola = Regex("@($slug|$depan)(?![a-z0-9])")
            if (pola.containsMatchIn(lower)) sasaran.add(a.id)
        }
        return HasilPindai(false, sasaran)
    }

    /** Benar bila pesan HANYA konfirmasi kosong (1–4 kata, semua kata konfirmasi). */
    fun konfirmasiKosong(teks: String): Boolean {
        var s = teks.lowercase()
        s = s.replace(Regex("@[a-z0-9_]+"), " ")
        s = s.replace(Regex("[^a-z0-9 ]"), " ")
        val kata = s.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (kata.isEmpty() || kata.size > 4) return false
        if (kata.any { it.any { ch -> ch.isDigit() } }) return false
        return kata.all { it in KONFIRMASI }
    }
}
