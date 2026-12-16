// Run with node test.mjs <temporary npm prefix containing @electric-sql/pglite@0.6.3>
// The database is always in memory. No DSN, server connection or production data.
import { createRequire } from 'node:module'
import { resolve } from 'node:path'
import { readFileSync } from 'node:fs'
import { execFileSync } from 'node:child_process'
import assert from 'node:assert/strict'

const { PGlite } = createRequire(resolve(process.argv[2], 'package.json'))('@electric-sql/pglite')
const sql = name => readFileSync(new URL(name + '.sql', import.meta.url), 'utf8')
const baseline = name => execFileSync('git', ['show',
  '220fe3df0387d1c95e1de9ab415d3e29849594de:local-ai/datastore/migrations/' + name + '.sql'
], { encoding: 'utf8' })
const db = new PGlite()
const scalar = async query => Object.values((await db.query(query)).rows[0])[0]
const migrate = () => db.transaction(tx => tx.exec(sql('001_accounts')))
const bind = "INSERT INTO people(contact_id) VALUES ('old') RETURNING id"
const resume = "UPDATE settings SET issuing = true"
const digest = n => Buffer.alloc(32, n)
const rows = async (n, purpose, person, conn = db) =>
  (await conn.query(sql('redeem'), [digest(n), purpose, person])).rows.length
try {
  await db.transaction(tx => tx.exec(`
    CREATE TABLE talk_contacts(id text PRIMARY KEY, data jsonb);
    CREATE TABLE talk_groups(id text PRIMARY KEY, data jsonb);
    INSERT INTO talk_contacts VALUES ('old','{"peers":["peer"]}'), ('peer','{}');
    INSERT INTO talk_groups VALUES ('g','{"members":["old","peer"],"msgs":[{"seq":1,"text":"hello"}]}');
    ${baseline('002_talk_relational')}`))
  await assert.rejects(migrate, /Expected S1/)
  await db.exec(baseline('003_talk_push_outbox'))
  await migrate()
  await db.exec('SET search_path TO dylan_accounts, public')
  assert.equal(await scalar('SELECT count(*) FROM people'), 0)
  await assert.rejects(db.query(bind), {code:'55000'})
  await db.exec(resume)
  const me = await scalar(bind)
  await assert.rejects(db.query(bind), {code:'23505'})
  await assert.rejects(db.query("INSERT INTO people(contact_id) VALUES ('unknown')"), {code:'23503'})
  const peer = await scalar(bind.replace("'old'", "'peer'"))
  const device = 'INSERT INTO devices(person_id,credential_digest) VALUES ($1,$2)'
  for (const n of [1,2]) await db.query(device, [me,digest(n)])
  await assert.rejects(db.query(device,[peer,digest(1)]), {code:'23505'})
  assert.equal(await scalar("SELECT count(*) FROM active_devices WHERE contact_id='old'"), 2)
  await db.query('UPDATE devices SET revoked_at=now() WHERE credential_digest=$1',[digest(1)])
  assert.equal(await scalar('SELECT count(*) FROM active_devices'), 1)
  for (const [n,purpose] of [[3,'friend'],[4,'device'],[5,'recovery'],[6,'friend']])
    await db.query("INSERT INTO tickets(digest,purpose,person_id,expires_at) VALUES ($1,$2,$3,now()+interval '1 hour')",
      [digest(n),purpose,me])
  await db.exec("UPDATE tickets SET issued_at=now()-interval '2 hours', expires_at=now()-interval '1 hour' WHERE purpose='recovery'")
  assert.equal(await rows(5,'recovery',me),0)
  assert.equal(await rows(3,'friend',me),0)
  assert.equal(await rows(3,'device',me),0)
  assert.equal(await rows(4,'device',peer),0)
  await assert.rejects(db.transaction(async tx => {
    assert.equal(await rows(3,'friend',peer,tx),1)
    throw Error('simulate failed friend write')
  }), /simulate failed/)
  assert.equal(await rows(3,'friend',peer),1)
  assert.equal(await rows(3,'friend',peer),0)
  await db.exec(sql('pause'))
  assert.equal(await rows(4,'device',me),0)
  await assert.rejects(db.query(device,[me,digest(7)]), {code:'55000'})
  assert.equal(await scalar('SELECT count(*) FROM active_devices'),1)
  await db.exec(resume)
  assert.equal(await rows(4,'device',me),1)
  await db.query('UPDATE people SET disabled_at=now() WHERE id=$1',[me])
  assert.equal(await rows(6,'friend',peer),0)
  assert.equal(await scalar('SELECT count(*) FROM active_devices'),0)
  assert.equal(await scalar('SELECT max(version) FROM talk_schema_migrations'),3)
  assert.equal(await scalar("SELECT peer_id FROM talk_contact_relationships WHERE contact_id='old'"),'peer')
  assert.equal(await scalar("SELECT count(*) FROM talk_group_members WHERE group_id='g'"),2)
  assert.equal((await scalar("SELECT body FROM talk_group_messages WHERE seq=1")).text, 'hello')
  console.log('PASS S1 002/003, identity mapping, device revocation, tickets, pause/resume, chat preservation')
} finally { await db.close() }
