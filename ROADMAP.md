# PY SPACE — Roadmap & Status

## Phase 1 (Initial Build & Private Backup)
- [x] Private GitHub repo `musejap-create/py-space`
- [x] Interactive preview UI (`docs/py_space_preview.html`)
- [ ] Android Kotlin + Jetpack Compose project (`android/`)
- [ ] Obsidian Black + Champagne Gold theme & bilingual ID/EN
- [ ] Unlimited Workspaces with custom URL, quota bar, pin, search, delete
- [ ] Multi-Profile cookie/storage isolation via `androidx.webkit` `ProfileStore`
- [ ] Smart Proxy/Tunnel Config importer (`.conf`, `.json`, `.txt`, URI, `host:port:user:pass`)
- [ ] ON/OFF Tunnel toggle, `Tunnel Connected to:` status, live `Detect IP`
- [ ] **Fail-Closed Kill-Switch** blocking WebView load if tunnel/proxy isn't connected
- [ ] **PY Command Room** (Commander / Parallel / A2A Relay) with editable DOM selectors & notifications
- [ ] Cookie Export/Import helper (JSON / Netscape) per profile
- [ ] `cloudflare-worker/` template (Encrypted Vault Sync + Remote Selectors)
- [ ] `.github/workflows/build-apk.yml` CI auto-build
- [ ] Local `assembleDebug` APK build verification

## Phase 2 (Enhancements)
- [ ] Optional Android Biometric / PIN App Lock
- [ ] Full AES-256-GCM `.pyspacebackup` export/import & automatic Cloudflare R2/KV sync
- [ ] Multi-process WebView pool for simultaneous distinct upstream proxies during Parallel Command Room runs
- [ ] Play-safe permanent release keystore signing & in-app update checker via GitHub Releases
