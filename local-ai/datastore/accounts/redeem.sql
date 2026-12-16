-- Use only after the caller verifies the login / invitation confirmation.
-- Bind digest, expected purpose and authenticated person (target for friend).
-- Apply the corresponding action in the SAME transaction, only for one returned row.
WITH gate AS (SELECT issuing FROM dylan_accounts.settings WHERE issuing FOR SHARE)
UPDATE dylan_accounts.tickets t
SET consumed_at = clock_timestamp()
FROM dylan_accounts.people p, gate s
WHERE t.digest = $1 AND t.purpose = $2 AND t.person_id = p.id
  AND p.disabled_at IS NULL AND s.issuing
  AND t.consumed_at IS NULL AND t.revoked_at IS NULL AND t.expires_at > clock_timestamp()
  AND CASE WHEN t.purpose = 'friend' THEN
      p.id <> $3 AND EXISTS (SELECT 1 FROM dylan_accounts.people recipient
                             WHERE recipient.id = $3 AND recipient.disabled_at IS NULL)
      ELSE p.id = $3 END
RETURNING t.person_id, p.contact_id;
