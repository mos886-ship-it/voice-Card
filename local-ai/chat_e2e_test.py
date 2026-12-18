"""HTTP e2e：雙向聊天——兩個帳號→好友 peers→聊天室雙向收發（relational talk store）。

用法：cd local-ai && python3 chat_e2e_test.py（一次性 PG 叢集，約 5 秒；不碰正式資料）。

走真正的 server.py（fake_host.py）＋一次性 PG 集群（002 relational + 003 outbox + 001_accounts + 002_accounts_age）。
身分整合：X-Account-Token（裝置憑證）直接當聊天身分（talk.Rooms account_lookup → accounts.active_devices）。
"""
import hashlib, json, os, shutil, signal, subprocess, sys, tempfile, time
import urllib.request, urllib.error

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import account_api_test as t
import cryptography.hazmat.primitives.asymmetric as asym

PORT = 8802
BASE = f"http://127.0.0.1:{PORT}"


def hit(path, data=None, headers=None, method=None):
    req = urllib.request.Request(BASE + path,
                                 data=json.dumps(data).encode() if data is not None else None,
                                 headers=headers or {}, method=method or ("POST" if data is not None else "GET"))
    try:
        r = urllib.request.urlopen(req, timeout=8)
        return r.status, json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        body = e.read().decode()
        try:
            body = json.loads(body)
        except ValueError:
            pass
        return e.code, body


def start_fake(env_extra=None):
    tmp = tempfile.mkdtemp(prefix="dylan-chat-e2e-")
    env = dict(os.environ)
    cmd = [sys.executable, "fake_host.py", "--port", str(PORT), "--dir", tmp]
    if os.environ.get("DYLAN_E2E_NON_AI") == "1":
        # 正式 S1 服務模式（DYLAN_SERVICE_MODE=non-ai）：資料目錄要存在、預設不開 STUN。
        env["DYLAN_SERVICE_MODE"] = "non-ai"
        env["DYLAN_DATA_DIR"] = tmp
        cmd.append("--no-stun")
    if env_extra:
        env.update(env_extra)
    p = subprocess.Popen(cmd,
                         cwd=HERE,
                         stdout=subprocess.PIPE, stderr=subprocess.STDOUT, env=env)
    for _ in range(60):
        time.sleep(0.25)
        if p.poll() is not None:
            out = p.stdout.read().decode("utf-8", "replace")
            raise RuntimeError(f"fake_host exited early:\n{out[-2000:]}")
        try:
            urllib.request.urlopen(BASE + "/v1/health", timeout=2)
            break
        except urllib.error.HTTPError:
            break
        except Exception:
            pass
    return p, tmp


def register_via_ceremony(cred, birth=(1990, 5), source_ip="1.2.3.4"):
    code, begin = hit("/v1/accounts/register/begin", {})
    assert code == 200 and begin.get("challenge"), f"register/begin 應 200+challenge: {begin}"
    priv = asym.ec.generate_private_key(asym.ec.SECP256R1())
    nums = priv.public_key().public_numbers()
    att = t._attestation(cred, t._cose_p256(nums.x, nums.y), begin["challenge"], count=0)
    code, reg = hit("/v1/accounts/register",
                    {"birth_year": birth[0], "birth_month": birth[1], "attestation": att},
                    {"X-Dylan-Client-IP": source_ip})
    assert code == 200, f"register 應 200: {reg}"
    return priv, reg


fails = []

cluster = t.TempCluster()
try:
    conn = t._pg_connect(cluster.dsn)
    try:
        t._apply_accounts_schema(conn)
        conn.cursor().execute("UPDATE dylan_accounts.settings SET issuing = true, min_age = 13 WHERE version = 1")
        conn.commit()
    finally:
        conn.close()

    p, tmp = start_fake({
        "DYLAN_ACCOUNT_PG_URL": cluster.dsn,
        "DYLAN_TALK_PG": cluster.dsn,
        "DYLAN_TALK_PG_RELATIONAL": "1",
    })
    try:
        # ---- 1) 註冊 A、B（公開註冊 ceremony，不經配對）----
        privA, regA = register_via_ceremony(b"chat-e2e-A", source_ip="1.2.3.4")
        contactA, tokenA = regA["contact"], regA["device_secret"]
        privB, regB = register_via_ceremony(b"chat-e2e-B", source_ip="2.3.4.5")
        contactB, tokenB = regB["contact"], regB["device_secret"]
        print("1 register A/B   ->", contactA, contactB)
        assert contactA != contactB

        # ---- 2) 帳號憑證就能認聊天身分（X-Account-Token）----
        code, groups = hit("/v1/talk/groups", None, {"X-Account-Token": tokenA})
        print("2 talk/groups A  ->", code, "| groups:", groups.get("groups") if isinstance(groups, dict) else groups)
        assert code == 200 and groups.get("groups") == [], f"X-Account-Token 應可認聊天身分: {groups}"
        code, groupsB = hit("/v1/talk/groups", None, {"X-Account-Token": tokenB})
        assert code == 200 and groupsB.get("groups") == [], f"B 同樣: {groupsB}"
        # 壞憑證 → 401
        code, _ = hit("/v1/talk/groups", None, {"X-Account-Token": "not-a-real-token"})
        print("  bad token      ->", code, "(應 401)")
        assert code == 401

        # ---- 3) 還不是好友：不能開一對一聊天室（403）----
        code, err = hit("/v1/talk/groups/dm", {"to": contactB}, {"X-Account-Token": tokenA})
        print("3 dm before friend ->", code, err, "(應 403)")
        assert code == 403, f"未成好友應 403: {code} {err}"

        # ---- 4) 好友邀請：A 建、B 接受 → DB 雙向 peers ----
        code, inv = hit("/v1/accounts/invites", {}, {"X-Account-Token": tokenA})
        assert code == 200 and inv.get("code"), f"A 建邀請應成功: {inv}"
        code, acc = hit("/v1/accounts/invites/accept", {"code": inv["code"]}, {"X-Account-Token": tokenB})
        print("4 accept friend  ->", code, "| friend==A?", acc.get("friend_contact") == contactA)
        assert code == 200 and acc["friend_contact"] == contactA, f"B 接受應拿到 A: {acc}"

        # ---- 4b) 帳號 API 好友清單＋帳號私訊（App 的 /v1/accounts/friends、/v1/accounts/dm）----
        code, fa = hit("/v1/accounts/friends", None, {"X-Account-Token": tokenA})
        print("4b friends A     ->", code, fa)
        assert code == 200 and fa.get("contact") == contactA and fa.get("friends") == [contactB], f"好友清單 A: {fa}"
        code, fb = hit("/v1/accounts/friends", None, {"X-Account-Token": tokenB})
        assert code == 200 and fb.get("friends") == [contactA], f"好友清單 B: {fb}"
        code, bad = hit("/v1/accounts/friends", None, {"X-Account-Token": "nope"})
        assert code == 401, f"壞憑證好友清單應 401: {code} {bad}"
        code, adm = hit("/v1/accounts/dm", {"peer": contactB, "after": 0, "text": "帳號私訊 A→B", "client": "0123456789abcdef0123456789abcdef"},
                        {"X-Account-Token": tokenA})
        print("  accounts/dm A→B ->", code, "| msgs:", [m.get("text") for m in adm.get("msgs", []) if m.get("kind") == "text"])
        assert code == 200 and any(m.get("text") == "帳號私訊 A→B" and m.get("from") == contactA
                                    for m in adm.get("msgs", [])), f"accounts/dm 送訊: {adm}"
        code, adb = hit("/v1/accounts/dm", {"peer": contactA, "after": 0}, {"X-Account-Token": tokenB})
        assert code == 200 and any(m.get("text") == "帳號私訊 A→B" and m.get("from") == contactA
                                    for m in adb.get("msgs", [])), f"accounts/dm B 收訊: {adb}"
        code, adbad = hit("/v1/accounts/dm", {"peer": contactA, "after": 0}, {"X-Account-Token": tokenA})
        print("  accounts/dm self ->", code, "(應 403)")
        assert code == 403, f"自己傳自己應 403: {code} {adbad}"

        # ---- 4c) 登出本機端點：撤銷呼叫端裝置（解「登出再登入變兩台」）----
        _, regC = register_via_ceremony(b"chat-e2e-LOGOUT", source_ip="3.4.5.6")
        tokenC = regC["device_secret"]
        code, devicesC = hit("/v1/accounts/devices", None, {"X-Account-Token": tokenC})
        assert code == 200 and len(devicesC.get("devices", [])) == 1, f"C 初始一台: {devicesC}"
        code, outC = hit("/v1/accounts/logout", {}, {"X-Account-Token": tokenC})
        print("4c logout C      ->", code, outC)
        assert code == 200 and outC == {"ok": True}, f"登出: {code} {outC}"
        code, _ = hit("/v1/accounts/devices", None, {"X-Account-Token": tokenC})
        assert code == 401, f"登出後舊 token 應 401: {code}"
        code, _ = hit("/v1/accounts/logout", {}, {"X-Account-Token": tokenC})
        assert code == 401, f"重複登出應 401: {code}"
        code, devicesA = hit("/v1/accounts/devices", None, {"X-Account-Token": tokenA})
        assert code == 200 and len(devicesA.get("devices", [])) == 1, f"別人的裝置不受影響: {devicesA}"

        # ---- 4d) 補發／重置復原碼（POST /v1/accounts/recovery-code）----
        _, regE = register_via_ceremony(b"chat-e2e-RECOVERY", source_ip="4.5.6.7")
        tokenE, old_rec = regE["device_secret"], regE["recovery_code"]
        code, _ = hit("/v1/accounts/recovery-code", {}, {})
        assert code == 401, f"沒 token 補發應 401: {code}"
        code, rr = hit("/v1/accounts/recovery-code", {}, {"X-Account-Token": tokenE})
        print("4d recovery-code ->", code, "| days:", rr.get("recovery_days"))
        assert code == 200 and rr.get("recovery_code") and rr["recovery_code"] != old_rec, f"補發: {code} {rr}"
        assert rr.get("recovery_days", 0) >= 1
        code, old_use = hit("/v1/accounts/redeem", {"code": old_rec, "purpose": "recovery"})
        assert code == 409, f"舊復原碼應失效 409: {code} {old_use}"
        code, new_use = hit("/v1/accounts/redeem", {"code": rr["recovery_code"], "purpose": "recovery"})
        print("  new recovery redeem ->", code, "| same contact?", new_use.get("contact") == regE["contact"])
        assert code == 200 and new_use.get("contact") == regE["contact"], f"新復原碼兌換: {code} {new_use}"
        code, _ = hit("/v1/accounts/devices", None, {"X-Account-Token": tokenE})
        assert code == 401, f"復原後舊裝置應失效 401: {code}"

        # ---- 5) A 開一對一聊天室、送訊息；B 長輪詢收到 ----
        code, dm = hit("/v1/talk/groups/dm", {"to": contactB}, {"X-Account-Token": tokenA})
        print("5 dm open        ->", code, "| dm?", dm.get("dm"), "| gid", dm.get("id"))
        assert code == 200 and dm.get("dm") and dm.get("id"), f"好友後開 dm 應成功: {dm}"
        gid = dm["id"]

        code, sent = hit(f"/v1/talk/groups/{gid}/msg", {"kind": "text", "text": "A→B：哈囉"}, {"X-Account-Token": tokenA})
        print("  A send         ->", code, "| seq", sent.get("seq"))
        assert code == 200, f"A 送訊息應成功: {sent}"

        code, pollB = hit(f"/v1/talk/groups/{gid}?after=0&wait=2", None, {"X-Account-Token": tokenB})
        msgsB = [m for m in pollB.get("msgs", []) if m.get("kind") == "text"]
        print("  B poll         ->", code, "| texts:", [m.get("text") for m in msgsB])
        assert code == 200 and any(m.get("text") == "A→B：哈囉" and m.get("from") == contactA for m in msgsB), \
            f"B 應收到 A 的訊息: {pollB}"

        # ---- 6) B 回覆；A 收到（雙向）----
        code, sentB = hit(f"/v1/talk/groups/{gid}/msg", {"kind": "text", "text": "B→A：收到"}, {"X-Account-Token": tokenB})
        print("6 B reply        ->", code, "| seq", sentB.get("seq"))
        assert code == 200, f"B 回覆應成功: {sentB}"
        code, pollA = hit(f"/v1/talk/groups/{gid}?after=0&wait=2", None, {"X-Account-Token": tokenA})
        msgsA = [m for m in pollA.get("msgs", []) if m.get("kind") == "text"]
        print("  A poll         ->", [m.get("text") for m in msgsA])
        assert code == 200 and any(m.get("text") == "B→A：收到" and m.get("from") == contactB for m in msgsA), \
            f"A 應收到 B 的回覆: {pollA}"

        # ---- 7) 第二台裝置（同一帳號登入）也能讀同一聊天室 ----
        code, lb = hit("/v1/accounts/login/begin", {})
        assert code == 200 and lb.get("challenge"), f"login/begin: {lb}"
        assertion = t._assertion(privA, b"chat-e2e-A", lb["challenge"], count=1, der=True)
        code, lv = hit("/v1/accounts/login/verify", assertion)
        print("7 A second device ->", code, "| same contact?", lv.get("contact") == contactA)
        assert code == 200 and lv["contact"] == contactA, f"DER 登入應成功且同 contact: {lv}"
        tokenA2 = lv["device_secret"]
        code, pollA2 = hit(f"/v1/talk/groups/{gid}?after=0&wait=0", None, {"X-Account-Token": tokenA2})
        print("  A device2 poll ->", code, "| texts:", [m.get("text") for m in pollA2.get("msgs", []) if m.get("kind") == "text"])
        assert code == 200 and any(m.get("text") == "B→A：收到" for m in pollA2.get("msgs", [])), \
            f"同帳號第二台裝置應看到同一聊天室: {pollA2}"

        # ---- 8) 撤銷裝置後聊天身分立即失效（同一 token 401）----
        code, devs = hit("/v1/accounts/devices", None, {"X-Account-Token": tokenA2})
        assert code == 200 and devs.get("devices"), f"裝置清單: {devs}"
        code, _ = hit("/v1/accounts/devices/revoke", {"id": devs["devices"][-1]["id"]}, {"X-Account-Token": tokenA2})
        assert code == 200
        code, _ = hit("/v1/talk/groups", None, {"X-Account-Token": tokenA2})
        print("8 revoked device ->", code, "(應 401)")
        assert code == 401, f"撤銷後聊天身分應 401: {code}"
        # 原裝置 tokenA 仍有效
        code, _ = hit("/v1/talk/groups", None, {"X-Account-Token": tokenA})
        assert code == 200, f"另一台裝置應保留: {code}"

        # ---- 9) 資料庫持久化：訊息在 relational 表、好友 peers 還在 ----
        conn = t._pg_connect(cluster.dsn)
        try:
            cur = conn.cursor()
            n_msg = cur.execute("SELECT count(*) FROM talk_group_messages WHERE group_id = %s", (gid,)).fetchone()[0]
            peers = {(r[0], r[1]) for r in cur.execute(
                "SELECT contact_id, peer_id FROM talk_contact_relationships WHERE kind='peers'").fetchall()}
        finally:
            conn.close()
        print("9 db rows        -> msgs:", n_msg, "| peers ok:", (contactA, contactB) in peers and (contactB, contactA) in peers)
        assert n_msg >= 2 and (contactA, contactB) in peers and (contactB, contactA) in peers, \
            f"DB 應有訊息與雙向 peers: msgs={n_msg} peers={peers}"
        # ---- 10) 舊帳號認領 HTTP：舊 token 先聊天→claim→新憑證沿用同 contact／好友／聊天 ----
        legacy_token = "legacy-chain-token-e2e"
        legacy_hash = hashlib.sha256(legacy_token.encode()).hexdigest()
        conn = t._pg_connect(cluster.dsn)
        try:
            cur = conn.cursor()
            cur.execute("INSERT INTO talk_contact_profiles (id, profile) VALUES ('legacyE2E', %s::jsonb)",
                        (json.dumps({"name": "舊朋友", "lang": "zh", "hash": legacy_hash}),))
            # 舊朋友已經是 A 的好友（peers 雙向）→ claim 前後都要看得到同一個聊天室與訊息。
            for owner, peer in (("legacyE2E", contactA), (contactA, "legacyE2E")):
                cur.execute("INSERT INTO talk_contact_relationships (contact_id, kind, position, peer_id) "
                            "SELECT %s, 'peers', COALESCE(MAX(position), 0) + 1, %s "
                            "FROM talk_contact_relationships WHERE contact_id = %s AND kind = 'peers' "
                            "HAVING NOT EXISTS (SELECT 1 FROM talk_contact_relationships "
                            "WHERE contact_id = %s AND kind = 'peers' AND peer_id = %s)",
                            (owner, peer, owner, owner, peer))
            conn.commit()
        finally:
            conn.close()
        # 讓 server 的 TALK reload contacts（正式環境舊聯絡人開機就載入；這裡用一次註冊觸發）。
        register_via_ceremony(b"chat-e2e-D", source_ip="2.3.4.9")
        # 用舊 token（X-Contact-Token）開一對一聊天室、A 先送一則
        code, ldm = hit("/v1/talk/groups/dm", {"to": contactA}, {"X-Contact-Token": legacy_token})
        assert code == 200 and ldm.get("dm"), f"舊 token 應可開 dm: {ldm}"
        gid_legacy = ldm["id"]
        code, _ = hit(f"/v1/talk/groups/{gid_legacy}/msg", {"kind": "text", "text": "claim 前的訊息"},
                      {"X-Account-Token": tokenA})
        assert code == 200, "A 應可送訊息給舊朋友"
        # claim：bad token 401、正常 200 沿用 legacyE2E
        code, _ = hit("/v1/accounts/claim/begin", {}, {"X-Contact-Token": "wrong"})
        print("10 claim bad token ->", code, "(應 401)")
        assert code == 401
        code, cb = hit("/v1/accounts/claim/begin", {}, {"X-Contact-Token": legacy_token})
        assert code == 200 and cb.get("challenge"), f"claim/begin: {cb}"
        privC = asym.ec.generate_private_key(asym.ec.SECP256R1())
        numsC = privC.public_key().public_numbers()
        catt = t._attestation(b"chat-e2e-C", t._cose_p256(numsC.x, numsC.y), cb["challenge"], count=0)
        code, claim = hit("/v1/accounts/claim",
                          {"birth_year": 1990, "birth_month": 5, "attestation": catt,
                           "device": {"platform": "android", "name": "Fold5"}},
                          {"X-Contact-Token": legacy_token, "X-Dylan-Client-IP": "3.4.5.6"})
        print("  claim           ->", code, "| contact==legacy?", claim.get("contact") == "legacyE2E")
        assert code == 200 and claim["contact"] == "legacyE2E", f"claim 應沿用 legacyE2E: {claim}"
        tokenC = claim["device_secret"]
        # 新憑證：同一聊天室、看得到 claim 前訊息
        code, groupsC = hit("/v1/talk/groups", None, {"X-Account-Token": tokenC})
        assert code == 200 and any(g["id"] == gid_legacy for g in groupsC.get("groups", [])), \
            f"claim 後新憑證應看到同一聊天室: {groupsC}"
        code, pollC = hit(f"/v1/talk/groups/{gid_legacy}?after=0&wait=0", None, {"X-Account-Token": tokenC})
        assert any(m.get("text") == "claim 前的訊息" for m in pollC.get("msgs", [])), \
            f"claim 前訊息要保留: {pollC}"
        # 舊 token 仍可用（舊 App 相容）；重複認領 409
        code, _ = hit("/v1/talk/groups", None, {"X-Contact-Token": legacy_token})
        assert code == 200, "claim 後舊 token 仍應可用（舊 App 相容）"
        code, _ = hit("/v1/accounts/claim/begin", {}, {"X-Contact-Token": legacy_token})
        print("  claim again     ->", code, "(應 409)")
        assert code == 409
        # 停用帳號 → 新舊憑證都 401；恢復 → 又 200（contact_active）
        conn = t._pg_connect(cluster.dsn)
        try:
            cur = conn.cursor()
            cur.execute("UPDATE dylan_accounts.people SET disabled_at = clock_timestamp() "
                        "WHERE contact_id = 'legacyE2E'")
            conn.commit()
        finally:
            conn.close()
        code_new, _ = hit("/v1/talk/groups", None, {"X-Account-Token": tokenC})
        code_old, _ = hit("/v1/talk/groups", None, {"X-Contact-Token": legacy_token})
        print("  disabled        -> new", code_new, "/ old", code_old, "(都應 401)")
        assert code_new == 401 and code_old == 401
        conn = t._pg_connect(cluster.dsn)
        try:
            cur = conn.cursor()
            cur.execute("UPDATE dylan_accounts.people SET disabled_at = NULL WHERE contact_id = 'legacyE2E'")
            conn.commit()
        finally:
            conn.close()
        assert hit("/v1/talk/groups", None, {"X-Account-Token": tokenC})[0] == 200
        assert hit("/v1/talk/groups", None, {"X-Contact-Token": legacy_token})[0] == 200
        # 撤銷全部裝置（legacy_revoked_at）→ 舊 token 永久 401、新裝置憑證 401（要重新 Passkey 登入）
        conn = t._pg_connect(cluster.dsn)
        try:
            cur = conn.cursor()
            cur.execute("UPDATE dylan_accounts.people SET legacy_revoked_at = clock_timestamp() "
                        "WHERE contact_id = 'legacyE2E'")
            cur.execute("UPDATE dylan_accounts.devices SET revoked_at = clock_timestamp() "
                        "WHERE person_id = (SELECT id FROM dylan_accounts.people WHERE contact_id = 'legacyE2E')")
            conn.commit()
        finally:
            conn.close()
        code_old, _ = hit("/v1/talk/groups", None, {"X-Contact-Token": legacy_token})
        code_new, _ = hit("/v1/talk/groups", None, {"X-Account-Token": tokenC})
        print("  revoke all      -> old", code_old, "/ new", code_new, "(都應 401)")
        assert code_old == 401 and code_new == 401
        print("FAILS: none — 全部通過")
    finally:
        p.send_signal(signal.SIGTERM)
        try:
            p.wait(timeout=10)
        except subprocess.TimeoutExpired:
            p.kill()
        out = p.stdout.read().decode("utf-8", "replace") if p.stdout else ""
        if any(x in out for x in ("Traceback", "ERROR", "Exception")):
            print("--- fake_host output (tail) ---")
            print(out[-3000:])
        shutil.rmtree(tmp, ignore_errors=True)
finally:
    cluster.close()
