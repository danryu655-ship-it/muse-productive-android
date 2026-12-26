# Muse Productive — Android

Aplikasi Android yang menyatukan **beberapa akun Muse berbeda** dalam satu
grup chat. Tiap akun punya ruang sendiri di dalam aplikasi, dan semua akun
bertemu di ruang grup: pesan yang diketik pemilik di grup diteruskan ke
chat tiap akun, lalu balasan tiap akun dipanen kembali ke grup.

Aplikasi independen — bukan produk Meta. Dibangun dari nol (native Kotlin).

## Proyeksi tampilan (mockup)

![Mockup proyeksi tampilan Muse Multiverse](docs/mockup-tampilan.svg)

Ini **mockup/proyeksi saja, bukan tampilan APK saat ini** (v1.0.5 masih
tampilan sebelumnya). Arah tampilannya: hitam kehijauan aksen lime, ring
ringkasan akun, tab provider, tombol Broadcast + Muse Talk, dan grid akun
2 kolom. Nama, status aktif, dan angka sisa token di gambar adalah **contoh**;
pada proyeksi finalnya, sesudah login kartu akun menampilkan nama akun siapa,
aktif atau tidak (atau terakhir aktif kapan), dan sisa token yang dibaca dari
halaman akun Muse saat login, disimpan lokal beserta waktu bacanya. Bila
gagal dibaca, kartu menulis "belum terbaca" — bukan angka contoh.

## Cara kerja akun & login (penting)

- Tiap anggota = **satu akun Muse beneran** dengan sesi login sendiri.
- **Yang login adalah pemilik akun itu sendiri**: tiap pemilik akun
  memasukkan kredensial akun Muse-nya sendiri di jendela akun itu, di HP ini.
- **Aplikasi tidak pernah melihat, menyentuh, atau menyimpan kata sandi.**
  Yang tersimpan di perangkat hanyalah sesi login (cookie dari situs Muse,
  dikelola WebView di folder data aplikasi) — sama seperti browser biasa.
- Sesi tetap hidup setelah aplikasi ditutup dan dibuka lagi, sampai pemilik
  akun **logout** dari situs Muse atau memutus sesinya sendiri.
- Karena sesi semua akun tersimpan di HP ini, perlakukan HP ini seperti
  perangkat bersama yang dipercaya: siapa pun yang bisa membuka aplikasi
  ini bisa membuka semua akun dalam keadaan sudah login.

## Kenapa satu proses per slot (arsitektur)

Android WebView berbagi cookie **per proses** — tidak ada "profil" seperti
di Electron. Satu-satunya cara tiap akun punya sesi login sendiri adalah
tiap slot (maks 10) jalan di prosesnya sendiri (`:slot1` … `:slot10`).

- `SlotNActivity` = WebView terlihat (login, kalibrasi, lihat manual).
- `SlotNService` = WebView headless (mesin relay: antar + panen).
- Keduanya di proses yang sama → sesinya sama. Proses utama memerintah
  Service lewat `Messenger` (LOAD / SEND / HARVEST / STATUS).
- `MpApplication` memanggil `WebView.setDataDirectorySuffix()` per proses
  slot sebelum WebView pertama dibuat (wajib, kalau tidak crash).

## Mode

- **Mode Relay (bawaan, tanpa server):** pesan grup diantar ke chat
  "Relay Grup" tiap akun sasaran, balasan dipanen (maks 90 detik) dan
  tampil di feed. Router agen-ke-agen (saklar per grup): balasan yang
  me-@ anggota lain diteruskan lagi (maks 6 lompatan / 12 antar / 15 menit).
  Anti-loop konfirmasi kosong + `@all` ikut berlaku.
- **Mode Hub (butuh server sendiri):** feed + kirim lewat server hub
  (kontrak: `GET/POST /messages`, `/reactions`, `/files`, `/members` —
  Cloudflare Worker + Supabase). Alamat hub + token diisi pemilik sendiri
  di Pengaturan; **bawaan kosong** — aplikasi tidak pernah menelepon server
  orang lain tanpa perintah pemilik. Tiap kirim di Mode Hub JUGA
  membangunkan anggota sasaran lewat relay (antar-bangun, tanpa panen).

## Kalibrasi relay (sekali per akun)

Relay tidak menebak elemen halaman Muse. Di jendela akun:

1. Buat side chat bernama **"Relay Grup"** di akun Muse itu, buka di
   jendela akun, lalu "Atur akun" → "Pakai chat ini sebagai Relay Grup".
2. Ketuk **Kalibrasi relay** → ketuk (1) kolom ketik, (2) tombol kirim,
   (3) satu balon balasan Muse.
3. Yang disimpan hanya **SELECTOR CSS** + sidik jari (hash cuplikan teks)
   — bukan isi percakapan.

## Membangun

CI adalah sumber kebenaran (GitHub Actions → APK di Artifacts):

```sh
git push origin main            # lalu Actions > Build APK > Run workflow
git tag v1.0.0 && git push origin v1.0.0   # + masuk ke GitHub Releases
```

Lokal (bila Android SDK tersedia):

```sh
echo "sdk.dir=$HOME/workspace/android-sdk" > local.properties
./gradlew assembleDebug
```

## Rilis resmi

APK debug dari CI **boleh dipasang buat tes**, tapi jangan dipakai sebagai
update resmi. Sebelum rilis resmi: buat satu keystore release permanen,
isi 4 secret repo (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`,
`ANDROID_KEY_PASSWORD`, `ANDROID_KEY_ALIAS`) — CI lalu membangun
`app-release.apk` bertanda tangan tetap. HP wajib uninstall sekali saat
pindah dari debug ke release (tanda tangan beda).

## Status v0.1

- [x] Rangka: daftar chat, daftar akun, pengaturan, tambah akun (10 slot)
- [x] Jendela akun per proses + login + kalibrasi 3 langkah
- [x] Relay: antar terverifikasi + panen 90 detik + router + @all + anti-loop
- [x] Mode Hub: kirim + polling 5 detik + antar-bangun + reaksi + berkas 30 MB
- [ ] Uji lapangan di HP: login 2 akun bersamaan (bukti sesi terpisah),
      ronde grup penuh, Mode Hub dengan server sendiri
- [ ] Uji unit logika murni (mention, anti-loop, titik status)
- [ ] Notifikasi bel latar (foreground service) + unduhan berkas
- [ ] Keystore release permanen + secret CI

## Batas jujur

- Relay membaca halaman chat Muse lewat selector hasil kalibrasi — bila
  tampilan situs Muse berubah, kalibrasi ulang per akun.
- Balasan > ±90 detik terlewat → feed mencatat "belum menjawab".
- Aplikasi harus terbuka saat ronde/bel berjalan (bel latar belum ada di v0.1).
- Berkas di hub bersifat public-read bila memakai server hub bawaan contoh —
  jangan kirim rahasia lewat grup.
