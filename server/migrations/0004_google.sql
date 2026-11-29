-- Sign in with Google (only needed for Plus, top-ups and cloud backup).
-- We keep a hash of the Google account ID, never the email or name.
ALTER TABLE accounts ADD COLUMN google_hash TEXT;
CREATE UNIQUE INDEX IF NOT EXISTS accounts_google ON accounts(google_hash);
-- The account's cloud backup key, itself locked with the server's master key.
ALTER TABLE accounts ADD COLUMN backup_key_enc TEXT;
-- One account, many phones: each signed-in phone gets its own key.
CREATE TABLE IF NOT EXISTS tokens (
  token_hash TEXT PRIMARY KEY,
  account_id TEXT NOT NULL,
  created_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS tokens_account ON tokens(account_id);
