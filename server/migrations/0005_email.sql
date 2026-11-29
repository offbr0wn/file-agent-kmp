-- Sign in with an emailed 6-digit code (GitHub version). We keep only a hash of the email.
ALTER TABLE accounts ADD COLUMN email_hash TEXT;
CREATE UNIQUE INDEX IF NOT EXISTS accounts_email ON accounts(email_hash);
-- Codes waiting to be typed in. One row per email (hashed); old codes are replaced.
CREATE TABLE IF NOT EXISTS email_codes (
  email_hash TEXT PRIMARY KEY,
  code_hash TEXT NOT NULL,
  expires INTEGER NOT NULL,
  attempts INTEGER NOT NULL DEFAULT 0,
  sent_in_hour INTEGER NOT NULL DEFAULT 0,
  hour_start INTEGER NOT NULL DEFAULT 0
);
