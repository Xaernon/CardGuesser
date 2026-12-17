# CardGuesser word reports

A small Cloudflare Worker that receives the **Report** button's reports from the app, keeps them in a
D1 database, and hands them to CardGuesser Studio. The free Cloudflare plan is plenty.

```
app ──POST /report──▶ Worker ──▶ D1 (reports)
studio/server.py ──GET /reports, DELETE /reports/:id (admin key)──▶ Worker
```

## Word lists (updates without a new app)

The studio's **Publish** button exports a language and uploads it here (admin key needed). At every launch the
app asks `GET /words/<lang>?since=<its newest list>`; it downloads the list only if it's newer, keeps it on the
device, and uses it from then on. Offline, or before anything is published, the list built into the app is used.
Every export stamps the list with an `updated` time, so a newer app build never goes back to an older download.

## Pictures

Everything in `public/` is served as is: `public/logos/nike.webp` is at `<address>/logos/nike.webp` (the Brands category
uses these). `npx wrangler deploy` uploads new or changed pictures. They don't depend on GitHub.

## What is stored

Category, the reported words with a reason each, the optional comment (200 characters max), the game's
language, the phone's language (two letters, no region), the platform and the app version.
No IP address, no device id, no account. Reports are deleted when you click **Done** in the studio,
and automatically after 90 days. If you turn on notifications, the category, words, reasons and comment of
new reports also go to the service you chose (Resend, ntfy or Discord).

## Security

- The Worker accepts only that exact shape: any unknown field, an unknown reason, more than 30 words,
  a word over 100 characters or a comment over 200 is refused. Bodies over 8 KB are refused before parsing.
- Control and invisible characters (including right-to-left tricks) are removed.
- At most 300 reports per hour from one connection (set high for now: PER_IP_PER_HOUR in src/index.js), and 2000 a day overall. The studio's Reports window shows if anyone is blocked and has a "Reset limits" button. The per-connection counter uses
  a hash of the IP keyed with a secret that changes every day, so it can't be turned back into an IP.
- Reading and deleting reports needs the admin key (compared in constant time). The key lives only in the
  Worker's secrets and in `studio/keys.json` on your computer; the app contains no secret.
- The studio shows reports as plain text, so a comment with HTML or a script can't do anything.

## Deploy (once, about 10 minutes)

You need Node.js (already installed) and a free Cloudflare account (https://dash.cloudflare.com/sign-up).
Run these from this folder (`C:\CardGuesser\report-worker`):

1. Log in. It opens the browser:

   ```powershell
   npx wrangler login
   ```

2. Create the database, then paste the `database_id` it prints into `wrangler.toml`
   (replacing `PASTE-DATABASE-ID-HERE`):

   ```powershell
   npx wrangler d1 create cardguesser-reports
   ```

3. Create the tables:

   ```powershell
   npx wrangler d1 execute cardguesser-reports --remote --file=schema.sql
   ```

4. Make an admin key and keep it somewhere safe (a password manager). This prints a random one:

   ```powershell
   node -e "console.log(require('crypto').randomBytes(32).toString('base64url'))"
   ```

   Then give it to the Worker. Paste it when asked:

   ```powershell
   npx wrangler secret put ADMIN_KEY
   ```

5. Deploy. It prints the address, like `https://cardguesser-reports.<you>.workers.dev`:

   ```powershell
   npx wrangler deploy
   ```

6. In the app, set the address in
   `CardGuesser/shared/src/commonMain/kotlin/com/example/cardguesser/report/Reports.kt`,
   with `/report` at the end:

   ```kotlin
   const val REPORT_URL = "https://cardguesser-reports.<you>.workers.dev/report"
   ```

   Then rebuild the app. Until this is set, reports stay saved on the phone and go out once a build with
   the address is installed.

7. In the studio, open **Keys** and fill in *Word reports: the Worker's address* (the address from step 5)
   and *Word reports: the ADMIN_KEY* (the key from step 4). The **Reports** button then lists them.

## Notifications (optional)

The Worker can ping you when reports come in, so you don't have to open the studio to check. Pick one or
more; each is a Worker secret, and the ones you don't set stay off. The first report pings right away; any that
follow within 30 minutes are grouped into one ping (the Worker checks every 30 minutes). Each ping lists the
category, the words with their reasons and the comment, and nothing else.

**If you already deployed the Worker**, first add the small table it needs, then deploy (also turns on the 30-minute check):

```powershell
npx wrangler d1 execute cardguesser-reports --remote --file=schema.sql
```

```powershell
npx wrangler deploy
```

**Email** (Resend, free up to 3,000 a month). Sign up at https://resend.com with the address that should get
the emails, create an API key (*API Keys* → *Create*, "Sending access" is enough), then:

```powershell
npx wrangler secret put RESEND_API_KEY
```

```powershell
npx wrangler secret put NOTIFY_EMAIL
```

(the second one asks for your address). Without a domain of your own, Resend only delivers to the address of
your Resend account, which is all this needs. The emails come from `onboarding@resend.dev`; the first one may
land in spam, so mark it as not spam.

**Phone notification** (ntfy, free, no account). Install the ntfy app (Android / iOS), subscribe to a topic name
nobody could guess (anyone who knows the name can read it), for example `cardguesser-` followed by random
letters, and give the Worker the same name:

```powershell
npx wrangler secret put NTFY_TOPIC
```

**Discord.** In a server of yours: channel settings → *Integrations* → *Webhooks* → *New Webhook* → *Copy
Webhook URL*, then:

```powershell
npx wrangler secret put DISCORD_WEBHOOK
```

Secrets take effect immediately, no deploy needed. To check: studio → **Reports** → **Test notification**.
Turn one off with `npx wrangler secret delete <NAME>`.

## Later

- Update the Worker after changing `src/index.js`: `npx wrangler deploy`.
- Watch its logs live: `npx wrangler tail`.
- Change the admin key: run `npx wrangler secret put ADMIN_KEY` again and update it in the studio's Keys.
- Test locally without Cloudflare: `node dev/local.mjs` runs the same code on http://localhost:8787 with a
  local SQLite file (admin key `local-test-admin-key-0123456789`, or set `CG_ADMIN_KEY`).
