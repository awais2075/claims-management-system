-- Access tokens carry the user's token version (claim "ver"). Changing the password bumps
-- it, so every token issued before the change stops working at once (F7, review 2026-12-11).
ALTER TABLE users ADD COLUMN token_version integer NOT NULL DEFAULT 0;
