-- Non-destructive rollback. Keep existing devices resolvable and revocable.
UPDATE dylan_accounts.settings SET issuing = false WHERE version = 1;
