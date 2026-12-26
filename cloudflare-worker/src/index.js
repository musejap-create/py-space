/**
 * PY SPACE — Cloudflare Worker Sync & Remote DOM Selector Endpoint
 *
 * Bindings required (wrangler.toml):
 *   - KV namespace: PY_SPACE_KV
 *   - Secret: API_TOKEN (set via `npx wrangler secret put API_TOKEN`)
 *
 * Routes:
 *   GET  /api/health      -> public health check
 *   PUT  /api/vault       -> store workspace metadata backup (no proxy passwords or private keys)
 *   GET  /api/vault       -> fetch latest workspace metadata backup
 *   GET  /api/selectors   -> fetch remote DOM selectors for PY Command Room
 *   PUT  /api/selectors   -> update remote DOM selectors
 */

const DEFAULT_SELECTORS = {
  inputSelector: "textarea, [contenteditable='true']",
  sendButtonSelector: "button[type='submit'], button[aria-label*='Send' i], button[aria-label*='Kirim' i]",
  responseSelector: "[data-message-author-role='assistant'], .assistant-message, main p",
  busySelector: "button[aria-label*='Stop' i], [aria-busy='true'], .animate-spin"
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data, null, 2), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store"
    }
  });
}

function isAuthorized(request, env) {
  if (!env.API_TOKEN) return false;
  const auth = request.headers.get("authorization") || "";
  return auth === `Bearer ${env.API_TOKEN}`;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (url.pathname === "/api/health" && request.method === "GET") {
      return json({ ok: true, service: "py-space-worker", timestamp: Date.now() });
    }

    if (!isAuthorized(request, env)) {
      return json({ ok: false, error: "Unauthorized" }, 401);
    }

    if (url.pathname === "/api/vault") {
      if (request.method === "PUT") {
        const body = await request.text();
        if (body.length > 512_000) {
          return json({ ok: false, error: "Payload too large" }, 413);
        }
        await env.PY_SPACE_KV.put("vault:latest", body);
        return json({ ok: true, savedBytes: body.length, updatedAt: Date.now() });
      }
      if (request.method === "GET") {
        const stored = await env.PY_SPACE_KV.get("vault:latest");
        if (!stored) return json({ ok: false, error: "No vault found" }, 404);
        return new Response(stored, {
          status: 200,
          headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" }
        });
      }
    }

    if (url.pathname === "/api/selectors") {
      if (request.method === "GET") {
        const stored = await env.PY_SPACE_KV.get("selectors:latest");
        return new Response(stored || JSON.stringify(DEFAULT_SELECTORS), {
          status: 200,
          headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" }
        });
      }
      if (request.method === "PUT") {
        const body = await request.text();
        await env.PY_SPACE_KV.put("selectors:latest", body);
        return json({ ok: true, updatedAt: Date.now() });
      }
    }

    return json({ ok: false, error: "Not found" }, 404);
  }
};
