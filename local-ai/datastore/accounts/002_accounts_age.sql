-- Age confirmation storage (M3, 小福/S1). Master spec 交接/DYLAN_ACCOUNT_REGISTRATION.md
-- 「註冊年齡確認」: the server never stores birth year/month — only the age band
-- ('13-17' / '18+') and when it was confirmed. Minimum age: default 13, the admin
-- channel may raise it (e.g. for local regulation), never below 13 (CHECK enforces).
-- Additive only: existing rows get min_age 13 and NULL age columns; 001_accounts.sql
-- and its sandbox tests (test.mjs) keep passing unchanged.
ALTER TABLE dylan_accounts.settings
    ADD COLUMN min_age integer NOT NULL DEFAULT 13 CHECK (min_age >= 13);

ALTER TABLE dylan_accounts.people
    ADD COLUMN age_band text CHECK (age_band IN ('13-17', '18+')),
    ADD COLUMN age_confirmed_at timestamptz;