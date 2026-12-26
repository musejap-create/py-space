# PY SPACE

> **Obsidian Black & Champagne Gold** — Android Multi-Account Isolated Workspace APK with **Fail-Closed Tunnel Kill-Switch**, Quota Tracker, and **PY Command Room** (Multi-Agent Collaboration Hub).

## Fitur Utama / Key Features
- **Unlimited Workspaces (Flexible URLs):** Tambah, edit, pin, dan hapus profil tanpa batas. Default `https://muse.ai`, bisa diarahkan ke web app apa pun.
- **Strict Cookie & Storage Isolation:** Menggunakan `androidx.webkit` **Multi-Profile API (`ProfileStore`)** — `CookieManager`, `localStorage`, `IndexedDB`, dan `Cache` terpisah total per profil.
- **Import Config Tunnel / Proxy + ON/OFF + Detek IP:**
  - Impor file **WireGuard `.conf`**, **`.json`**, atau **`.txt`**, atau tempel manual (`http://`, `https://`, `socks5://`, `host:port:user:pass`).
  - Tombol **ON / OFF** tunnel + indikator **`Tunnel Connected to: <endpoint>`**.
  - **Detek IP real-time** (IP publik, negara, kota, latensi ms) via `ipwho.is` / fallback `api.ipify.org`.
- **Fail-Closed Kill-Switch (Anti IP Leak):**
  - Jika sebuah akun memiliki config proxy/tunnel, **WebView terkunci & dilarang memuat URL** sebelum tunnel benar-benar **`CONNECTED`**.
  - Jika koneksi gagal atau putus di tengah jalan → layar kunci langsung aktif dan `stopLoading()` dipanggil otomatis. Tidak ada *silent fallback* ke IP asli.
  - Hanya akun yang diset eksplisit ke **`Direct`** yang boleh dibuka tanpa tunnel.
- **Quota Bar Tracker:** Indikator sisa kuota warna emas di tiap kartu profil (editable + catatan tanggal reset + filter kuota tertinggi).
- **PY Command Room (Multi-Agent Hub):** Ruangan tempat semua akun Muse terpilih berkumpul & bekerja sama dalam 3 mode:
  - **Commander:** 1 tugas → dibagi ke agen → sintesis hasil akhir.
  - **Parallel:** Kirim tugas serentak ke beberapa akun.
  - **A2A Relay:** Output Akun A diteruskan otomatis ke Akun B → C → hasil akhir + notifikasi Android.
  - *Remote DOM selectors* bisa diperbarui tanpa rebuild APK lewat Settings atau Cloudflare Worker.
- **Bilingual (ID / EN):** Toggle bahasa langsung di header aplikasi.
- **Cloudflare Worker + GitHub Actions:** Template sync terenkripsi di `cloudflare-worker/` dan auto-build APK di `.github/workflows/build-apk.yml`.

## Struktur Project
```text
py-space/
├── android/                  # Kotlin + Jetpack Compose Android APK
│   ├── app/src/main/java/com/pyspace/app/
│   │   ├── data/             # Model Workspace, TunnelConfig, Repository (SharedPrefs)
│   │   ├── i18n/             # Bilingual strings (ID / EN)
│   │   ├── network/          # ConfigParser, IpDetector, LocalProxyRelay, TunnelManager (Kill-Switch)
│   │   ├── webview/          # ProfileStore isolation wrapper & JS DOM Bridge
│   │   ├── command/          # PY Command Room orchestrator (Commander / Parallel / Relay)
│   │   └── ui/               # Obsidian Gold theme & screens (Workspaces, WebView, Room, Settings)
│   └── ...
├── cloudflare-worker/        # Encrypted Vault Sync & Remote DOM Selector Worker
├── docs/                     # Interactive UI preview prototype
├── .github/workflows/        # Automated GitHub Actions APK build
└── ROADMAP.md                # Status implementasi & catatan lanjutan
```

## Catatan Penting Android
- **WireGuard Native (`VpnService`):** Android hanya mengizinkan 1 VPN aktif per perangkat dalam satu waktu. PY SPACE menyimpan unlimited file `.conf`, dan akan otomatis berpindah config saat kamu menyalakan **ON** di profil lain.
- **HTTP / HTTPS / SOCKS5 Proxy:** Berjalan via *local loopback proxy relay* + `androidx.webkit` `ProxyController` tanpa bentrok dengan VPN sistem lain.
- **System WebView:** Disarankan Android System WebView / Chrome versi 119+ agar isolasi `ProfileStore` aktif penuh.

## Build Lokal
```bash
cd android
gradle assembleDebug
```
Output APK: `android/app/build/outputs/apk/debug/app-debug.apk`
