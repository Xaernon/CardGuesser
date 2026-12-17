// Runs the Worker on this computer for testing, with node's built-in SQLite standing in for D1.
//   node dev/local.mjs            -> http://localhost:8787   (ADMIN_KEY from CG_ADMIN_KEY or a test key)
// Not used in production; `wrangler deploy` uploads src/index.js and public/ only.
import { createServer } from "node:http";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import worker from "../src/index.js";

const here = new URL(".", import.meta.url);
const port = Number(process.env.PORT || 8787);
const db = new DatabaseSync(process.env.CG_DB || new URL("local.sqlite", here).pathname.replace(/^\/(\w:)/, "$1"));
db.exec(readFileSync(new URL("../schema.sql", import.meta.url), "utf8"));

// The few D1 calls the Worker uses
class Stmt {
  constructor(sql, args = []) { this.sql = sql; this.args = args; }
  bind(...args) { return new Stmt(this.sql, args); }
  async first() { return db.prepare(this.sql).get(...this.args) ?? null; }
  async all() { return { results: db.prepare(this.sql).all(...this.args) }; }
  async run() { const r = db.prepare(this.sql).run(...this.args); return { meta: { changes: Number(r.changes) } }; }
}
const env = {
  ADMIN_KEY: process.env.CG_ADMIN_KEY || "local-test-admin-key-0123456789",
  // notifications, same names as the Worker's secrets (unset = off)
  ...Object.fromEntries(["RESEND_API_KEY", "NOTIFY_EMAIL", "NOTIFY_FROM", "NTFY_TOPIC", "NTFY_SERVER", "DISCORD_WEBHOOK"]
    .filter(k => process.env[k]).map(k => [k, process.env[k]])),
  DB: {
    prepare: sql => new Stmt(sql),
    batch: async stmts => Promise.all(stmts.map(s => s.run())),
  },
};

createServer(async (req, res) => {
  const chunks = [];
  for await (const c of req) chunks.push(c);
  const body = chunks.length ? Buffer.concat(chunks) : undefined;
  const headers = new Headers();
  for (const [k, v] of Object.entries(req.headers)) if (typeof v === "string") headers.set(k, v);
  headers.set("cf-connecting-ip", req.socket.remoteAddress || "");
  const request = new Request(`http://localhost:${port}${req.url}`, {
    method: req.method, headers, body: ["GET", "HEAD"].includes(req.method) ? undefined : body,
  });
  const response = await worker.fetch(request, env, { waitUntil: p => p });
  res.writeHead(response.status, Object.fromEntries(response.headers));
  res.end(Buffer.from(await response.arrayBuffer()));
  console.log(req.method, req.url, response.status);
}).listen(port, "127.0.0.1", () => console.log(`reports worker (local) on http://localhost:${port}`));

if (process.argv.includes("--cleanup")) await worker.scheduled({}, env);
