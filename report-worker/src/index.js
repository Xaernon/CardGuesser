/**
 * CardGuesser word reports.
 *
 *   POST   /report          public: the app sends one report (a few words with a reason each)
 *   GET    /reports         admin:  list stored reports            (?lang=fr&limit=200)
 *   DELETE /reports/:id     admin:  remove one ("done" in the studio)
 *   GET    /words/:lang     public: the published word list (?since=<updated> answers 204 if it isn't newer)
 *   PUT    /words/:lang     admin:  publish a word list from the studio
 *   GET    /limits          admin:  how many connections are blocked by the rate limit right now
 *   DELETE /limits          admin:  reset the rate limits (unblocks everyone)
 *   POST   /notify-test     admin:  send a test notification now
 *
 * Admin calls need "Authorization: Bearer <ADMIN_KEY>" (a Worker secret, never in the app).
 * Nothing that identifies a player is stored: no IP, no device id. Rate limiting keys on a hash of
 * the IP with a secret that changes every day, so the hashes can't be matched to an IP or across days.
 * Reports are deleted after RETENTION_DAYS by the daily cron.
 *
 * New reports can ping you (see notify()): an email through Resend, a phone notification through ntfy,
 * or a Discord message, whichever secrets are set. At most one ping per NOTIFY_EVERY_MIN; reports that
 * arrive in between go out together on the next ping (a cron checks every 30 minutes).
 */

const MAX_BODY = 8 * 1024;           // bytes; a full report is well under 4 KB
const MAX_WORDS = 30;
const MAX_WORD = 100;
const MAX_COMMENT = 200;
const MAX_CATEGORY = 80;
const PER_IP_PER_HOUR = 300;        // generous for now; lower it once real use is known
const ALL_PER_DAY = 2000;            // cap on everyone together, so a flood can't fill the database
const RETENTION_DAYS = 90;
const MAX_WORDS_FILE = 8_000_000;    // bytes; the lists are ~2 MB
const WORDS_PIECE = 600_000;         // characters per database row: D1 rows top out at 2 MB, so a list is stored in pieces
const NOTIFY_EVERY_MIN = 30;         // at most one ping this often; the rest are grouped into the next one
const NOTIFY_LIST = 15;              // reports spelled out in one ping (the count covers all of them)
const DAILY_CRON = "17 3 * * *";

const REASONS = new Set(["name", "picture", "obscure", "category", "offensive", "other"]);
const PLATFORMS = new Set(["android", "ios", "web"]);
const TOP_KEYS = new Set(["v", "category", "categoryName", "gameLanguage", "deviceLanguage", "platform", "appVersion", "words", "comment"]);
const WORD_KEYS = new Set(["name", "reason"]);

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    try {
      if (url.pathname === "/report") {
        if (request.method === "OPTIONS") return cors(new Response(null, { status: 204 }));
        if (request.method === "POST") {
          const response = await submit(request, env);
          // ping after answering, so the player never waits on the email/notification service
          if (response.status === 201) later(ctx, notify(env, { quiet: true }));
          return cors(response);
        }
        return cors(json({ error: "method not allowed" }, 405));
      }
      if (url.pathname === "/reports" || url.pathname.startsWith("/reports/")) {
        if (!(await isAdmin(request, env))) return json({ error: "unauthorized" }, 401);
        if (request.method === "GET" && url.pathname === "/reports") return list(url, env);
        const id = url.pathname.match(/^\/reports\/(\d{1,12})$/)?.[1];
        if (request.method === "DELETE" && id) return remove(Number(id), env);
        return json({ error: "not found" }, 404);
      }
      const wordsLang = url.pathname.match(/^\/words\/([a-z]{2})$/)?.[1];
      if (wordsLang) {
        if (request.method === "OPTIONS") return cors(new Response(null, { status: 204 }), "GET");
        if (request.method === "GET") return cors(await getWords(wordsLang, url, env), "GET");
        if (request.method === "PUT") {
          if (!(await isAdmin(request, env))) return json({ error: "unauthorized" }, 401);
          return putWords(wordsLang, request, env);
        }
        return json({ error: "method not allowed" }, 405);
      }
      if (url.pathname === "/notify-test") {  // admin: sends a test ping now, to check the setup
        if (!(await isAdmin(request, env))) return json({ error: "unauthorized" }, 401);
        if (request.method !== "POST") return json({ error: "method not allowed" }, 405);
        return json(await notify(env, { test: true }));
      }
      if (url.pathname === "/limits") {
        if (!(await isAdmin(request, env))) return json({ error: "unauthorized" }, 401);
        if (request.method === "GET") return limits(env);
        if (request.method === "DELETE") return resetLimits(env);
        return json({ error: "method not allowed" }, 405);
      }
      return json({ error: "not found" }, 404);
    } catch (e) {
      console.error(e);  // shows in `wrangler tail`; the caller only gets a generic message
      return json({ error: "server error" }, 500);
    }
  },

  async scheduled(event, env) {
    if (!event.cron || event.cron === DAILY_CRON) await cleanUp(env);
    await notify(env, { quiet: false });  // reports grouped since the last ping
  },
};

function later(ctx, promise) {
  const safe = promise.catch(e => console.error("notify", e));
  if (ctx?.waitUntil) ctx.waitUntil(safe);
  return safe;
}

// ------------------------------------------------------------------ notifications
/** Which ways to ping are set up (each needs its secrets). */
function channels(env) {
  const out = [];
  if (env.RESEND_API_KEY && env.NOTIFY_EMAIL) out.push("email");
  if (env.NTFY_TOPIC) out.push("ntfy");
  if (env.DISCORD_WEBHOOK) out.push("discord");
  return out;
}

async function getMeta(env, key) {
  const row = await env.DB.prepare("SELECT value FROM meta WHERE key = ?").bind(key).first();
  return row ? Number(row.value) || 0 : 0;
}

function setMeta(env, key, value) {
  return env.DB.prepare(
    "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
  ).bind(key, String(value)).run();
}

/**
 * Pings about reports not pinged yet. quiet: skip if the last ping was under NOTIFY_EVERY_MIN ago
 * (the cron sends those later, grouped). test: send a sample ping whatever is pending.
 * Returns what happened, for /notify-test.
 */
export async function notify(env, { quiet = false, test = false } = {}) {
  const ways = channels(env);
  if (!ways.length) return { sent: false, reason: "no notification set up (see README: Notifications)" };

  const lastId = await getMeta(env, "notified_id");
  const lastAt = await getMeta(env, "notified_at");
  const now = Date.now();
  let reports = [], total = 0, top = lastId;
  if (!test) {
    if (quiet && now - lastAt < NOTIFY_EVERY_MIN * 60_000) return { sent: false, reason: "pinged recently" };
    const count = await env.DB.prepare("SELECT COUNT(*) AS n, MAX(id) AS top FROM reports WHERE id > ?").bind(lastId).first();
    total = count?.n ?? 0;
    if (!total) return { sent: false, reason: "nothing new" };
    // claim this batch first, so two requests at once don't both ping (only the one that moves notified_at sends)
    const claim = await env.DB.prepare(
      "INSERT INTO meta (key, value) VALUES ('notified_at', ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value WHERE value = ?",
    ).bind(String(now), String(lastAt)).run();
    if (!claim.meta?.changes) return { sent: false, reason: "another request is pinging" };
    const { results } = await env.DB.prepare(
      "SELECT id, category, category_name, game_lang, platform, words, comment FROM reports WHERE id > ? ORDER BY id LIMIT ?",
    ).bind(lastId, NOTIFY_LIST).all();
    reports = results;
    top = count.top;
  } else {
    reports = [{ id: 0, category: "test", category_name: "Test", game_lang: "en", platform: "web",
                 words: JSON.stringify([{ name: "Example word", reason: "picture" }]), comment: "This is a test ping." }];
    total = 1;
  }

  const message = describe(reports, total, test);
  const results = await Promise.allSettled(ways.map(w => SENDERS[w](env, message)));
  const failed = results.map((r, i) => r.status === "rejected" ? `${ways[i]}: ${r.reason?.message || r.reason}` : null).filter(Boolean);
  if (failed.length) console.error("notify failed", failed);
  const ok = failed.length < ways.length;
  if (!test) {
    if (ok) await setMeta(env, "notified_id", top);
    else await setMeta(env, "notified_at", lastAt);  // nothing went out: let the next try go ahead
  }
  return { sent: ok, channels: ways, failed, reports: total };
}

const REASON_TEXT = { name: "wrong name", picture: "bad picture", obscure: "too obscure", category: "wrong category",
                      offensive: "offensive", other: "other" };

/** Plain text only: the words and comments were typed by players. */
function describe(reports, total, test) {
  const title = test ? "CardGuesser: test notification"
    : `CardGuesser: ${total} new word report${total === 1 ? "" : "s"}`;
  const lines = reports.map(r => {
    const words = safeParse(r.words).map(w => `${w.name} (${REASON_TEXT[w.reason] || w.reason})`).join(", ");
    const where = `${r.category_name || r.category} [${r.game_lang}, ${r.platform}]`;
    return `• ${where}: ${words}` + (r.comment ? `\n  “${r.comment}”` : "");
  });
  if (total > reports.length) lines.push(`…and ${total - reports.length} more.`);
  lines.push("", "Open the studio's Reports window to review them.");
  return { title, text: lines.join("\n") };
}

async function post(url, body, headers = {}) {
  const r = await fetch(url, { method: "POST", headers: { "content-type": "application/json", ...headers }, body: JSON.stringify(body) });
  if (!r.ok) throw new Error(`HTTP ${r.status}`);
}

const SENDERS = {
  // Resend (resend.com): without your own domain it sends from onboarding@resend.dev to your account's address
  email: (env, m) => post("https://api.resend.com/emails", {
    from: env.NOTIFY_FROM || "CardGuesser <onboarding@resend.dev>",
    to: [env.NOTIFY_EMAIL], subject: m.title, text: m.text,
  }, { authorization: `Bearer ${env.RESEND_API_KEY}` }),
  // ntfy (ntfy.sh): a push notification on your phone. Topics are public, so the topic name is the secret.
  ntfy: (env, m) => post((env.NTFY_SERVER || "https://ntfy.sh").replace(/\/$/, ""), {
    topic: env.NTFY_TOPIC, title: m.title, message: m.text.slice(0, 3900), tags: ["triangular_flag_on_post"],
  }),
  // Discord: a channel webhook. Mentions are switched off, so a comment can't ping @everyone.
  discord: (env, m) => post(env.DISCORD_WEBHOOK, {
    content: `**${m.title}**\n${m.text}`.slice(0, 1990), allowed_mentions: { parse: [] },
  }),
};

// ------------------------------------------------------------------ public: submit a report
async function submit(request, env) {
  if (!(request.headers.get("content-type") || "").toLowerCase().startsWith("application/json")) {
    return json({ error: "expected JSON" }, 415);
  }
  const text = await readCapped(request, MAX_BODY);
  if (text === null) return json({ error: "too large" }, 413);

  let body;
  try { body = JSON.parse(text); } catch { return json({ error: "invalid JSON" }, 400); }
  const report = validate(body);
  if (typeof report === "string") return json({ error: report }, 400);

  if (!(await allowed(request, env))) return json({ error: "too many reports, try again later" }, 429);

  await env.DB.prepare(
    `INSERT INTO reports (created_at, category, category_name, game_lang, device_lang, platform, app_version, words, comment)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
  ).bind(
    Date.now(), report.category, report.categoryName, report.gameLanguage, report.deviceLanguage,
    report.platform, report.appVersion, JSON.stringify(report.words), report.comment,
  ).run();
  return json({ ok: true }, 201);
}

/** Returns the cleaned report, or a short reason it was refused. Anything unexpected is refused. */
export function validate(b) {
  if (!b || typeof b !== "object" || Array.isArray(b)) return "not an object";
  for (const k of Object.keys(b)) if (!TOP_KEYS.has(k)) return `unknown field ${k.slice(0, 20)}`;
  if (b.v !== 1) return "unsupported version";

  const category = text(b.category, MAX_CATEGORY);
  if (!category || !/^[a-z0-9_-]+$/.test(category)) return "bad category";
  const categoryName = b.categoryName === undefined ? "" : text(b.categoryName, MAX_CATEGORY);
  if (categoryName === null) return "bad categoryName";
  const gameLanguage = typeof b.gameLanguage === "string" && /^[a-z]{2}$/.test(b.gameLanguage) ? b.gameLanguage : null;
  if (!gameLanguage) return "bad gameLanguage";
  // two or three lowercase letters, no region: "fr", not "fr-BE"
  const deviceLanguage = typeof b.deviceLanguage === "string" && /^[a-z]{2,3}$/.test(b.deviceLanguage) ? b.deviceLanguage : "";
  if (b.deviceLanguage !== undefined && b.deviceLanguage !== "" && !deviceLanguage) return "bad deviceLanguage";
  if (!PLATFORMS.has(b.platform)) return "bad platform";
  const appVersion = typeof b.appVersion === "string" && /^[0-9A-Za-z.+-]{1,20}$/.test(b.appVersion) ? b.appVersion : null;
  if (!appVersion) return "bad appVersion";

  if (!Array.isArray(b.words) || b.words.length < 1 || b.words.length > MAX_WORDS) return "bad words";
  const words = [];
  const seen = new Set();
  for (const w of b.words) {
    if (!w || typeof w !== "object" || Array.isArray(w)) return "bad word";
    for (const k of Object.keys(w)) if (!WORD_KEYS.has(k)) return "unknown word field";
    const name = text(w.name, MAX_WORD);
    if (!name) return "bad word name";
    if (!REASONS.has(w.reason)) return "bad reason";
    if (seen.has(name)) continue;
    seen.add(name);
    words.push({ name, reason: w.reason });
  }

  const comment = b.comment === undefined ? "" : text(b.comment, MAX_COMMENT);
  if (comment === null) return "bad comment";
  return { category, categoryName, gameLanguage, deviceLanguage, platform: b.platform, appVersion, words, comment };
}

/**
 * A string with control and invisible direction characters removed and spaces tidied, or null when
 * it isn't a string or is too long. Length is counted in characters, after cleaning.
 */
function text(value, max) {
  if (typeof value !== "string" || value.length > max * 4) return null;
  const clean = value
    .normalize("NFC")
    .replace(/[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]/gu, " ")
    .replace(/\s+/g, " ")
    .trim();
  return [...clean].length <= max ? clean : null;
}

/** Reads at most `max` bytes of the body; null if there are more. */
async function readCapped(request, max) {
  const declared = Number(request.headers.get("content-length") || 0);
  if (declared > max) return null;
  if (!request.body) return "";
  const reader = request.body.getReader();
  const chunks = [];
  let size = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    size += value.byteLength;
    if (size > max) { reader.cancel(); return null; }
    chunks.push(value);
  }
  const all = new Uint8Array(size);
  let at = 0;
  for (const c of chunks) { all.set(c, at); at += c.byteLength; }
  return new TextDecoder("utf-8", { fatal: false }).decode(all);
}

// ------------------------------------------------------------------ rate limiting
async function allowed(request, env) {
  const now = new Date();
  const day = now.toISOString().slice(0, 10);
  const hour = now.toISOString().slice(0, 13);
  const ip = request.headers.get("cf-connecting-ip") || "unknown";
  // The day's secret is derived from ADMIN_KEY, so nobody without it can rebuild these hashes,
  // and a new one each day means the same player can't be followed from one day to the next.
  const daySecret = await hmac(env.ADMIN_KEY, "rate:" + day);
  const who = (await hmac(daySecret, ip)).slice(0, 32);

  const mine = await bump(env, `ip:${who}:${hour}`, day);
  const all = await bump(env, `all:${day}`, day);
  return mine <= PER_IP_PER_HOUR && all <= ALL_PER_DAY;
}

async function bump(env, key, day) {
  const row = await env.DB.prepare(
    `INSERT INTO rate (key, day, count) VALUES (?, ?, 1)
     ON CONFLICT(key) DO UPDATE SET count = count + 1
     RETURNING count`,
  ).bind(key, day).first();
  return row ? row.count : 1;
}

// ------------------------------------------------------------------ admin
async function isAdmin(request, env) {
  if (!env.ADMIN_KEY || env.ADMIN_KEY.length < 24) return false;  // refuse everything until a real key is set
  const header = request.headers.get("authorization") || "";
  const given = header.startsWith("Bearer ") ? header.slice(7) : "";
  // Compare digests in constant time, so response timing says nothing about the key.
  const [a, b] = await Promise.all([sha256(given), sha256(env.ADMIN_KEY)]);
  return timingSafeEqual(a, b);
}

async function list(url, env) {
  const lang = url.searchParams.get("lang") || "";
  const limit = Math.min(Math.max(Number(url.searchParams.get("limit")) || 200, 1), 500);
  const where = /^[a-z]{2}$/.test(lang) ? "WHERE game_lang = ?" : "";
  const stmt = env.DB.prepare(
    `SELECT id, created_at, category, category_name, game_lang, device_lang, platform, app_version, words, comment
     FROM reports ${where} ORDER BY id DESC LIMIT ?`,
  );
  const { results } = await (where ? stmt.bind(lang, limit) : stmt.bind(limit)).all();
  const reports = results.map(r => ({
    id: r.id,
    createdAt: r.created_at,
    category: r.category,
    categoryName: r.category_name,
    gameLanguage: r.game_lang,
    deviceLanguage: r.device_lang,
    platform: r.platform,
    appVersion: r.app_version,
    words: safeParse(r.words),
    comment: r.comment,
  }));
  return json({ reports });
}

async function remove(id, env) {
  const r = await env.DB.prepare("DELETE FROM reports WHERE id = ?").bind(id).run();
  return json({ ok: true, deleted: r.meta?.changes ?? 0 });
}

// ------------------------------------------------------------------ word lists
async function getWords(lang, url, env) {
  const row = await env.DB.prepare("SELECT updated FROM words WHERE lang = ?").bind(lang).first();
  if (!row) return new Response(null, { status: 204 });
  const since = Number(url.searchParams.get("since") || 0);
  if (Number.isFinite(since) && row.updated <= since) return new Response(null, { status: 204 });  // the app is up to date
  // "en" is the first piece, then "en/2", "en/3"... One query, so a publish can't mix two lists.
  const { results } = await env.DB.prepare("SELECT lang, body FROM words WHERE lang = ? OR lang LIKE ?").bind(lang, `${lang}/%`).all();
  const order = r => Number(r.lang.split("/")[1] || 1);
  const body = results.sort((a, b) => order(a) - order(b)).map(r => r.body).join("");
  return new Response(body, {
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", "x-content-type-options": "nosniff" },
  });
}

function pieces(text) {
  const out = [];
  for (let i = 0; i < text.length;) {
    let end = Math.min(i + WORDS_PIECE, text.length);
    if (end < text.length && (text.charCodeAt(end - 1) & 0xfc00) === 0xd800) end--;  // don't cut an emoji in half
    out.push(text.slice(i, end));
    i = end;
  }
  return out;
}

async function putWords(lang, request, env) {
  const text = await readCapped(request, MAX_WORDS_FILE);
  if (text === null) return json({ error: "word list too large" }, 413);
  let file;
  try { file = JSON.parse(text); } catch { return json({ error: "invalid JSON" }, 400); }
  if (!file || typeof file !== "object" || file.language !== lang || !Array.isArray(file.categories) || !file.categories.length) {
    return json({ error: "not a word list for this language" }, 400);
  }
  if (!Number.isSafeInteger(file.updated) || file.updated <= 0) return json({ error: "the list has no \"updated\" time; export it again" }, 400);
  const body = JSON.stringify(file);
  const now = Date.now();
  const insert = env.DB.prepare("INSERT INTO words (lang, updated, body, published) VALUES (?, ?, ?, ?)");
  await env.DB.batch([  // all or nothing
    env.DB.prepare("DELETE FROM words WHERE lang = ? OR lang LIKE ?").bind(lang, `${lang}/%`),
    ...pieces(body).map((part, i) => insert.bind(i ? `${lang}/${i + 1}` : lang, file.updated, part, now)),
  ]);
  const words = file.categories.reduce((n, c) => n + (Array.isArray(c.entries) ? c.entries.length : 0), 0);
  return json({ ok: true, lang, updated: file.updated, categories: file.categories.length, words, bytes: body.length });
}

// Players can't be told apart (only daily hashes are kept), so unblocking resets the counters for everyone.
async function limits(env) {
  const now = new Date().toISOString();
  const hour = now.slice(0, 13), day = now.slice(0, 10);
  const blocked = await env.DB.prepare("SELECT COUNT(*) AS n FROM rate WHERE key LIKE 'ip:%' AND key LIKE ? AND count > ?")
    .bind(`%:${hour}`, PER_IP_PER_HOUR).first();
  const all = await env.DB.prepare("SELECT count FROM rate WHERE key = ?").bind(`all:${day}`).first();
  return json({
    perHour: PER_IP_PER_HOUR, perDay: ALL_PER_DAY,
    blockedNow: blocked?.n ?? 0, today: all?.count ?? 0, dayBlocked: (all?.count ?? 0) > ALL_PER_DAY,
  });
}

async function resetLimits(env) {
  const r = await env.DB.prepare("DELETE FROM rate").run();
  return json({ ok: true, cleared: r.meta?.changes ?? 0 });
}

export async function cleanUp(env) {
  const cutoff = Date.now() - RETENTION_DAYS * 86400_000;
  const today = new Date().toISOString().slice(0, 10);
  await env.DB.batch([
    env.DB.prepare("DELETE FROM reports WHERE created_at < ?").bind(cutoff),
    env.DB.prepare("DELETE FROM rate WHERE day < ?").bind(today),
  ]);
}

// ------------------------------------------------------------------ helpers
function json(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "x-content-type-options": "nosniff",
    },
  });
}

/** Only /report and GET /words are opened to browsers on other sites (the web version of the game). */
function cors(response, methods = "POST") {
  const r = new Response(response.body, response);
  r.headers.set("access-control-allow-origin", "*");
  r.headers.set("access-control-allow-methods", methods + ", OPTIONS");
  r.headers.set("access-control-allow-headers", "content-type");
  r.headers.set("access-control-max-age", "86400");
  return r;
}

function safeParse(s) {
  try { return JSON.parse(s); } catch { return []; }
}

async function sha256(s) {
  return new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s)));
}

async function hmac(secret, message) {
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret || "unset"),
    { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(message)));
  return [...sig].map(x => x.toString(16).padStart(2, "0")).join("");
}

function timingSafeEqual(a, b) {
  if (a.length !== b.length) return false;
  if (crypto.subtle.timingSafeEqual) return crypto.subtle.timingSafeEqual(a, b);  // Workers
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a[i] ^ b[i];
  return diff === 0;
}
