# PY SPACE — Cloudflare Worker Setup

Worker opsional ini dipakai untuk:
1. Backup metadata profil/kuota (tanpa password proxy & tanpa private key WireGuard) ke Cloudflare KV.
2. Menyimpan & memperbarui *Remote DOM Selector* **PY Command Room** tanpa perlu rebuild APK jika tampilan web `muse.ai` berubah.

## Deploy
```bash
cd cloudflare-worker
npx wrangler kv namespace create PY_SPACE_KV
# salin id ke wrangler.toml
npx wrangler secret put API_TOKEN
npx wrangler deploy
```

Lalu masukkan URL Worker & `API_TOKEN` tersebut di menu **Settings → Sinkronisasi Cloudflare Worker** di dalam APK **PY SPACE**.
