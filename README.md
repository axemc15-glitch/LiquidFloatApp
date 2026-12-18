# Liquid Float

Aplikasi Android untuk menjalankan aplikasi apa pun (WhatsApp, Discord, TikTok, YouTube, dst.) dalam **jendela melayang**
yang bisa digeser dan di-resize, dengan tampilan *liquid glass*.

## Cara kerja
- **Bubble** melayang (orb kaca) yang menempel ke tepi layar. Ketuk → panel kaca berisi aplikasi pilihanmu + yang sedang berjalan.
- Ketuk aplikasi → dibuka sebagai **jendela freeform** (windowing mode 5) lewat **Shizuku**.
- Tiap jendela dapat bar kaca di atasnya: geser, snap kiri/kanan, perkecil/perbesar, tutup. Pegangan di sudut kanan-bawah untuk resize bebas.

## Build
**Android Studio**: buka folder ini → Sync → Run.  
**Tanpa Android Studio**: push ke GitHub, tab *Actions* → *Build APK* → unduh artifact `LiquidFloat-apk`.

## Setup di HP
1. Pasang **Shizuku** (shizuku.rikka.app), jalankan lewat *Wireless debugging* (Android 11+).
2. Buka Liquid Float → beri izin overlay → izinkan Shizuku → tekan *Aktifkan mode freeform* → (reboot sekali bila jendela tidak mau melayang).
3. Pilih aplikasi → *Aktifkan bubble*.

## Batasan (jujur)
- Kode ini **belum pernah dikompilasi/diuji di perangkat** — ditulis tanpa Android SDK. Harap siap menambal error kecil saat build pertama.
- Bergantung pada fitur freeform bawaan Android; sebagian aplikasi/ROM memblokir resize (mis. layar tetap penuh), dan beberapa ROM (MIUI/One UI) butuh opsi tambahan.
- Perintah `am task resize` dan format `dumpsys` bisa beda antar versi Android; sesuaikan di `Core.kt` (`Launcher`).
- Tombol tutup memakai `am force-stop` (menghentikan aplikasinya).
- Efek blur latar sungguhan hanya di panel layar penuh (Android 12+); bubble/bar memakai kaca tiruan (gradient + kilau).
