-- CardGuesser word reports (Cloudflare D1)
CREATE TABLE IF NOT EXISTS reports (
  id            INTEGER PRIMARY KEY AUTOINCREMENT,
  created_at    INTEGER NOT NULL,          -- ms since 1970
  category      TEXT NOT NULL,             -- category id, e.g. "anime"
  category_name TEXT NOT NULL DEFAULT '',
  game_lang     TEXT NOT NULL,             -- language the game was played in
  device_lang   TEXT NOT NULL DEFAULT '',  -- the phone's language, no region
  platform      TEXT NOT NULL,             -- android / ios / web
  app_version   TEXT NOT NULL,
  words         TEXT NOT NULL,             -- JSON: [{"name": "...", "reason": "name"}]
  comment       TEXT NOT NULL DEFAULT ''
);
CREATE INDEX IF NOT EXISTS reports_created ON reports (created_at);
CREATE INDEX IF NOT EXISTS reports_lang ON reports (game_lang);

-- Report counts for rate limiting. Keys hold a hash that changes daily, never an IP.
CREATE TABLE IF NOT EXISTS rate (
  key   TEXT PRIMARY KEY,
  day   TEXT NOT NULL,
  count INTEGER NOT NULL
);
