# PROGRESS REKAYASA STILL WAVE

## Tugas A. Halaman Pencarian Ala YouTube/Spotify
- **Status Build**: `BUILD SUCCESSFUL in 40s` (perintah `./gradlew.bat assembleDebug` berhasil).
- **Perbaikan Bug Klik SearchBar di Layar Cari Biasa**:
  - Di layar Cari biasa (saat belum masuk mode pencarian penuh), bar pencarian diubah menjadi `Box` yang menutupi seluruh area (`Modifier.clickable { isSearchActive = true; isSearchSubmitted = false }`) dengan tampilan visual identik (lingkaran pil 52.dp, warna `SurfaceHigh`, border `Border`, ikon cari `TextSecondary`, teks placeholder "Cari lagu, artis, atau album" `TextMuted`), tanpa komponen `BasicTextField` sehingga sentuhan di seluruh bagian bar langsung merespons dan tidak tertelan.
  - Parameter `readOnly` dan `onClick` dihapus dari `SearchBarField` agar bersih; kolom input sungguhan yang memakai `BasicTextField` dan `focusRequester` hanya digunakan di mode pencarian penuh.
  - Pemakaian `SearchBarField` di layar lain (`LibraryScreen.kt`) tetap utuh dan kompatibel tanpa perubahan perilaku.
  - Saat masuk mode pencarian penuh, `focusRequester.requestFocus()` dan `keyboardController?.show()` dipanggil untuk memastikan kolom terfokus dan keyboard terbuka.
- **File yang Diubah**:
  1. `app/src/main/java/com/example/still_wave_music_player/ui/components/SearchBarField.kt` (Menghapus parameter `readOnly` dan `onClick` dari `SearchBarField`).
  2. `app/src/main/java/com/example/still_wave_music_player/ui/screens/SearchScreen.kt` (Mengganti bar pencarian mode browse dengan Box clickable murni tanpa TextField, menambahkan `keyboardController?.show()` saat masuk mode cari).
  3. `app/src/main/java/com/example/still_wave_music_player/data/repository/SearchHistoryRepository.kt` (Dari pengerjaan awal Tugas A).
  4. `app/src/main/java/com/example/still_wave_music_player/data/remote/YouTubeMusicApi.kt` (Dari pengerjaan awal Tugas A).
  5. `app/src/main/java/com/example/still_wave_music_player/ui/components/AppIcons.kt` (Dari pengerjaan awal Tugas A).
  6. `app/src/main/java/com/example/still_wave_music_player/viewmodels/OnlineSearchViewModel.kt` (Dari pengerjaan awal Tugas A).
- **Apa yang Benar-benar Dijalankan dan Diuji**:
  - Build `./gradlew.bat assembleDebug` dijalankan dan sukses (`BUILD SUCCESSFUL in 40s`).
  - Verifikasi kode `LibraryScreen.kt` dan `SearchScreen.kt` yang memanggil `SearchBarField`.
- **Apa yang BELUM Diuji**:
  - Respon sentuhan gestur di HP fisik secara langsung BELUM diuji oleh saya karena keterbatasan lingkungan CLI tanpa emulator/perangkat fisik yang terhubung.

---

## Perbaikan Bug Mode Lirik (Tumpang Tindih Header & Kontrol Pemutar)
- **Status Build**: `BUILD SUCCESSFUL in 1m 59s` (perintah `.\gradlew.bat assembleDebug` berhasil).
- **File yang Diubah**:
  1. `app/src/main/java/com/example/still_wave_music_player/ui/screens/PlayerScreen.kt`
- **Ringkasan Perbaikan**:
  1. **Pembatasan Area Daftar Lirik**:
     - Di mode lirik (`showLyrics`), latar sampul album buram (`AlbumArt` + blur 50.dp + lapisan gelap hitam 55% tanpa gradien) dipertahankan memenuhi layar di latar belakang.
     - Elemen latar depan ditata dalam `Column(modifier = Modifier.fillMaxSize())`:
       - Header (`LyricsHeader` / `TopLyricsBar`) dengan `statusBarsPadding()` di bagian atas.
       - Daerah daftar lirik (`LyricsArea` / `LyricsContent`) dengan `Modifier.weight(1f).fillMaxWidth().clipToBounds()` di bagian tengah.
       - Baris kontrol bawah (`PlayerPlaybackControls`) dengan `navigationBarsPadding()` di bagian bawah.
     - Dengan batas `weight(1f)` dan `clipToBounds()`, teks lirik terpotong di batas header dan kontrol sehingga tidak lagi tembus atau bertumpuk ke belakang judul, sampul kecil, tombol favorit, maupun kontrol playback.
  2. **Auto-Scroll Lirik Sinkron**:
     - Menggunakan konstanta `LYRIC_ANCHOR_FRACTION = 0.35f` yang dihitung relatif terhadap `maxHeight` area lirik baru.
     - Pemanggilan `animateScrollToItem(index = activeIndex, scrollOffset = -anchorOffsetPx)` dengan padding dinamis (`top = anchorOffsetDp, bottom = maxHeight - anchorOffsetDp`). Baris aktif selalu berada di area terlihat dan tidak tertutup header atau kontrol.
     - Kotak overlay gradien vertikal lama di bagian atas dan bawah daftar lirik telah dihapus.
  3. **Tampilan Lirik Polos (Plain)**:
     - Disesuaikan dengan teks `fontSize = 18.sp`, `lineHeight = 26.sp`, warna solid `TextPrimary`, tanpa penyorotan aktif dan tanpa efek skala.
     - Mendukung scroll bebas (`verticalScroll`) dengan padding atas 24.dp dan padding bawah dinamis (minimal 64.dp) agar baris pertama dan terakhir dapat digulir penuh ke area terlihat.
     - Menampilkan teks kecil "Lirik tidak tersinkron" di posisi paling atas daftar.
  4. **Integritas Fitur Lain**:
     - Mode sampul (`!showLyrics`), tombol kontrol, dan tombol Lirik/Bareng/Antrean dipertahankan utuh tanpa perubahan fungsionalitas.
- **Apa yang Benar-benar Dijalankan**:
  - Build `./gradlew.bat assembleDebug` berhasil (`BUILD SUCCESSFUL in 1m 59s`).
  - Verifikasi struktur tata letak Compose, hierarki Column/weight/clipToBounds, dan penanganan status lirik.
- **Apa yang BELUM atau TIDAK BISA Diuji**:
  - Pengujian visual render langsung dan interaksi sentuh gestur scroll di layar HP fisik belum dijalankan karena keterbatasan lingkungan CLI tanpa emulator/perangkat Android yang terhubung.
- **Asumsi/Keraguan**:
  - Diasumsikan fraksi jangkar `LYRIC_ANCHOR_FRACTION = 0.35f` (sekitar 35% dari atas area lirik) memberikan posisi baris aktif yang proporsional pada berbagai ukuran layar perangkat.
- **Cara Tes di HP**:
  1. Pasang APK debug hasil build (`app/build/outputs/apk/debug/app-debug.apk`) ke HP Android.
  2. Putar lagu dengan lirik polos (contoh: "DArkSide").
  3. Buka layar pemutar penuh, tekan tombol mikrofon ("Lirik") di kanan bawah untuk masuk ke mode lirik.
  4. Amati bahwa header atas dan kontrol bawah berada di posisi tetap dengan latar buram di belakangnya.
  5. Gulir daftar lirik ke atas dan ke bawah: pastikan teks lirik terpotong rapi tepat di bawah batas header dan tepat di atas batas kontrol, tanpa ada teks yang menembus ke belakang judul lagu atau tombol kontrol.
  6. Pastikan teks label "Lirik tidak tersinkron" tampak di bagian paling atas, ukuran teks lirik polos lebih kecil (18sp) dengan baris rapat (26sp), serta baris pertama dan terakhir lirik dapat digulir ke area terbaca.
  7. Putar lagu dengan lirik tersinkron untuk menguji auto-scroll baris aktif tetap berada di area terbuka lirik.

---

## Perbaikan Bug Pencarian Lirik Tersinkron LRCLIB (Lagu "sTraNgeRs" & Artis Gabungan)
- **Status Build**: `BUILD SUCCESSFUL` (perintah `.\gradlew.bat assembleDebug`).
- **File yang Diubah**:
  1. `app/src/main/java/com/example/still_wave_music_player/data/remote/LrclibApi.kt`
  2. `app/src/main/java/com/example/still_wave_music_player/data/repository/LyricsRepository.kt`
  3. `app/src/main/java/com/example/still_wave_music_player/ui/screens/SettingsScreen.kt`
- **Penyebab Masalah (Root Cause)**:
  - Pada implementasi sebelumnya, `LrclibApi` menyertakan nama album saat memanggil endpoint `/api/get` dan tidak menormalisasi nama artis dengan memotong artis kolaborator (seperti `"Bring Me The Horizon, POST H..."` atau `"feat."`), sehingga endpoint `/api/get` gagal (HTTP 404) karena album lokal berbeda dengan entri LRCLIB (di LRCLIB albumnya `"Singles"`).
  - Normalisasi judul dan artis sebelumnya tidak cukup bersih dan tidak melakukan pencarian bertingkat bertoleransi durasi, sehingga pencarian lirik tersinkron gagal dan alur jatuh ke sumber fallback polos (YouTube Music / plain lyrics).
  - Lirik polos yang pernah ditemukan dicatat permanen di Room database tanpa masa kedaluwarsa, dan tombol "Hapus cache" di Pengaturan hanya menghapus berkas disk (`context.cacheDir`) tanpa menghapus entri tabel `lyrics_cache` di database Room.
- **Rincian Perbaikan**:
  1. **Logging Lengkap dengan Tag "Lirik"**:
     - Ditambahkan logging diagnostik `Log.d("Lirik", ...)` pada setiap tahap pencarian LRCLIB: mencatat judul asli & ternormalisasi, artis asli & artis utama, durasi, endpoint yang dipanggil, jumlah kandidat yang didapat, evaluasi tiap kandidat (alasan diterima atau ditolak karena ketidakcocokan judul atau selisih durasi melebihi batas 8 detik), serta kandidat terpilih.
  2. **Normalisasi Artis Utama & Judul**:
     - `cleanArtist()`: Mengambil hanya artis utama dengan memotong string pada tanda koma (`,`), ampersand (`&`), `" x "`, `"feat."`, `"ft."`, `"featuring"`, `"with"`, titik koma (`;`), atau garis miring (`/`), serta menghapus suffix seperti `"- Topic"` dan `VEVO`. Contoh: `"Bring Me The Horizon, POST H..."` dinormalisasi menjadi `"Bring Me The Horizon"`.
     - `cleanTitle()`: Membuang kurung siku `[...]`, kurung bulat berisi embel-embel seperti `"(Official Video)"`, `"(Remastered)"`, embel-embel `" - Remastered ..."`, serta `"feat. ..."`.
  3. **Alur Pencarian Bertingkat LRCLIB (`fetchLyricsOrdered`)**:
     - **Langkah (a)**: Panggil `/api/get` hanya dengan `track_name` + `artist_name` utama + `duration` (TANPA parameter `album_name`). Jika mengembalikan lirik sinkron, langsung digunakan. Jika hanya polos/instrumental, disimpan sebagai kandidat cadangan.
     - **Langkah (b)**: Jika (a) gagal atau tidak ada lirik sinkron, panggil `/api/search` dengan parameter `track_name` dan `artist_name`.
     - **Langkah (c)**: Jika (b) belum menemukan hasil sinkron, panggil `/api/search` dengan parameter query `q="artis utama judul"`.
     - **Evaluasi Kandidat**: Memprioritaskan kandidat dengan `syncedLyrics` terisi, mencocokkan judul secara case-insensitive, dan memilih hasil dengan selisih durasi terkecil dalam batas toleransi 8 detik (`abs(cand.duration - targetDuration) <= 8`).
  4. **Urutan Fallback Sumber Lirik**:
     - Sumber cadangan polos (YouTube Music dan lyrics.ovh) HANYA dipanggil jika LRCLIB benar-benar tidak menghasilkan lirik sinkron setelah langkah (a), (b), dan (c). Jika LRCLIB memiliki versi polos, versi polos LRCLIB diprioritaskan sebelum mencoba YouTube Music / lyrics.ovh.
  5. **Kebijakan Cache & Pembersihan**:
     - Lirik polos di Room memiliki masa kedaluwarsa 24 jam (`PLAIN_LYRICS_CACHE_EXPIRE_MS = 24h`). Jika sudah kedaluwarsa, aplikasi akan mencoba mencari ulang versi sinkron di jaringan. Jika jaringan gagal, lirik polos lama tetap dipertahankan.
     - Ditambahkan metode `LyricsRepository.clearCache()` yang membersihkan `memoryCache.evictAll()` dan `lyricsCacheDao().deleteAll()`.
     - Di `SettingsScreen.kt`, aksi dialog konfirmasi "Hapus cache" sekarang menjalankan `context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }` sekaligus `LyricsRepository.getInstance(context).clearCache()`.
- **Apa yang Benar-benar Dijalankan**:
  - Build `./gradlew.bat assembleDebug` berhasil dijalankan.
  - Verifikasi logika regex `cleanArtist`, `cleanTitle`, alur `fetchLyricsOrdered`, toleransi durasi, dan pembersihan cache Room.
- **Apa yang BELUM Diuji**:
  - Koneksi live internet ke server LRCLIB saat runtime HP dan render lirik tersinkron langsung di layar perangkat fisik belum dijalankan karena pengujian dibatasi lingkungan CLI tanpa perangkat fisik terpasang.
- **Asumsi**:
  - Toleransi durasi 8 detik cukup fleksibel untuk mengakomodasi perbedaan intro/outro metadata lagu antara file lokal dan entri LRCLIB tanpa mencocokkan trek yang salah.
- **Cara Tes di HP**:
  1. Pasang APK debug hasil build ke HP.
  2. Buka Pengaturan > Penyimpanan > tekan "Hapus cache" untuk membersihkan cache lirik lama yang tersimpan sebagai lirik polos.
  3. Hubungkan HP ke komputer dan buka Logcat dengan filter tag `Lirik` (`adb logcat -s Lirik:*`).
  4. Putar lagu "sTraNgeRs" (dengan tag artis "Bring Me The Horizon, POST H...").
  5. Buka layar pemutar dan tekan tombol lirik.
  6. Periksa Logcat: pastikan tercatat normalisasi artis menjadi "Bring Me The Horizon", pemanggilan `/api/get` atau `/api/search`, kandidat lirik tersinkron ditemukan dan diterima, serta lirik tampil dengan penanda waktu (lirik tersinkron aktif) alih-alih label "Lirik tidak tersinkron".
