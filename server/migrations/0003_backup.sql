-- Space used by each account's encrypted cloud backup, in bytes.
ALTER TABLE accounts ADD COLUMN backup_bytes INTEGER NOT NULL DEFAULT 0;
