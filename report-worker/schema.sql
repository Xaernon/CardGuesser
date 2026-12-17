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

-- Word lists published from the studio, one row per language. The app downloads a newer one at launch.
CREATE TABLE IF NOT EXISTS words (
  lang       TEXT PRIMARY KEY,           -- "en", "fr"; long lists go on in "en/2", "en/3"...
  updated    INTEGER NOT NULL,           -- the list's "updated" value (ms), set when the studio exported it
  body       TEXT NOT NULL,              -- the words_<lang>.json file, minified
  published  INTEGER NOT NULL            -- ms
);

-- Small settings the Worker keeps for itself: which report was last notified, and when.
CREATE TABLE IF NOT EXISTS meta (
  key   TEXT PRIMARY KEY,
  value TEXT NOT NULL
);
