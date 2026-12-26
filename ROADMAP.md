# PY SPACE — Roadmap & Status

## Phase 1 (Initial Build & Private Backup)
- [x] Private GitHub repo `musejap-create/py-space`
- [x] Interactive preview UI (`docs/py_space_preview.html`)
- [x] Android Kotlin + Jetpack Compose project (`android/`)
- [x] Obsidian Black + Champagne Gold theme & bilingual ID/EN
- [x] Unlimited Workspaces with custom URL, quota bar, pin, search, delete
- [x] Multi-Profile cookie/storage isolation via `androidx.webkit` `ProfileStore`
- [x] Smart Proxy/Tunnel Config importer (`.conf`, `.json`, `.txt`, URI, `host:port:user:pass`)
- [x] ON/OFF Tunnel toggle, `Tunnel Connected to:` status, live `Detect IP`
- [x] **Fail-Closed Kill-Switch** blocking WebView load if tunnel/proxy isn't connected
- [x] **PY Command Room** (Commander / Parallel / A2A Relay) with editable DOM selectors & notifications
- [x] Cookie Export/Import helper (copy/reset) per profile
- [x] `cloudflare-worker/` template (Encrypted Vault Sync + Remote Selectors)
- [x] `.github/workflows/build-apk.yml` CI auto-build
- [x] Local `assembleDebug` APK build verification (`BUILD SUCCESSFUL`)

## Phase 2 (Enhancements)
- [ ] Optional Android Biometric / PIN App Lock
- [x] Full AES-256-GCM `.pyspacebackup` export/import (Merge / Replace) & Cloudflare vault restore
- [ ] Multi-process WebView pool for simultaneous distinct upstream proxies during Parallel Command Room runs
- [ ] Play-safe permanent release keystore signing & in-app update checker via GitHub Releases
