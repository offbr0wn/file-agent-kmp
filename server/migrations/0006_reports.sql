-- Reports of bad AI replies (Play's AI content rule). No account needed.
CREATE TABLE reports (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  ip_hash TEXT NOT NULL,
  reply TEXT NOT NULL,
  reason TEXT,
  created_at INTEGER NOT NULL
);
CREATE INDEX reports_ip ON reports (ip_hash, created_at);
