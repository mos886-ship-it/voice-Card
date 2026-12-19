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


def hit_raw(path, headers=None):
    """GET 二進位（貼圖 PNG）；回 (status, bytes, content_type)。"""
    req = urllib.request.Request(BASE + path, headers=headers or {}, method="GET")
    try:
        r = urllib.request.urlopen(req, timeout=8)
        return r.status, r.read(), r.headers.get("Content-Type", "")
    except urllib.error.HTTPError as e:
        return e.code, e.read(), e.headers.get("Content-Type", "")


def start_fake(env_extra=None):
    tmp = tempfile.mkdtemp(prefix="dylan-chat-e2e-")
    env = dict(os.environ)
    env["DYLAN_MEDIA_DIR"] = os.path.join(tmp, "media")   # A14：媒體檔寫測試暫存，不碰 /mnt/hdd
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

        # ---- 4e) A1/A2/A3/A4/A5：名稱、個人檔案、對話清單、訊息語言欄、已讀 ----
        code, profA = hit("/v1/accounts/profile", None, {"X-Account-Token": tokenA})
        assert code == 200 and profA.get("name") == "" and profA.get("langs") == [] \
            and profA.get("avatar_url") is None and profA.get("cover_url") is None, f"預設 profile: {profA}"
        code, upd = hit("/v1/accounts/profile", {"name": "秀蘭阿姨", "bio": "愛煮飯", "place": "台南",
                                                 "work": "退休", "langs": ["zh-TW", "nan"], "tz": "Asia/Taipei"},
                        {"X-Account-Token": tokenA})
        assert code == 200 and upd.get("name") == "秀蘭阿姨" and upd.get("langs") == ["zh-TW", "nan"], f"A2 POST: {upd}"
        code, profB = hit(f"/v1/accounts/profile/{contactA}", None, {"X-Account-Token": tokenB})
        assert code == 200 and profB.get("bio") == "愛煮飯" and profB.get("place") == "台南" \
            and profB.get("work") == "退休" and profB.get("tz") == "Asia/Taipei", f"A2 好友讀: {profB}"
        code, fa2 = hit("/v1/accounts/friends", None, {"X-Account-Token": tokenB})
        assert code == 200 and fa2.get("profiles", {}).get(contactA, {}).get("name") == "秀蘭阿姨", f"A1 名稱: {fa2}"
        code, prof_bad = hit("/v1/accounts/profile", None, {"X-Account-Token": "bad"})
        assert code == 401, f"A2 壞 token 應 401: {code} {prof_bad}"
        # 非好友讀 profile → 404（用已復原帳號 E 的新裝置憑證）
        tokenE2 = new_use["device_secret"]
        code, prof_nonfriend = hit(f"/v1/accounts/profile/{contactA}", None, {"X-Account-Token": tokenE2})
        assert code == 404, f"A2 非好友應 404: {code} {prof_nonfriend}"

        # A4：/v1/accounts/dm 帶 lang/src/translated（以及未帶 lang 時預設用個人檔案語言）
        code, adm4 = hit("/v1/accounts/dm", {"peer": contactB, "after": 0, "text": "A4 翻譯測試", "client": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                                             "lang": "zh-TW", "src": "zh-TW", "translated": "A4 translated"},
                         {"X-Account-Token": tokenA})
        assert code == 200 and any(m.get("text") == "A4 翻譯測試" and m.get("translated") == "A4 translated"
                                    and m.get("lang") == "zh-TW" and m.get("src") == "zh-TW"
                                    for m in adm4.get("msgs", [])), f"A4 訊息欄位: {adm4}"
        assert "peer_read" in adm4 and "my_read" in adm4, f"A4/A5 dm 回包應帶已讀: {adm4}"
        code, admB4 = hit("/v1/accounts/dm", {"peer": contactA, "after": 0}, {"X-Account-Token": tokenB})
        assert code == 200 and any(m.get("text") == "A4 翻譯測試" for m in admB4.get("msgs", [])), f"A4 B 收: {admB4}"
        last_seq_B = max(m.get("seq", 0) for m in admB4.get("msgs", []))

        # A3：對話清單（B 尚未已讀 → unread >=1；名字、最後一則、毫秒 at）
        code, chatsB = hit("/v1/accounts/chats", None, {"X-Account-Token": tokenB})
        chatB = next((c for c in chatsB.get("chats", []) if c.get("peer") == contactA), None) if code == 200 else None
        assert code == 200 and chatB and chatB.get("name") == "秀蘭阿姨" \
            and chatB.get("last", {}).get("text") == "A4 翻譯測試" and chatB.get("unread", 0) >= 1 \
            and isinstance(chatB.get("last", {}).get("at"), int), f"A3 chats: {code} {chatsB}"

        # A5：已讀回報 → B 讀到 last_seq_B，再看 chats unread 變 0；A 回報時拿到 peer_read
        code, rd = hit("/v1/accounts/messages/read", {"peer": contactA, "seq": last_seq_B}, {"X-Account-Token": tokenB})
        assert code == 200 and rd.get("my_read") == last_seq_B and "peer_read" in rd, f"A5 read: {code} {rd}"
        code, chatsB2 = hit("/v1/accounts/chats", None, {"X-Account-Token": tokenB})
        chatB2 = next((c for c in chatsB2.get("chats", []) if c.get("peer") == contactA), None)
        assert chatB2 and chatB2.get("unread") == 0 and chatB2.get("peer_read", -1) >= 0, f"A5 unread 歸零: {chatB2}"
        code, rdA = hit("/v1/accounts/messages/read", {"peer": contactB, "seq": 1}, {"X-Account-Token": tokenA})
        assert code == 200 and rdA.get("peer_read") == last_seq_B, f"A5 A 看到對方已讀: {rdA}"
        code, rdbad = hit("/v1/accounts/messages/read", {"peer": contactA, "seq": 0}, {"X-Account-Token": tokenA})
        assert code == 403, f"A5 非好友/自己 403: {code} {rdbad}"

        # ---- 4j) A11：帳號一對一多媒體（sticker／location／voice／re／收回）----
        code, st = hit("/v1/accounts/dm", {"peer": contactB, "after": 0, "kind": "sticker",
                                            "sticker": "e:😀", "client": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                                            "re": last_seq_B},
                       {"X-Account-Token": tokenA})
        st_msg = next((m for m in st.get("msgs", []) if m.get("kind") == "sticker"), None) if code == 200 else None
        assert code == 200 and st_msg and st_msg.get("sticker") == "e:😀" and st_msg.get("re") == last_seq_B \
            and st.get("gid") == st.get("id"), f"A11 sticker: {code} {st}"
        seq_sticker = st_msg["seq"]
        code, loc = hit("/v1/accounts/dm", {"peer": contactB, "after": 0, "kind": "location",
                                             "lat": 25.033, "lon": 121.5654, "acc": 12, "place": "台北車站"},
                        {"X-Account-Token": tokenA})
        loc_msg = next((m for m in loc.get("msgs", []) if m.get("kind") == "location"), None) if code == 200 else None
        assert code == 200 and loc_msg and abs(loc_msg.get("lat", 0) - 25.033) < 1e-6 \
            and abs(loc_msg.get("lon", 0) - 121.5654) < 1e-6 and loc_msg.get("place") == "台北車站", f"A11 location: {code} {loc}"
        code, voice = hit("/v1/accounts/dm", {"peer": contactB, "after": 0, "kind": "voice",
                                               "text": "語音聽寫", "dur": 5, "lang": "zh-TW",
                                               "client": "cccccccccccccccccccccccccccccccc"},
                          {"X-Account-Token": tokenA})
        voice_msg = next((m for m in voice.get("msgs", []) if m.get("kind") == "voice"), None) if code == 200 else None
        assert code == 200 and voice_msg and voice_msg.get("text") == "語音聽寫" \
            and voice_msg.get("dur") == 5, f"A11 voice: {code} {voice}"
        # B 用 re 回覆 A 的貼圖；A 收到 re == seq_sticker
        code, rep = hit("/v1/accounts/dm", {"peer": contactA, "after": 0, "text": "回覆貼圖",
                                             "client": "dddddddddddddddddddddddddddddddd", "re": seq_sticker},
                        {"X-Account-Token": tokenB})
        rep_msg = next((m for m in rep.get("msgs", []) if m.get("text") == "回覆貼圖"), None) if code == 200 else None
        assert code == 200 and rep_msg and rep_msg.get("re") == seq_sticker, f"A11 re: {code} {rep}"
        seq_reply = rep_msg["seq"]
        code, bad_kind = hit("/v1/accounts/dm", {"peer": contactB, "kind": "bogus", "after": 0},
                             {"X-Account-Token": tokenA})
        assert code == 400, f"A11 不支援 kind 應 400: {code} {bad_kind}"
        # A 收回自己的貼圖 → kind=recalled、貼圖欄位消失；B 收回 A 的訊息 → 404
        time.sleep(1.1)   # 送訊限流 5 則／秒（測試連續送很快）
        code, rec = hit("/v1/accounts/dm/recall", {"peer": contactB, "seq": seq_sticker},
                        {"X-Account-Token": tokenA})
        assert code == 200 and rec == {"ok": True}, f"A11 recall: {code} {rec}"
        code, pollB11 = hit("/v1/accounts/dm", {"peer": contactA, "after": 0}, {"X-Account-Token": tokenB})
        recalled = next((m for m in pollB11.get("msgs", []) if m.get("seq") == seq_sticker), None)
        assert code == 200 and recalled and recalled.get("kind") == "recalled" \
            and "sticker" not in recalled, f"A11 收回後: {pollB11}"
        code, rec_other = hit("/v1/accounts/dm/recall", {"peer": contactA, "seq": voice_msg["seq"]},
                              {"X-Account-Token": tokenB})
        assert code == 404, f"A11 只能收回自己的訊息: {code} {rec_other}"
        code, rec_bad = hit("/v1/accounts/dm/recall", {"peer": contactB, "seq": "x"},
                            {"X-Account-Token": tokenA})
        assert code == 400, f"A11 recall seq 格式: {code} {rec_bad}"
        code, rec_403 = hit("/v1/accounts/dm/recall", {"peer": contactB, "seq": seq_sticker},
                            {"X-Account-Token": tokenE2})
        assert code == 403, f"A11 非好友收回 403: {code} {rec_403}"

        # ---- 4k) A12：帳號貼圖包跨端（建立／列表／發布／好友讀＋PNG／dm pack sticker／刪除）----
        st_png = t._fake_png(512, 512, b"e2e-sticker")
        code, pk = hit("/v1/accounts/stickers/packs",
                       {"title": "跨端貼圖", "stickers": [{"id": "p1", "label": "一號",
                                                           "png_base64": t._b64(st_png)}]},
                       {"X-Account-Token": tokenA})
        assert code == 200 and pk.get("count") == 1 and pk.get("pack_id"), f"A12 建立包: {code} {pk}"
        pack_id = pk["pack_id"]
        code, plist = hit("/v1/accounts/stickers/packs", None, {"X-Account-Token": tokenA})
        pack = next((x for x in plist.get("packs", []) if x.get("id") == pack_id), None) if code == 200 else None
        assert pack and pack.get("title") == "跨端貼圖" and pack.get("shared") is False \
            and pack.get("stickers") == [{"id": "p1", "label": "一號"}], f"A12 列表: {code} {plist}"
        code, _ = hit(f"/v1/accounts/stickers/packs/{pack_id}", None, {"X-Account-Token": tokenB})
        assert code == 404, f"A12 未發布好友應 404: {code}"
        code, shr = hit(f"/v1/accounts/stickers/packs/{pack_id}/share", {"shared": True},
                        {"X-Account-Token": tokenA})
        assert code == 200 and shr.get("shared") is True, f"A12 分享: {code} {shr}"
        code, pb = hit(f"/v1/accounts/stickers/packs/{pack_id}", None, {"X-Account-Token": tokenB})
        assert code == 200 and pb.get("title") == "跨端貼圖" and pb.get("shared") is True, f"A12 好友詳情: {code} {pb}"
        code, raw, ctype = hit_raw(f"/v1/accounts/stickers/file/{pack_id}/p1", {"X-Account-Token": tokenB})
        assert code == 200 and raw == st_png and "image/png" in ctype, f"A12 PNG: {code} {ctype} {len(raw)}"
        code, _, _ = hit_raw(f"/v1/accounts/stickers/file/{pack_id}/p1", {"X-Account-Token": tokenE2})
        assert code == 404, f"A12 非好友取 PNG 應 404: {code}"
        # dm 送 pack/sticker（欄位式＋字串式 "pack/sticker"）
        time.sleep(1.1)
        code, spl = hit("/v1/accounts/dm", {"peer": contactB, "after": 0, "kind": "sticker", "pack": pack_id,
                                             "sticker": "p1", "client": "eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee"},
                        {"X-Account-Token": tokenA})
        smsg = next((m for m in spl.get("msgs", []) if m.get("kind") == "sticker"
                     and m.get("pack") == pack_id and m.get("sticker") == "p1"), None) if code == 200 else None
        assert code == 200 and smsg, f"A12 dm pack sticker: {code} {spl}"
        time.sleep(1.1)
        code, sstr = hit("/v1/accounts/dm", {"peer": contactB, "after": 0, "kind": "sticker",
                                              "sticker": f"{pack_id}/p1",
                                              "client": "ffffffffffffffffffffffffffffffff"},
                         {"X-Account-Token": tokenA})
        smsg2 = next((m for m in sstr.get("msgs", []) if m.get("kind") == "sticker"
                      and m.get("pack") == pack_id and m.get("client") == "ffffffffffffffffffffffffffffffff"),
                      None) if code == 200 else None
        assert code == 200 and smsg2 and smsg2.get("sticker") == "p1", f"A12 dm 字串式 pack/sticker: {code} {sstr}"
        code, _ = hit("/v1/accounts/dm", {"peer": contactB, "after": 0, "kind": "sticker",
                                           "pack": "00000000-0000-0000-0000-000000000000", "sticker": "p1",
                                           "client": "11111111111111111111111111111111"},
                      {"X-Account-Token": tokenA})
        assert code == 404, f"A12 不存在的包送訊應 404: {code}"
        # 發布收回 → 好友讀不到；非建立者不能刪；建立者刪除 → PNG／送訊 404
        code, unshr = hit(f"/v1/accounts/stickers/packs/{pack_id}/share", {"shared": False},
                          {"X-Account-Token": tokenA})
        assert code == 200 and unshr.get("shared") is False
        code, _ = hit(f"/v1/accounts/stickers/packs/{pack_id}", None, {"X-Account-Token": tokenB})
        assert code == 404, f"A12 收回後好友應 404: {code}"
        code, _ = hit(f"/v1/accounts/stickers/packs/{pack_id}", None, {"X-Account-Token": tokenB}, method="DELETE")
        assert code == 403, f"A12 非建立者刪除應 403: {code}"
        code, delr = hit(f"/v1/accounts/stickers/packs/{pack_id}", None, {"X-Account-Token": tokenA}, method="DELETE")
        assert code == 200 and delr == {"ok": True}, f"A12 刪除: {code} {delr}"
        code, _, _ = hit_raw(f"/v1/accounts/stickers/file/{pack_id}/p1", {"X-Account-Token": tokenA})
        assert code == 404, f"A12 刪除後 PNG 應 404: {code}"
        time.sleep(1.1)
        code, _ = hit("/v1/accounts/dm", {"peer": contactB, "after": 0, "kind": "sticker", "pack": pack_id,
                                           "sticker": "p1", "client": "22222222222222222222222222222222"},
                      {"X-Account-Token": tokenA})
        assert code == 404, f"A12 已刪除包送訊應 404: {code}"

        # ---- 4l) A13：伺服器貼圖生成未開放 → 501（無 token 401；App 自動跳自備金鑰）----
        code, g0 = hit("/v1/accounts/stickers/generate", {"prompt": "貓咪", "count": 1}, {})
        assert code == 401, f"A13 無 token 應 401: {code} {g0}"
        code, g1 = hit("/v1/accounts/stickers/generate", {"prompt": "貓咪", "count": 2},
                       {"X-Account-Token": tokenA})
        assert code == 501 and isinstance(g1.get("error"), str), f"A13 POST 應 501: {code} {g1}"
        code, g2 = hit("/v1/accounts/stickers/generate/bogus", None, {"X-Account-Token": tokenA})
        assert code == 501, f"A13 GET 狀態應 501: {code} {g2}"
        code, g3 = hit("/v1/accounts/stickers/generate/bogus/file/f1", None, {"X-Account-Token": tokenA})
        assert code == 501, f"A13 GET 檔案應 501: {code} {g3}"

        # ---- 4m) A14：DM 照片／影片媒體（上傳／讀取權限／送訊 kind=photo|video／收回）----
        mjpg = b"\xff\xd8\xff\xe0" + b"e2e-jpeg" * 8
        mthumb = b"\xff\xd8\xff\xe0" + b"e2e-thumb" * 5
        mmp4 = b"\x00\x00\x00\x18ftypmp42" + b"e2e-video" * 20
        code, up = hit("/v1/accounts/dm/media", {"kind": "photo", "mime": "image/jpeg", "name": "p.jpg",
                                                 "bytes_base64": t._b64(mjpg)},
                       {"X-Account-Token": tokenA})
        assert code == 200 and up.get("media_id") and up.get("kind") == "photo" \
            and up.get("bytes") == len(mjpg), f"A14 上傳照片: {code} {up}"
        pic_id = up["media_id"]
        code, raw, ctype = hit_raw(f"/v1/accounts/dm/media/{pic_id}", {"X-Account-Token": tokenA})
        assert code == 200 and raw == mjpg and "image/jpeg" in ctype, f"A14 自己讀照片: {code} {ctype}"
        code, raw, ctype = hit_raw(f"/v1/accounts/dm/media/{pic_id}", {"X-Account-Token": tokenB})
        assert code == 200 and raw == mjpg, f"A14 好友讀照片: {code}"
        code, _, _ = hit_raw(f"/v1/accounts/dm/media/{pic_id}", {"X-Account-Token": tokenE2})
        assert code == 404, f"A14 非好友讀照片應 404: {code}"
        code, upv = hit("/v1/accounts/dm/media", {"kind": "video", "mime": "video/mp4", "name": "v.mp4",
                                                  "bytes_base64": t._b64(mmp4),
                                                  "thumb_base64": t._b64(mthumb)},
                        {"X-Account-Token": tokenA})
        assert code == 200 and upv.get("kind") == "video" and upv.get("bytes") == len(mmp4), f"A14 上傳影片: {code} {upv}"
        vid_id = upv["media_id"]
        code, th, tctype = hit_raw(f"/v1/accounts/dm/media/{vid_id}/thumb", {"X-Account-Token": tokenB})
        assert code == 200 and th == mthumb and "image/jpeg" in tctype, f"A14 好友讀影片縮圖: {code} {tctype}"
        code, upbad = hit("/v1/accounts/dm/media", {"kind": "video", "mime": "video/mp4",
                                                     "bytes_base64": t._b64(mmp4)}, {"X-Account-Token": tokenA})
        assert code == 400, f"A14 影片缺縮圖應 400: {code} {upbad}"
        # 送 photo 訊息（帶 media_id）→ B 收到 kind photo / media_id / thumb false
        time.sleep(1.1)
        code, sp1 = hit("/v1/accounts/dm", {"peer": contactB, "after": 0, "kind": "photo", "media_id": pic_id,
                                             "client": "33333333333333333333333333333333"},
                        {"X-Account-Token": tokenA})
        pmsg = next((m for m in sp1.get("msgs", []) if m.get("kind") == "photo"
                     and m.get("media_id") == pic_id), None) if code == 200 else None
        assert code == 200 and pmsg and pmsg.get("thumb") is False, f"A14 photo 訊息: {code} {sp1}"
        pic_seq = pmsg["seq"]
        # 送 video 訊息（帶 dur、re 回覆 photo）
        time.sleep(1.1)
        code, sv1 = hit("/v1/accounts/dm", {"peer": contactB, "after": 0, "kind": "video", "media_id": vid_id,
                                             "dur": 3.5, "re": pic_seq,
                                             "client": "44444444444444444444444444444444"},
                        {"X-Account-Token": tokenA})
        vmsg = next((m for m in sv1.get("msgs", []) if m.get("kind") == "video"
                     and m.get("media_id") == vid_id), None) if code == 200 else None
        assert code == 200 and vmsg and vmsg.get("dur") == 3.5 and vmsg.get("thumb") is True \
            and vmsg.get("re") == pic_seq, f"A14 video 訊息: {code} {sv1}"
        # B 輪詢確認收到
        code, pb14 = hit("/v1/accounts/dm", {"peer": contactA, "after": 0}, {"X-Account-Token": tokenB})
        assert code == 200 and any(m.get("kind") == "photo" and m.get("media_id") == pic_id
                                    for m in pb14.get("msgs", [])) \
            and any(m.get("kind") == "video" and m.get("media_id") == vid_id and m.get("dur") == 3.5
                    for m in pb14.get("msgs", [])), f"A14 B 收到媒體: {pb14}"
        # 別人的媒體不能送（403）；類型不符 400；video 缺 dur 400
        code, _ = hit("/v1/accounts/dm", {"peer": contactA, "after": 0, "kind": "photo", "media_id": pic_id,
                                           "client": "55555555555555555555555555555555"},
                      {"X-Account-Token": tokenB})
        assert code == 403, f"A14 送別人的媒體應 403: {code}"
        code, _ = hit("/v1/accounts/dm", {"peer": contactB, "after": 0, "kind": "video", "media_id": pic_id,
                                           "dur": 1, "client": "66666666666666666666666666666666"},
                      {"X-Account-Token": tokenA})
        assert code == 400, f"A14 媒體類型不符應 400: {code}"
        code, _ = hit("/v1/accounts/dm", {"peer": contactB, "after": 0, "kind": "video", "media_id": vid_id,
                                           "client": "77777777777777777777777777777777"},
                      {"X-Account-Token": tokenA})
        assert code == 400, f"A14 video 缺 dur 應 400: {code}"
        # 照片訊息可收回（同 sticker 規則 → recalled，media_id 欄位移除）
        time.sleep(1.1)
        code, recm = hit("/v1/accounts/dm/recall", {"peer": contactB, "seq": pic_seq}, {"X-Account-Token": tokenA})
        assert code == 200 and recm == {"ok": True}, f"A14 收回照片訊息: {code} {recm}"
        code, pb14b = hit("/v1/accounts/dm", {"peer": contactA, "after": 0}, {"X-Account-Token": tokenB})
        recmsg = next((m for m in pb14b.get("msgs", []) if m.get("seq") == pic_seq), None)
        assert recmsg and recmsg.get("kind") == "recalled" and "media_id" not in recmsg, f"A14 收回後: {pb14b}"

        # ---- 4f) A6/A7：群組分類、下一個活動、待你處理 ----
        at_ms = int(time.time() * 1000) + 2 * 86400 * 1000
        code, grp = hit("/v1/talk/groups", {"name": "家庭群", "members": [contactB], "kind": "friend"},
                        {"X-Account-Token": tokenA})
        assert code == 200 and grp.get("kind") == "friend" and grp.get("next_event") is None \
            and grp.get("pending") == [], f"A6 建立群組 kind: {code} {grp}"
        gid_fam = grp["id"]
        code, _ = hit(f"/v1/talk/groups/{gid_fam}/accept", {}, {"X-Account-Token": tokenB})
        assert code == 200, f"B 接受群組邀請: {code}"
        code, ev = hit(f"/v1/talk/groups/{gid_fam}/event", {"title": "週日晚餐", "at": at_ms},
                       {"X-Account-Token": tokenA})
        assert code == 200 and ev.get("event", {}).get("title") == "週日晚餐" \
            and ev["event"].get("confirmed") == 1 and ev["event"].get("total") == 2, f"A7 建活動: {code} {ev}"
        ev_id = ev["event"]["id"]
        code, gb = hit("/v1/talk/groups", None, {"X-Account-Token": tokenB})
        gb_fam = next((g for g in gb.get("groups", []) if g.get("id") == gid_fam), None)
        assert gb_fam and gb_fam.get("next_event", {}).get("title") == "週日晚餐" \
            and gb_fam["next_event"].get("confirmed") == 1 and gb_fam["next_event"].get("total") == 2 \
            and any(p.get("event_id") == ev_id and p.get("kind") == "confirm" for p in gb_fam.get("pending", [])), \
            f"A7 B 待你處理: {gb_fam}"
        ga_fam = next((g for g in hit("/v1/talk/groups", None, {"X-Account-Token": tokenA})[1].get("groups", [])
                       if g.get("id") == gid_fam), None)
        assert ga_fam and ga_fam.get("pending") == [], f"A7 建立者不 pending: {ga_fam}"
        code, rsvp = hit(f"/v1/talk/groups/{gid_fam}/rsvp", {"event_id": ev_id, "answer": "yes"},
                         {"X-Account-Token": tokenB})
        assert code == 200 and rsvp["event"].get("confirmed") == 2 and rsvp["event"].get("total") == 2, f"A7 rsvp: {rsvp}"
        gb2 = next((g for g in hit("/v1/talk/groups", None, {"X-Account-Token": tokenB})[1].get("groups", [])
                    if g.get("id") == gid_fam), None)
        assert gb2 and gb2.get("pending") == [] and gb2["next_event"]["confirmed"] == 2, f"A7 確認後: {gb2}"
        code, evbad = hit(f"/v1/talk/groups/{gid_fam}/rsvp", {"event_id": "nope", "answer": True},
                          {"X-Account-Token": tokenB})
        assert code == 404, f"A7 找不到活動 404: {code} {evbad}"

        # ---- 4n) A15–A21：react/report/live location、群組設定/預覽加入/媒體/貼圖、Events API ----
        # A17：建立活動團（can_host/pinned_samples/event_date）＋好友群 settings/rename
        code, ag = hit("/v1/talk/groups", {"name": "週末活動團", "members": [contactB], "kind": "activity",
                                            "can_host": "admin", "pinned_samples": ["dinner", "custom"],
                                            "event_date": "2026-12-31"},
                       {"X-Account-Token": tokenA})
        assert code == 200 and ag.get("can_host") == "admin" and ag.get("pinned_samples") == ["dinner", "custom"] \
            and ag.get("event_date") == "2026-12-31" and ag.get("archived") is False, f"A17 建立活動團: {code} {ag}"
        gid_act = ag["id"]
        # A18：預覽（不加入）→ 用邀請碼加入
        code, prev = hit(f"/v1/talk/groups/join/{gid_act}", None, {"X-Account-Token": tokenB})
        assert code == 200 and prev.get("kind") == "activity" and prev.get("members_count") == 1 \
            and prev.get("invited_to_me") is True, f"A18 預覽: {code} {prev}"
        code, prev2 = hit("/v1/talk/groups/preview", {"code": gid_act}, {"X-Account-Token": tokenB})
        assert code == 200 and prev2.get("id") == gid_act, f"A18 POST 預覽: {code} {prev2}"
        code, jg = hit("/v1/talk/groups/join", {"code": gid_act}, {"X-Account-Token": tokenB})
        assert code == 200 and len(jg.get("members", [])) == 2, f"A18 加入: {code} {jg}"
        code, prev3 = hit(f"/v1/talk/groups/join/{gid_act}", None, {"X-Account-Token": tokenE2})
        assert code == 200 and prev3.get("invited_to_me") is False, f"A18 非受邀預覽: {code} {prev3}"
        code, stg = hit(f"/v1/talk/groups/{gid_act}/settings", {"can_host": "all", "pinned_samples": ["golf"],
                                                                "archived": True}, {"X-Account-Token": tokenA})
        assert code == 200 and stg.get("can_host") == "all" and stg.get("pinned_samples") == ["golf"] \
            and stg.get("archived") is True and isinstance(stg.get("archived_at"), int), f"A17 settings: {code} {stg}"
        code, jx = hit("/v1/talk/groups/join", {"code": gid_act}, {"X-Account-Token": tokenE2})
        assert code == 409, f"A18 已封存群組不能加入: {code} {jx}"
        code, rnm = hit(f"/v1/talk/groups/{gid_fam}/rename", {"name": "家庭群2", "pinned_samples": ["hiking", "care"]},
                        {"X-Account-Token": tokenA})
        assert code == 200 and rnm.get("name") == "家庭群2" and rnm.get("pinned_samples") == ["hiking", "care"] \
            and rnm.get("can_host") == "all", f"A17 rename+settings: {code} {rnm}"
        # A15：DM 表情回應（空 emoji 取消）＋檢舉
        code, rc = hit("/v1/accounts/dm/react", {"peer": contactA, "seq": vmsg["seq"], "emoji": "👍"},
                       {"X-Account-Token": tokenB})
        assert code == 200 and rc.get("reacts", {}).get(contactB) == "👍", f"A15 react: {code} {rc}"
        code, pb = hit("/v1/accounts/dm", {"peer": contactB, "after": 0}, {"X-Account-Token": tokenA})
        rmsg = next((m for m in pb.get("msgs", []) if m.get("seq") == vmsg["seq"]), None)
        assert rmsg and pb.get("reacts", {}).get(str(vmsg["seq"]), {}).get(contactB) == "👍", f"A15 reacts 同步: {pb}"
        code, rc0 = hit("/v1/accounts/dm/react", {"peer": contactA, "seq": vmsg["seq"], "emoji": ""},
                        {"X-Account-Token": tokenB})
        assert code == 200 and rc0.get("reacts") == {}, f"A15 取消 react: {code} {rc0}"
        code, rep = hit("/v1/accounts/report", {"peer": contactB, "seq": vmsg["seq"], "reason": "spam"},
                        {"X-Account-Token": tokenA})
        assert code == 200 and rep == {"ok": True}, f"A15 report: {code} {rep}"
        code, _ = hit("/v1/accounts/report", {"peer": contactB, "seq": vmsg["seq"], "reason": ""},
                      {"X-Account-Token": tokenA})
        assert code == 400, f"A15 report 空原因: {code}"
        # A16：DM location 帶 live/until/session 原樣回傳
        time.sleep(1.1)
        until_ms = int(time.time() * 1000) + 600000
        code, locp = hit("/v1/accounts/dm", {"peer": contactB, "after": 0, "kind": "location", "lat": 25.033,
                                              "lon": 121.565, "acc": -5, "live": True, "until": until_ms,
                                              "session": "sess1"}, {"X-Account-Token": tokenA})
        lmsg = next((m for m in locp.get("msgs", []) if m.get("kind") == "location"
                     and m.get("session") == "sess1"), None) if code == 200 else None
        assert code == 200 and lmsg and lmsg.get("live") is True and lmsg.get("until") == until_ms, f"A16 live location: {code} {locp}"
        # A19：群組媒體上傳／讀取（限成員）／送 photo 訊息／收回；群組貼圖包＋表情
        code, gup = hit(f"/v1/talk/groups/{gid_fam}/media", {"kind": "photo", "mime": "image/jpeg", "name": "g.jpg",
                                                              "bytes_base64": t._b64(mjpg)},
                        {"X-Account-Token": tokenA})
        assert code == 200 and gup.get("media_id"), f"A19 群組媒體上傳: {code} {gup}"
        gmid = gup["media_id"]
        code, graw, gctype = hit_raw(f"/v1/talk/groups/{gid_fam}/media/{gmid}", {"X-Account-Token": tokenB})
        assert code == 200 and graw == mjpg, f"A19 成員讀群組媒體: {code} {gctype}"
        code, _, _ = hit_raw(f"/v1/talk/groups/{gid_fam}/media/{gmid}", {"X-Account-Token": tokenE2})
        assert code == 404, f"A19 非成員讀群組媒體應 404: {code}"
        code, _ = hit(f"/v1/talk/groups/{gid_fam}/media", {"kind": "photo", "mime": "image/jpeg",
                                                            "bytes_base64": t._b64(mjpg)},
                      {"X-Account-Token": tokenE2})
        assert code == 404, f"A19 非成員上傳應 404: {code}"
        time.sleep(1.1)
        code, gmsg = hit(f"/v1/talk/groups/{gid_fam}/msg", {"kind": "photo", "media_id": gmid,
                                                             "client": "88888888888888888888888888888888"},
                         {"X-Account-Token": tokenA})
        assert code == 200 and gmsg.get("seq"), f"A19 群組 photo 訊息: {code} {gmsg}"
        gseq = gmsg["seq"]
        code, gpoll = hit(f"/v1/talk/groups/{gid_fam}?after=0", None, {"X-Account-Token": tokenB})
        gm = next((m for m in gpoll.get("msgs", []) if m.get("seq") == gseq), None)
        assert gpoll and gm and gm.get("kind") == "photo" and gm.get("media_id") == gmid, f"A19 B 收到群組照片: {code} {gpoll}"
        code, _ = hit(f"/v1/talk/groups/{gid_fam}/msg", {"kind": "photo", "media_id": gmid,
                                                          "client": "99999999999999999999999999999999"},
                      {"X-Account-Token": tokenB})
        assert code == 403, f"A19 別人的群組媒體送訊應 403: {code}"
        time.sleep(1.1)
        code, grec = hit(f"/v1/talk/groups/{gid_fam}/recall", {"seq": gseq}, {"X-Account-Token": tokenA})
        assert code == 200, f"A19 群組收回: {code} {grec}"
        code, gpoll2 = hit(f"/v1/talk/groups/{gid_fam}?after=0", None, {"X-Account-Token": tokenB})
        gm2 = next((m for m in gpoll2.get("msgs", []) if m.get("seq") == gseq), None)
        assert gm2 and gm2.get("kind") == "recalled" and "media_id" not in gm2, f"A19 收回後: {gpoll2}"
        # 群組貼圖（A12 分享包）＋表情（X-Account-Token）
        code, gpk = hit("/v1/accounts/stickers/packs", {"title": "群組貼圖", "stickers": [
            {"id": "g1", "label": "好", "png_base64": t._b64(t._fake_png(512, 512, b"g"))}]},
            {"X-Account-Token": tokenA})
        assert code == 200, f"A19 貼圖包建立: {code} {gpk}"
        gpid = gpk["pack_id"]
        code, _ = hit(f"/v1/accounts/stickers/packs/{gpid}/share", {"shared": True}, {"X-Account-Token": tokenA})
        assert code == 200
        time.sleep(1.1)
        code, gs = hit(f"/v1/talk/groups/{gid_fam}/msg", {"kind": "sticker", "pack": gpid, "sticker": "g1",
                                                           "client": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
                       {"X-Account-Token": tokenA})
        assert code == 200 and gs.get("seq"), f"A19 群組貼圖: {code} {gs}"
        sgseq = gs["seq"]
        code, grc = hit(f"/v1/talk/groups/{gid_fam}/react", {"seq": sgseq, "emoji": "❤️"},
                        {"X-Account-Token": tokenB})
        assert code == 200 and grc.get("reacts", {}).get(contactB) == "❤️", f"A19 群組 react: {code} {grc}"
        gpoll3 = hit(f"/v1/talk/groups/{gid_fam}?after=0", None, {"X-Account-Token": tokenB})[1]
        gsmsg = next((m for m in gpoll3.get("msgs", []) if m.get("seq") == sgseq), None)
        assert gsmsg and gsmsg.get("kind") == "sticker" and gsmsg.get("pack") == gpid and gsmsg.get("sticker") == "g1" \
            and gpoll3.get("reacts", {}).get(str(sgseq), {}).get(contactB) == "❤️", f"A19 群組貼圖/表情回讀: {gpoll3}"
        # A20／A21：Events API
        ev_at = int(time.time() * 1000) + 3 * 86400 * 1000
        code, e1 = hit(f"/v1/talk/groups/{gid_fam}/events", {
            "title": "象山爬山", "sample": "hiking", "at": ev_at, "invite_scope": "all",
            "place": {"name": "象山", "lat": 25.027, "lon": 121.576}, "capacity": 4, "fee": 100,
            "min_people": 2, "modules": ["carry", "meet"]}, {"X-Account-Token": tokenA})
        e1v = e1.get("event", {}) if code == 200 else {}
        assert code == 200 and e1v.get("id") and e1v.get("status") == "open" and e1v.get("sample") == "hiking" \
            and e1v.get("going") == 1 and e1v.get("host") == contactA and e1v.get("place", {}).get("name") == "象山" \
            and e1v.get("packing") == [] and e1v.get("gps_share") == {"active": False}, f"A20 建立活動: {code} {e1}"
        eid1 = e1v["id"]
        code, el = hit(f"/v1/talk/groups/{gid_fam}/events", None, {"X-Account-Token": tokenB})
        assert code == 200 and any(x.get("id") == eid1 and x.get("going") == 1 for x in el.get("events", [])), f"A20 活動列表: {code} {el}"
        code, ed_a = hit(f"/v1/talk/groups/{gid_fam}/events/{eid1}", None, {"X-Account-Token": tokenA})
        att = ed_a.get("event", {}).get("attendees", {}) if code == 200 else {}
        assert code == 200 and any(p.get("contact") == contactA for p in att.get("going", [])) \
            and any(p.get("contact") == contactB for p in att.get("not_replied", [])), f"A21 詳情(host): {code} {ed_a}"
        code, ed_b = hit(f"/v1/talk/groups/{gid_fam}/events/{eid1}", None, {"X-Account-Token": tokenB})
        attb = ed_b.get("event", {}).get("attendees", {}) if code == 200 else {}
        assert code == 200 and "not_replied" not in attb and attb.get("not_replied_count") == 1, f"A21 詳情(非 host): {code} {ed_b}"
        code, rsv = hit(f"/v1/talk/groups/{gid_fam}/events/{eid1}/rsvp", {"answer": "yes"},
                        {"X-Account-Token": tokenB})
        assert code == 200 and rsv.get("event", {}).get("going") == 2, f"A20 rsvp: {code} {rsv}"
        code, patched = hit(f"/v1/talk/groups/{gid_fam}/events/{eid1}", {"title": "象山爬山（改）", "fee": 150},
                            {"X-Account-Token": tokenA}, method="PATCH")
        assert code == 200 and patched.get("event", {}).get("title") == "象山爬山（改）" \
            and patched["event"].get("fee") == 150, f"A20 PATCH: {code} {patched}"
        code, _ = hit(f"/v1/talk/groups/{gid_fam}/events/{eid1}", {"title": "B 偷改"},
                      {"X-Account-Token": tokenB}, method="PATCH")
        assert code == 403, f"A20 非主辦 PATCH 應 403: {code}"
        code, dup = hit(f"/v1/talk/groups/{gid_fam}/events/{eid1}/duplicate", {"at": ev_at + 86400000},
                        {"X-Account-Token": tokenA})
        assert code == 200 and dup.get("event", {}).get("id") != eid1 and dup["event"].get("status") == "open" \
            and dup["event"].get("going") == 1, f"A20 duplicate: {code} {dup}"
        eid2 = dup["event"]["id"]
        code, _ = hit(f"/v1/talk/groups/{gid_fam}/events/{eid2}/cancel", {"reason": ""},
                      {"X-Account-Token": tokenA})
        assert code == 400, f"A20 cancel 空原因應 400: {code}"
        code, cnc = hit(f"/v1/talk/groups/{gid_fam}/events/{eid2}/cancel", {"reason": "下雨改期", "scope": "this"},
                        {"X-Account-Token": tokenA})
        assert code == 200 and cnc.get("event", {}).get("status") == "cancelled", f"A20 cancel: {code} {cnc}"
        code, arc = hit(f"/v1/talk/groups/{gid_fam}/events/{eid2}/archive", {}, {"X-Account-Token": tokenA})
        assert code == 200 and arc.get("event", {}).get("status") == "archived" \
            and isinstance(arc["event"].get("archived_at"), int), f"A20 archive: {code} {arc}"
        code, resch = hit(f"/v1/talk/groups/{gid_fam}/events/{eid1}/reschedule", {"at": ev_at + 3600000},
                          {"X-Account-Token": tokenA})
        assert code == 200 and resch.get("event", {}).get("at") == ev_at + 3600000, f"A20 reschedule: {code} {resch}"
        # 定期活動自動產生下一場；草稿
        code, rec = hit(f"/v1/talk/groups/{gid_fam}/events", {"title": "每週跑步", "sample": "cycling",
                                                               "at": ev_at + 2 * 86400000, "invite_scope": "all",
                                                               "recurrence": {"freq": "weekly", "weekday": 1}},
                        {"X-Account-Token": tokenA})
        assert code == 200 and rec.get("event", {}).get("series_id") \
            and rec["event"].get("next_event_id"), f"A20 recurrence: {code} {rec}"
        code, el2 = hit(f"/v1/talk/groups/{gid_fam}/events", None, {"X-Account-Token": tokenA})
        assert sum(1 for x in el2.get("events", []) if x.get("series_id") == rec["event"]["series_id"]) == 2, f"A20 下一場: {el2}"
        code, dr = hit(f"/v1/talk/groups/{gid_fam}/events", {"title": "草稿活動", "invite_scope": "all", "publish": False},
                       {"X-Account-Token": tokenA})
        assert code == 200 and dr.get("event", {}).get("status") == "draft", f"A20 草稿: {code} {dr}"
        code, gs2 = hit("/v1/accounts/dm/react", {"peer": contactA, "seq": vmsg["seq"], "emoji": "nope"},
                        {"X-Account-Token": tokenB})
        assert code == 400, f"A15 不支援表情應 400: {code}"

        # ---- 4o) A22：kind 收斂 friend/activity（不可改）、整團封存唯讀、封存團 new_team 再發起 ----
        code, badk = hit("/v1/talk/groups", {"name": "舊家庭群", "members": [contactB], "kind": "family"},
                         {"X-Account-Token": tokenA})
        assert code == 400, f"A22 舊 kind family 應 400: {code} {badk}"
        code, badset = hit(f"/v1/talk/groups/{gid_fam}/settings", {"kind": "activity"},
                           {"X-Account-Token": tokenA})
        assert code == 400, f"A22 kind 不可改: {code} {badset}"
        # 整團封存
        code, g22 = hit("/v1/talk/groups", {"name": "A22活動團", "members": [contactB], "kind": "activity"},
                        {"X-Account-Token": tokenA})
        assert code == 200, f"A22 建活動團: {code} {g22}"
        g22id = g22["id"]
        code, _ = hit("/v1/talk/groups/join", {"code": g22id}, {"X-Account-Token": tokenB})
        assert code == 200
        ev22_at = int(time.time() * 1000) + 5 * 86400 * 1000
        code, ev22 = hit(f"/v1/talk/groups/{g22id}/events", {"title": "封存前活動", "sample": "dinner",
                                                              "at": ev22_at, "invite_scope": "all"},
                         {"X-Account-Token": tokenA})
        assert code == 200, f"A22 建活動: {code} {ev22}"
        ev22id = ev22["event"]["id"]
        code, _ = hit(f"/v1/talk/groups/{g22id}/events/{ev22id}/rsvp", {"answer": "yes"},
                      {"X-Account-Token": tokenB})
        assert code == 200
        code, arch_no = hit(f"/v1/talk/groups/{g22id}/archive", {}, {"X-Account-Token": tokenB})
        assert code == 403, f"A22 非 owner 封存應 403: {code} {arch_no}"
        code, arch = hit(f"/v1/talk/groups/{g22id}/archive", {}, {"X-Account-Token": tokenA})
        assert code == 200 and arch.get("archived") is True and isinstance(arch.get("archived_at"), int), \
            f"A22 封存: {code} {arch}"
        code, evl = hit(f"/v1/talk/groups/{g22id}/events", None, {"X-Account-Token": tokenB})
        e0 = next((x for x in evl.get("events", []) if x.get("id") == ev22id), None)
        assert code == 200 and e0 and e0.get("status") == "archived" and isinstance(e0.get("archived_at"), int), \
            f"A22 封存時活動 archived: {code} {evl}"
        # 封存後唯讀：訊息／RSVP／媒體上傳／改設定 → 409
        code, _ = hit(f"/v1/talk/groups/{g22id}/msg", {"kind": "text", "text": "hi",
                                                        "client": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"},
                      {"X-Account-Token": tokenA})
        assert code == 409, f"A22 封存後訊息應 409: {code}"
        code, _ = hit(f"/v1/talk/groups/{g22id}/events/{ev22id}/rsvp", {"answer": "no"},
                      {"X-Account-Token": tokenB})
        assert code == 409, f"A22 封存後 RSVP 應 409: {code}"
        code, _ = hit(f"/v1/talk/groups/{g22id}/media", {"kind": "photo", "mime": "image/jpeg",
                                                          "bytes_base64": t._b64(mjpg)},
                      {"X-Account-Token": tokenA})
        assert code == 409, f"A22 封存後媒體上傳應 409: {code}"
        code, _ = hit(f"/v1/talk/groups/{g22id}/settings", {"can_host": "admin"}, {"X-Account-Token": tokenA})
        assert code == 409, f"A22 封存後改設定應 409: {code}"
        code, ed22 = hit(f"/v1/talk/groups/{g22id}/events/{ev22id}", None, {"X-Account-Token": tokenB})
        assert code == 200 and ed22.get("event", {}).get("status") == "archived", f"A22 封存後詳情仍可讀: {code} {ed22}"
        code, gl = hit("/v1/talk/groups", None, {"X-Account-Token": tokenB})
        g22b = next((x for x in gl.get("groups", []) if x.get("id") == g22id), None)
        assert code == 200 and g22b and g22b.get("archived") is True, f"A22 列表仍含封存團: {code} {gl}"
        code, unarch = hit(f"/v1/talk/groups/{g22id}/unarchive", {}, {"X-Account-Token": tokenA})
        assert code == 200 and unarch.get("archived") is False and unarch.get("archived_at") is None, \
            f"A22 解封: {code} {unarch}"
        code, _ = hit(f"/v1/talk/groups/{g22id}/archive", {}, {"X-Account-Token": tokenA})
        assert code == 200
        # 封存團「再發起一次」＝新活動團（原成員自動加入、原團保持封存）
        code, g22c = hit("/v1/talk/groups", {"name": "A22舊團", "members": [contactB], "kind": "activity"},
                         {"X-Account-Token": tokenA})
        g22cid = g22c["id"]
        hit("/v1/talk/groups/join", {"code": g22cid}, {"X-Account-Token": tokenB})
        ev22b_at = int(time.time() * 1000) + 6 * 86400000 * 1000
        code, ev22c = hit(f"/v1/talk/groups/{g22cid}/events", {
            "title": "舊團活動", "sample": "hiking", "at": ev22b_at, "invite_scope": "all",
            "place": {"name": "象山", "lat": 25.027, "lon": 121.576}, "capacity": 4, "fee": 120,
            "modules": ["carry"]}, {"X-Account-Token": tokenA})
        ev22cid = ev22c["event"]["id"]
        code, _ = hit(f"/v1/talk/groups/{g22cid}/archive", {}, {"X-Account-Token": tokenA})
        assert code == 200
        new_at = int(time.time() * 1000) + 10 * 86400000 * 1000
        code, nth = hit(f"/v1/talk/groups/{g22cid}/events/{ev22cid}/duplicate",
                        {"new_team": True, "at": new_at, "name": "新團隊"}, {"X-Account-Token": tokenA})
        assert code == 200 and nth.get("group", {}).get("kind") == "activity" \
            and nth["group"].get("archived") is False and nth["group"].get("id") != g22cid \
            and len(nth["group"].get("members", [])) == 2 and nth["group"].get("archived_at") is None, \
            f"A22 new_team 新團: {code} {nth}"
        new_gid = nth["group"]["id"]
        assert nth.get("event", {}).get("title") == "舊團活動" and nth["event"].get("at") == new_at \
            and nth["event"].get("status") == "open" and nth["event"].get("place", {}).get("name") == "象山" \
            and nth["event"].get("fee") == 120 and nth["event"].get("modules") == ["carry"], f"A22 new_team 活動: {nth}"
        code, orig = hit("/v1/talk/groups", None, {"X-Account-Token": tokenB})
        orig_g = next((x for x in orig.get("groups", []) if x.get("id") == g22cid), None)
        assert orig_g and orig_g.get("archived") is True, f"A22 原團保持封存: {orig}"
        code, nlist = hit(f"/v1/talk/groups/{new_gid}/events", None, {"X-Account-Token": tokenB})
        assert code == 200 and any(x.get("id") == nth["event"]["id"] for x in nlist.get("events", [])), \
            f"A22 新團成員讀 events: {code} {nlist}"

        # ---- 4p) A23：活動投票（建立／改票／截止／刪除／封存 409／時間投票） ----
        code, g23 = hit("/v1/talk/groups", {"name": "A23投票團", "members": [contactB], "kind": "activity"},
                        {"X-Account-Token": tokenA})
        assert code == 200, f"A23 建團: {code} {g23}"
        g23id = g23["id"]
        hit("/v1/talk/groups/join", {"code": g23id}, {"X-Account-Token": tokenB})
        ev23_at = int(time.time() * 1000) + 8 * 86400000 * 1000
        code, ev23 = hit(f"/v1/talk/groups/{g23id}/events", {"title": "投票活動", "sample": "dinner",
                                                              "at": ev23_at, "invite_scope": "all"},
                         {"X-Account-Token": tokenA})
        assert code == 200, f"A23 建活動: {code} {ev23}"
        ev23id = ev23["event"]["id"]
        pp = f"/v1/talk/groups/{g23id}/events/{ev23id}/polls"
        code, _ = hit(pp, {"question": "誰投票", "options": ["A", "B"]}, {"X-Account-Token": tokenB})
        assert code == 403, f"A23 非主辦人建投票應 403: {code}"
        for bad in ({"question": "", "options": ["A", "B"]},
                    {"question": "x" * 81, "options": ["A", "B"]},
                    {"question": "Q", "options": ["只有一"]},
                    {"question": "Q", "options": ["A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K"]},
                    {"question": "Q", "options": ["A", "A "]},
                    {"question": "Q", "options": ["A", "x" * 41]},
                    {"question": "Q", "options": ["A", "B"], "kind": "bad"}):
            code, _ = hit(pp, bad, {"X-Account-Token": tokenA})
            assert code == 400, f"A23 壞投票應 400: {bad} -> {code}"
        code, p23 = hit(pp, {"question": "哪天聚餐", "options": ["週五", "週六", "週日"]},
                        {"X-Account-Token": tokenA})
        assert code == 200, f"A23 建投票: {code} {p23}"
        poll = p23.get("poll", {})
        pid = poll.get("id")
        oids = [x["id"] for x in poll.get("options", [])]
        assert len(oids) == 3 and poll.get("question") == "哪天聚餐" and poll.get("my_vote") is None \
            and poll.get("closed") is False and isinstance(poll.get("created_at"), int) \
            and all(x.get("votes") == 0 for x in poll["options"]), f"A23 投票形狀: {poll}"
        code, det = hit(f"/v1/talk/groups/{g23id}/events/{ev23id}", None, {"X-Account-Token": tokenB})
        assert code == 200 and det["event"]["polls"][0]["my_vote"] is None, f"A23 B 看到詳情: {det}"
        code, v1 = hit(f"{pp}/{pid}/vote", {"option_id": oids[0]}, {"X-Account-Token": tokenB})
        assert code == 200 and v1["poll"]["my_vote"] == oids[0] and [x["votes"] for x in v1["poll"]["options"]] == [1, 0, 0], \
            f"A23 B 投第一項: {code} {v1}"
        # 改票只算最後一票
        code, v2 = hit(f"{pp}/{pid}/vote", {"option_id": oids[1]}, {"X-Account-Token": tokenB})
        assert code == 200 and v2["poll"]["my_vote"] == oids[1] and [x["votes"] for x in v2["poll"]["options"]] == [0, 1, 0], \
            f"A23 B 改票: {code} {v2}"
        code, va = hit(f"{pp}/{pid}/vote", {"option_id": oids[1]}, {"X-Account-Token": tokenA})
        assert code == 200 and [x["votes"] for x in va["poll"]["options"]] == [0, 2, 0], f"A23 A 投票: {code} {va}"
        code, db = hit(f"/v1/talk/groups/{g23id}/events/{ev23id}", None, {"X-Account-Token": tokenB})
        pb = db["event"]["polls"][0]
        assert pb.get("my_vote") == oids[1] and [x["votes"] for x in pb["options"]] == [0, 2, 0], f"A23 B 詳情 votes/my_vote: {pb}"
        code, _ = hit(f"{pp}/{pid}/vote", {"option_id": "nope"}, {"X-Account-Token": tokenB})
        assert code == 400, f"A23 壞選項應 400: {code}"
        code, nf = hit(f"{pp}/nope/vote", {"option_id": oids[0]}, {"X-Account-Token": tokenB})
        assert code == 404 and nf.get("error") == "找不到這個投票", f"A23 找不到投票: {code} {nf}"
        # 時間投票（kind:time）
        code, pt = hit(pp, {"question": "選時間", "kind": "time",
                            "options": [{"text": "12/27 18:30", "at": ev23_at},
                                        {"text": "12/28 19:00", "at": ev23_at + 86400000}]},
                       {"X-Account-Token": tokenA})
        assert code == 200 and pt["poll"]["kind"] == "time" and pt["poll"]["options"][0].get("at") == ev23_at, \
            f"A23 時間投票: {code} {pt}"
        # 截止：非主辦人 403、主辦人 ok、截止後投票 409
        code, _ = hit(f"{pp}/{pid}/close", {}, {"X-Account-Token": tokenB})
        assert code == 403, f"A23 非主辦人截止應 403: {code}"
        code, cl = hit(f"{pp}/{pid}/close", {}, {"X-Account-Token": tokenA})
        assert code == 200 and cl["poll"]["closed"] is True, f"A23 截止: {code} {cl}"
        code, cv = hit(f"{pp}/{pid}/vote", {"option_id": oids[2]}, {"X-Account-Token": tokenB})
        assert code == 409 and cv.get("error") == "投票已截止", f"A23 截止後投票應 409: {code} {cv}"
        # 刪除：非主辦人 403、主辦人 ok；封存團 409
        code, _ = hit(f"{pp}/{pid}", None, {"X-Account-Token": tokenB}, method="DELETE")
        assert code == 403, f"A23 非主辦人刪除應 403: {code}"
        code, dl = hit(f"{pp}/{pid}", None, {"X-Account-Token": tokenA}, method="DELETE")
        assert code == 200 and dl.get("ok") is True, f"A23 刪除: {code} {dl}"
        code, det2 = hit(f"/v1/talk/groups/{g23id}/events/{ev23id}", None, {"X-Account-Token": tokenA})
        assert len(det2["event"]["polls"]) == 1, f"A23 刪除後 polls: {det2['event']['polls']}"
        code, _ = hit(f"/v1/talk/groups/{g22id}/events/{ev22id}/polls", {"question": "Q", "options": ["A", "B"]},
                      {"X-Account-Token": tokenA})
        assert code == 409, f"A23 封存團建投票應 409: {code}"

        # ---- 4q) A23.5：活動費用繳費／照片打卡（A19 媒體）／GPS 共享 ----
        base23 = f"/v1/talk/groups/{g23id}/events/{ev23id}"
        code, pfee = hit(f"{base23}", {"fee": 200}, {"X-Account-Token": tokenA}, method="PATCH")
        assert code == 200 and pfee["event"].get("fee") == 200, f"A23.5 設費用: {code} {pfee}"
        code, pay1 = hit(f"{base23}/fee/pay", {"amount": 200}, {"X-Account-Token": tokenA})
        assert code == 200 and pay1.get("fee_paid") == 200 and pay1["event"].get("my_fee_paid") == 200 \
            and len(pay1["event"].get("fee_payers", [])) == 1, f"A23.5 A 繳費: {code} {pay1}"
        code, pay2 = hit(f"{base23}/fee/pay", {}, {"X-Account-Token": tokenB})
        assert code == 200 and pay2.get("fee_paid") == 400 and pay2["event"].get("my_fee_paid") == 200, \
            f"A23.5 B 預設金額繳費: {code} {pay2}"
        code, pay3 = hit(f"{base23}/fee/pay", {"amount": 150}, {"X-Account-Token": tokenA})
        assert code == 200 and pay3.get("fee_paid") == 350, f"A23.5 A 改繳費只算一次: {code} {pay3}"
        code, _ = hit(f"{base23}/fee/pay", {"amount": -1}, {"X-Account-Token": tokenA})
        assert code == 400, f"A23.5 壞金額應 400: {code}"
        code, pdet = hit(f"{base23}", None, {"X-Account-Token": tokenB})
        assert pdet["event"].get("fee_paid") == 350 and pdet["event"].get("my_fee_paid") == 200 \
            and len(pdet["event"].get("fee_payers", [])) == 2, f"A23.5 詳情費用: {pdet['event']}"
        code, _ = hit(f"/v1/talk/groups/{g22id}/events/{ev22id}/fee/pay", {"amount": 1}, {"X-Account-Token": tokenA})
        assert code == 409, f"A23.5 封存團繳費應 409: {code}"
        # 照片打卡
        code, gup2 = hit(f"/v1/talk/groups/{g23id}/media", {"kind": "photo", "mime": "image/jpeg", "name": "chk.jpg",
                                                             "bytes_base64": t._b64(mjpg)},
                         {"X-Account-Token": tokenA})
        assert code == 200 and gup2.get("media_id"), f"A23.5 上傳打卡照: {code} {gup2}"
        chk_mid = gup2["media_id"]
        code, ph1 = hit(f"{base23}/photos", {"media_id": chk_mid, "caption": "合照"}, {"X-Account-Token": tokenA})
        assert code == 200 and ph1["photo"].get("media_id") == chk_mid and ph1["photo"].get("by") \
            and isinstance(ph1["photo"].get("at"), int) and ph1["photo"].get("caption") == "合照" \
            and len(ph1["event"].get("photos", [])) == 1, f"A23.5 照片打卡: {code} {ph1}"
        code, ph2 = hit(f"{base23}/photos", {"media_id": chk_mid}, {"X-Account-Token": tokenA})
        assert code == 200 and ph2["photo"].get("id") == ph1["photo"].get("id") \
            and len(ph2["event"].get("photos", [])) == 1, f"A23.5 同媒體不重複: {code} {ph2}"
        code, _ = hit(f"{base23}/photos", {"media_id": chk_mid}, {"X-Account-Token": tokenB})
        assert code == 403, f"A23.5 不能拿別人的媒體打卡應 403: {code}"
        code, _ = hit(f"{base23}/photos", {"media_id": "00000000-0000-0000-0000-000000000000"},
                      {"X-Account-Token": tokenA})
        assert code == 404, f"A23.5 找不到媒體應 404: {code}"
        code, _ = hit(f"/v1/talk/groups/{g22id}/events/{ev22id}/photos", {"media_id": chk_mid},
                      {"X-Account-Token": tokenA})
        assert code == 409, f"A23.5 封存團打卡應 409: {code}"
        # GPS 共享
        until23 = int(time.time() * 1000) + 3600000
        code, gps1 = hit(f"{base23}/gps_share", {"active": True, "until": until23}, {"X-Account-Token": tokenB})
        assert code == 200 and gps1["gps_share"].get("active") is True \
            and gps1["gps_share"].get("until") == until23 and gps1["gps_share"].get("by") == contactB \
            and gps1["event"].get("gps_share", {}).get("active") is True, f"A23.5 GPS 開始共享: {code} {gps1}"
        code, gdet = hit(f"{base23}", None, {"X-Account-Token": tokenA})
        assert gdet["event"].get("gps_share", {}).get("active") is True, f"A23.5 GPS 別人看到: {gdet['event']}"
        code, gps2 = hit(f"{base23}/gps_share", {"active": True, "until": 1}, {"X-Account-Token": tokenB})
        assert code == 400, f"A23.5 bad until 應 400: {code}"
        code, gps3 = hit(f"{base23}/gps_share", {"active": "yes"}, {"X-Account-Token": tokenB})
        assert code == 400, f"A23.5 bad active 應 400: {code}"
        code, gps4 = hit(f"{base23}/gps_share", {"active": False}, {"X-Account-Token": tokenB})
        assert code == 200 and gps4["gps_share"].get("active") is False \
            and gps4["event"].get("gps_share", {}).get("active") is False, f"A23.5 GPS 停止共享: {code} {gps4}"
        code, _ = hit(f"/v1/talk/groups/{g22id}/events/{ev22id}/gps_share", {"active": True},
                      {"X-Account-Token": tokenA})
        assert code == 409, f"A23.5 封存團 GPS 應 409: {code}"

        # ---- 4r) A24：活動深度專頁（badminton／dinner／care／cycling／hiking／golf／family safety） ----
        def mk_ev(sample, title):
            code, r = hit(f"/v1/talk/groups/{g23id}/events", {
                "title": title, "sample": sample, "at": int(time.time() * 1000) + 9 * 86400000 * 1000,
                "invite_scope": "all"}, {"X-Account-Token": tokenA})
            assert code == 200, f"A24 建 {sample} 活動: {code} {r}"
            return r["event"]["id"]
        # custom 無深度頁
        ev_custom = mk_ev("custom", "自訂活動")
        code, dcur = hit(f"/v1/talk/groups/{g23id}/events/{ev_custom}/deep", None, {"X-Account-Token": tokenA})
        assert code == 200 and dcur["deep"].get("schema") == 1 and "badminton" not in dcur["deep"], f"A24 custom deep: {dcur}"
        code, _ = hit(f"/v1/talk/groups/{g23id}/events/{ev_custom}/deep/badminton/setup", {}, {"X-Account-Token": tokenA})
        assert code == 400, f"A24 custom 寫入應 400: {code}"
        # 1) badminton
        ev_bad = mk_ev("badminton", "羽球夜")
        db0 = f"/v1/talk/groups/{g23id}/events/{ev_bad}/deep"
        code, bd = hit(db0, None, {"X-Account-Token": tokenB})
        assert code == 200 and bd["deep"]["badminton"].get("target") == 21 \
            and bd["deep"]["badminton"].get("doubles") is True and bd["deep"]["badminton"].get("matches") == [], f"A24 羽球預設: {bd}"
        code, _ = hit(f"{db0}/badminton/setup", {"target": 5}, {"X-Account-Token": tokenB})
        assert code == 403, f"A24 非主辦 setup 應 403: {code}"
        code, _ = hit(f"{db0}/badminton/setup", {"target": 5, "best_of": 3, "court": "3 號場", "doubles": True},
                      {"X-Account-Token": tokenA})
        assert code == 200, f"A24 羽球 setup: {code}"
        code, nx = hit(f"{db0}/badminton/next", {"sides": {"a": [contactA], "b": [contactB]}, "resting": []},
                       {"X-Account-Token": tokenA})
        assert code == 200 and len(nx["deep"]["matches"]) == 1, f"A24 羽球 next: {nx}"
        bm_id = nx["deep"]["matches"][0]["id"]
        code, s1 = hit(f"{db0}/badminton/score", {"match_id": bm_id, "side": "a", "points": 5},
                       {"X-Account-Token": tokenA})
        assert code == 200 and s1["deep"]["matches"][0]["ends"] == [{"a": 5, "b": 0}], f"A24 羽球第一局: {s1}"
        code, s2 = hit(f"{db0}/badminton/score", {"match_id": bm_id, "side": "b", "points": 5},
                       {"X-Account-Token": tokenB})
        assert code == 200 and s2["deep"]["matches"][0]["game"] == 3, f"A24 羽球第二局: {s2}"
        code, s3 = hit(f"{db0}/badminton/score", {"match_id": bm_id, "side": "a", "points": 5},
                       {"X-Account-Token": tokenA})
        bdeep = s3["deep"]
        ro = {r["contact"]: r for r in bdeep["roster"]}
        assert code == 200 and bdeep["matches"][0]["done"] is True and bdeep.get("needs_rotation") is True \
            and bdeep.get("next_round") is None and ro[contactA]["wins"] == 1 and ro[contactA]["points"] == 10 \
            and ro[contactB]["points"] == 5, f"A24 羽球完賽/roster: {s3}"
        code, _ = hit(f"{db0}/badminton/score", {"match_id": bm_id, "side": "a"}, {"X-Account-Token": tokenA})
        assert code == 400, f"A24 已結束比賽再計分應 400: {code}"
        code, nx2 = hit(f"{db0}/badminton/next", {"sides": {"a": [contactA], "b": [contactB]}, "resting": [contactB]},
                        {"X-Account-Token": tokenA})
        bm2 = nx2["deep"]["matches"][1]["id"]
        code, endr = hit(f"{db0}/badminton/end", {"match_id": bm2}, {"X-Account-Token": tokenA})
        assert code == 200 and endr["deep"]["matches"][1]["done"] is True, f"A24 羽球 end: {endr}"
        code, vf = hit(f"{db0}/badminton/venue_fee", {"amount": 300}, {"X-Account-Token": tokenA})
        assert code == 200 and vf["deep"]["venue_fee"] == 300, f"A24 羽球場地費: {vf}"
        code, _ = hit(f"{db0}/badminton/venue_fee", {"amount": -1}, {"X-Account-Token": tokenA})
        assert code == 400, f"A24 羽球負場地費應 400: {code}"
        # 2) dinner
        ev_din = mk_ev("dinner", "聚餐")
        dd0 = f"/v1/talk/groups/{g23id}/events/{ev_din}/deep"
        code, dd = hit(dd0, None, {"X-Account-Token": tokenA})
        din = dd["deep"]["dinner"]
        assert code == 200 and din["reservation"] is None and din["dietary"] == [] \
            and din["bill"]["currency"] == "TWD" and din["bill"]["total"] == 0 and din["checkins"] == [], f"A24 聚餐預設: {dd}"
        code, _ = hit(f"{dd0}/dinner/reservation", {"party_size": 2}, {"X-Account-Token": tokenB})
        assert code == 403, f"A24 非主辦 reservation 應 403: {code}"
        rsv_at, hu = int(time.time() * 1000) + 7200000, int(time.time() * 1000) + 3600000
        code, rv = hit(f"{dd0}/dinner/reservation", {"at": rsv_at, "party_size": 4, "place": "阿嬤家", "held_until": hu},
                       {"X-Account-Token": tokenA})
        r0 = rv["deep"]["reservation"]
        assert code == 200 and r0["at"] == rsv_at and r0["party_size"] == 4 and r0["place"] == "阿嬤家" \
            and r0["held_until"] == hu and r0["by"] == contactA, f"A24 聚餐訂位: {rv}"
        code, rvx = hit(f"{dd0}/dinner/reservation", {"at": 1}, {"X-Account-Token": tokenA})
        assert code == 200 and rvx["deep"]["reservation"]["at"] is None, f"A24 聚餐過期 at null: {rvx}"
        code, die = hit(f"{dd0}/dinner/dietary", {"tags": ["素食", "不吃牛"], "note": "少油"}, {"X-Account-Token": tokenB})
        de = die["deep"]["dietary"]
        assert code == 200 and len(de) == 1 and de[0]["contact"] == contactB and de[0]["tags"] == ["素食", "不吃牛"] \
            and de[0]["note"] == "少油", f"A24 聚餐飲食: {die}"
        code, dia = hit(f"{dd0}/dinner/dietary", {"tags": ["素食", "素食"], "note": ""}, {"X-Account-Token": tokenA})
        assert len(dia["deep"]["dietary"]) == 2 and dia["deep"]["dietary"][1]["tags"] == ["素食"], f"A24 聚餐飲食去重: {dia}"
        code, _ = hit(f"{dd0}/dinner/bill", {"items": [{"label": "x", "amount": 1}]}, {"X-Account-Token": tokenB})
        assert code == 403, f"A24 非主辦 bill 應 403: {code}"
        code, bil = hit(f"{dd0}/dinner/bill", {"items": [{"label": "餐", "amount": 1200}, {"label": "飲料", "amount": 200}]},
                        {"X-Account-Token": tokenA})
        bb = bil["deep"]["bill"]
        assert code == 200 and bb["total"] == 1400 and len(bb["items"]) == 2 and bb["currency"] == "TWD", f"A24 聚餐帳單: {bil}"
        code, pd1 = hit(f"{dd0}/dinner/paid", {"amount": 300}, {"X-Account-Token": tokenB})
        code, pd2 = hit(f"{dd0}/dinner/paid", {"amount": 350}, {"X-Account-Token": tokenB})
        payers = pd2["deep"]["bill"]["payers"]
        assert code == 200 and len(payers) == 1 and payers[0]["amount"] == 350 and payers[0]["contact"] == contactB, f"A24 聚餐繳費取代: {pd2}"
        code, pd3 = hit(f"{dd0}/dinner/paid", {"amount": 200}, {"X-Account-Token": tokenA})
        assert len(pd3["deep"]["bill"]["payers"]) == 2, f"A24 聚餐繳費兩人: {pd3}"
        # dinner checkin 用 B 的相片媒體
        code, gup3 = hit(f"/v1/talk/groups/{g23id}/media", {"kind": "photo", "mime": "image/jpeg", "name": "meal.jpg",
                                                             "bytes_base64": t._b64(mjpg)},
                         {"X-Account-Token": tokenB})
        meal_mid = gup3["media_id"]
        code, dch = hit(f"{dd0}/dinner/checkin", {"media_id": meal_mid, "caption": "好吃"}, {"X-Account-Token": tokenB})
        assert code == 200 and len(dch["deep"]["checkins"]) == 1 \
            and dch["deep"]["checkins"][0]["media_id"] == meal_mid \
            and dch["deep"]["checkins"][0]["caption"] == "好吃", f"A24 聚餐打卡: {dch}"
        code, dch2 = hit(f"{dd0}/dinner/checkin", {"media_id": meal_mid}, {"X-Account-Token": tokenB})
        assert len(dch2["deep"]["checkins"]) == 1, f"A24 聚餐打卡不重複: {dch2}"
        code, _ = hit(f"{dd0}/dinner/checkin", {"media_id": meal_mid}, {"X-Account-Token": tokenA})
        assert code == 403, f"A24 聚餐打卡拿別人媒體應 403: {code}"
        # 3) care
        ev_care = mk_ev("care", "回診")
        dc0 = f"/v1/talk/groups/{g23id}/events/{ev_care}/deep"
        code, cq = hit(f"{dc0}/care/queue", {"current": 28, "my_number": 35, "eta_min": 14,
                                              "clinic": "診所", "doctor": "王醫師"}, {"X-Account-Token": tokenA})
        c0 = cq["deep"]
        assert code == 200 and c0["clinic"] == "診所" and c0["doctor"] == "王醫師" \
            and c0["queue"]["current"] == 28 and c0["queue"]["my_number"] == 35 and c0["queue"]["updated_by"] == contactA, f"A24 care queue: {cq}"
        code, cq2 = hit(f"{dc0}/care/queue", {"current": 30}, {"X-Account-Token": tokenB})
        assert cq2["deep"]["queue"]["current"] == 30 and cq2["deep"]["queue"]["my_number"] == 35, f"A24 care queue 局部更新: {cq2}"
        code, med = hit(f"{dc0}/care/meds", {"name": "降血壓藥", "dose": "1 顆", "times": ["早", "晚"], "note": "飯後"},
                        {"X-Account-Token": tokenA})
        med_id = med["deep"]["meds"][0]["id"]
        assert code == 200 and len(med["deep"]["meds"]) == 1, f"A24 care meds: {med}"
        code, tk = hit(f"{dc0}/care/meds/taken", {"id": med_id}, {"X-Account-Token": tokenB})
        assert code == 200 and isinstance(tk["deep"]["meds"][0].get("taken_at"), int), f"A24 care 吃藥: {tk}"
        code, tr = hit(f"{dc0}/care/meds/taken", {"id": "nope"}, {"X-Account-Token": tokenB})
        assert code == 404, f"A24 care 找不到藥應 404: {code}"
        code, od = hit(f"{dc0}/care/orders", {"text": "多喝水"}, {"X-Account-Token": tokenB})
        assert code == 200 and len(od["deep"]["orders"]) == 1 and od["deep"]["orders"][0]["by"] == contactB, f"A24 care orders: {od}"
        code, du = hit(f"{dc0}/care/duties", {"contact": contactB, "role": "陪診", "note": "下午"},
                       {"X-Account-Token": tokenA})
        assert code == 200 and len(du["deep"]["duties"]) == 1 and "name" in du["deep"]["duties"][0], f"A24 care duties: {du}"
        code, rm = hit(f"{dc0}/care/reminders", {"at": int(time.time() * 1000) + 3600000, "text": "回診提醒"},
                       {"X-Account-Token": tokenB})
        assert code == 200 and len(rm["deep"]["reminders"]) == 1, f"A24 care reminders: {rm}"
        # 4) cycling / hiking
        ev_cyc = mk_ev("cycling", "騎車")
        dcy0 = f"/v1/talk/groups/{g23id}/events/{ev_cyc}/deep"
        code, cr1 = hit(f"{dcy0}/cycling/report", {"speed_kmh": 20.5, "distance_km": 10.2, "heart_rate": 120,
                                                    "cadence": 80, "power": 150, "lat": 25.0, "lon": 121.5},
                        {"X-Account-Token": tokenA})
        ss = cr1["deep"]["sessions"]
        assert code == 200 and len(ss) == 1 and ss[0]["contact"] == contactA and ss[0]["active"] is True \
            and ss[0]["distance_km"] == 10.2 and ss[0]["heart_rate"] == 120, f"A24 cycling report: {cr1}"
        hit(f"{dcy0}/cycling/report", {"distance_km": 5}, {"X-Account-Token": tokenB})
        code, cf = hit(f"{dcy0}/cycling/finish", {}, {"X-Account-Token": tokenA})
        assert code == 200 and cf["deep"]["finish"][0]["contact"] == contactA \
            and cf["deep"]["finish"][0]["summary"]["distance_km"] == 10.2, f"A24 cycling finish: {cf}"
        code, _ = hit(f"{dcy0}/cycling/finish", {}, {"X-Account-Token": tokenA})
        assert code == 404, f"A24 cycling 已結束再 finish 應 404: {code}"
        code, _ = hit(f"{dcy0}/cycling/report", {"contact": contactA, "heart_rate": 130}, {"X-Account-Token": tokenB})
        assert code == 403, f"A24 cycling 幫別人補應 403: {code}"
        code, crh = hit(f"{dcy0}/cycling/report", {"contact": contactB, "heart_rate": 130}, {"X-Account-Token": tokenA})
        sb = next(x for x in crh["deep"]["sessions"] if x["contact"] == contactB)
        assert code == 200 and sb["heart_rate"] == 130, f"A24 cycling 主辦幫補: {crh}"
        ev_hik = mk_ev("hiking", "爬山")
        dhk0 = f"/v1/talk/groups/{g23id}/events/{ev_hik}/deep"
        code, hr = hit(f"{dhk0}/hiking/report", {"climb_m": 500, "elevation_m": 1000, "summit_pct": 50},
                       {"X-Account-Token": tokenB})
        assert code == 200 and hr["deep"]["sessions"][0]["climb_m"] == 500, f"A24 hiking report: {hr}"
        code, hf = hit(f"{dhk0}/hiking/finish", {}, {"X-Account-Token": tokenB})
        assert code == 200 and len(hf["deep"]["finish"]) == 1, f"A24 hiking finish: {hf}"
        # 5) golf
        ev_golf = mk_ev("golf", "高爾夫")
        dg0 = f"/v1/talk/groups/{g23id}/events/{ev_golf}/deep"
        code, _ = hit(f"{dg0}/golf/setup", {"teams": [{"id": "A", "name": "A 組"}],
                                            "players": [{"contact": contactA, "group": "A"}]},
                      {"X-Account-Token": tokenB})
        assert code == 403, f"A24 golf 非主辦 setup 應 403: {code}"
        code, _ = hit(f"{dg0}/golf/setup", {"teams": [{"id": "A", "name": "A 組"}],
                                            "players": [{"contact": contactA, "group": "Z"}]},
                      {"X-Account-Token": tokenA})
        assert code == 400, f"A24 golf 壞組別應 400: {code}"
        code, gs = hit(f"{dg0}/golf/setup", {"teams": [{"id": "A", "name": "A 組", "tee_time": "08:00", "hole": 1}],
                                              "players": [{"contact": contactA, "group": "A"},
                                                          {"contact": contactB, "group": "A"}]},
                       {"X-Account-Token": tokenA})
        gf = gs["deep"]
        assert code == 200 and len(gf["teams"]) == 1 and len(gf["players"]) == 2 \
            and isinstance(gf.get("started_at"), int), f"A24 golf setup: {gs}"
        code, st1 = hit(f"{dg0}/golf/stroke", {"hole": 1, "strokes": 5}, {"X-Account-Token": tokenA})
        pA = next(x for x in st1["deep"]["players"] if x["contact"] == contactA)
        assert code == 200 and pA["strokes"]["1"] == 5, f"A24 golf stroke: {st1}"
        code, nh = hit(f"{dg0}/golf/next_hole", {"team": "A"}, {"X-Account-Token": tokenA})
        assert code == 200 and nh["deep"]["teams"][0]["hole"] == 2, f"A24 golf next_hole: {nh}"
        code, _ = hit(f"{dg0}/golf/next_hole", {"team": "Z"}, {"X-Account-Token": tokenA})
        assert code == 404, f"A24 golf 找不到組應 404: {code}"
        code, gfe = hit(f"{dg0}/golf/finish", {}, {"X-Account-Token": tokenA})
        assert code == 200 and isinstance(gfe["deep"].get("ended_at"), int), f"A24 golf finish: {gfe}"
        # 6) family safety（群組常駐；用好友群 gid_fam）
        code, sf = hit(f"/v1/talk/groups/{gid_fam}/deep/safety", None, {"X-Account-Token": tokenA})
        saf = sf["safety"]
        assert code == 200 and len(saf["week"]) == 7 and all(x.endswith(" 次") for x in saf["week"]) \
            and saf["next_appointments"] == [] \
            and all(x["state"] == "unknown" for x in saf["statuses"]) and len(saf["statuses"]) == 2, f"A24 safety 預設: {sf}"
        code, sr = hit(f"/v1/talk/groups/{gid_fam}/deep/safety/report", {"state": "ok", "message": "平安"},
                       {"X-Account-Token": tokenB})
        sb2 = next(x for x in sr["safety"]["statuses"] if x["contact"] == contactB)
        assert code == 200 and sb2["state"] == "ok" and sb2.get("message") == "平安" \
            and sr["safety"]["week"][-1].endswith(" 1 次"), f"A24 safety report: {sr}"
        code, sra = hit(f"/v1/talk/groups/{gid_fam}/deep/safety/report", {"state": "help"},
                        {"X-Account-Token": tokenA})
        assert code == 200 and next(x for x in sra["safety"]["statuses"] if x["contact"] == contactA)["state"] == "help", f"A24 safety help: {sra}"
        code, _ = hit(f"/v1/talk/groups/{gid_fam}/deep/safety/report", {"state": "bad"}, {"X-Account-Token": tokenA})
        assert code == 400, f"A24 safety 壞 state 應 400: {code}"
        code, _ = hit(f"/v1/talk/groups/{g22id}/deep/safety/report", {"state": "ok"}, {"X-Account-Token": tokenA})
        assert code == 409, f"A24 safety 封存團回報應 409: {code}"
        code, safa = hit(f"/v1/talk/groups/{g22id}/deep/safety", None, {"X-Account-Token": tokenB})
        assert code == 200 and len(safa["safety"]["week"]) == 7, f"A24 safety 封存團可讀: {code} {safa}"

        # ---- 4s) A25：好友 QR／連結 token、聯絡人雜湊、常用活動 prefs、/invite 落地頁 ----
        code, ft1 = hit("/v1/accounts/friend-tokens", {"kind": "link"}, {"X-Account-Token": tokenA})
        assert code == 200 and ft1.get("token") and ft1["url"] == f"https://chat.bluemagpie.app/invite/{ft1['token']}" \
            and isinstance(ft1.get("expires_at"), int) and ft1["expires_at"] > int(time.time() * 1000) + 6 * 86400000, \
            f"A25 建 link token: {code} {ft1}"
        link1 = ft1["token"]
        code, ft2 = hit("/v1/accounts/friend-tokens", {"kind": "link"}, {"X-Account-Token": tokenA})
        assert code == 200 and ft2["token"] != link1, f"A25 重新產生 link: {code} {ft2}"
        link2 = ft2["token"]
        code, prev_old = hit(f"/v1/accounts/friend-tokens/{link1}", None, {})
        assert code == 200 and prev_old.get("status") == "expired" and prev_old.get("kind") == "link" \
            and prev_old.get("contact") == contactA, f"A25 舊 link 失效: {code} {prev_old}"
        code, prev_link = hit(f"/v1/accounts/friend-tokens/{link2}", None, {})
        assert code == 200 and prev_link.get("status") == "ok" and prev_link.get("contact") == contactA, \
            f"A25 link 預覽: {code} {prev_link}"
        code, prev_self = hit(f"/v1/accounts/friend-tokens/{link2}", None, {"X-Account-Token": tokenA})
        assert code == 200 and prev_self.get("status") == "used" and prev_self.get("contact") == contactA, \
            f"A25 自己預覽 used: {code} {prev_self}"
        code, ftbad = hit("/v1/accounts/friend-tokens", {"kind": "bad"}, {"X-Account-Token": tokenA})
        assert code == 400, f"A25 壞 kind 應 400: {code} {ftbad}"
        code, _ = hit("/v1/accounts/friend-tokens", {"kind": "qr"})
        assert code == 401, f"A25 建 token 無憑證應 401: {code}"
        code, ftq = hit("/v1/accounts/friend-tokens", {"kind": "qr"}, {"X-Account-Token": tokenA})
        qr1 = ftq["token"]
        assert code == 200 and isinstance(ftq.get("expires_at"), int) \
            and ftq["expires_at"] < int(time.time() * 1000) + 11 * 60 * 1000, f"A25 建 qr token: {ftq}"
        code, prev_qr = hit(f"/v1/accounts/friend-tokens/{qr1}", None, {"X-Account-Token": tokenE2})
        assert code == 200 and prev_qr.get("status") == "ok" and prev_qr.get("kind") == "qr", f"A25 qr 預覽: {prev_qr}"
        code, pz = hit("/v1/accounts/friend-tokens/pause", {"paused": True}, {"X-Account-Token": tokenA})
        assert code == 200 and pz.get("paused") is True, f"A25 暫停 QR: {code} {pz}"
        code, prev_p = hit(f"/v1/accounts/friend-tokens/{qr1}", None, {"X-Account-Token": tokenE2})
        assert prev_p.get("status") == "paused", f"A25 暫停後 qr preview paused: {prev_p}"
        code, prev_lk = hit(f"/v1/accounts/friend-tokens/{link2}", None, {})
        assert prev_lk.get("status") == "ok", f"A25 暫停不影響 link: {prev_lk}"
        code, ax_p = hit(f"/v1/accounts/friend-tokens/{qr1}/accept", {}, {"X-Account-Token": tokenE2})
        assert code == 403 and ax_p.get("error") == "對方已暫停讓人加好友", f"A25 暫停接受應 403: {code} {ax_p}"
        code, _ = hit("/v1/accounts/friend-tokens/pause", {"paused": "yes"}, {"X-Account-Token": tokenA})
        assert code == 400, f"A25 壞 paused 應 400: {code}"
        code, _ = hit("/v1/accounts/friend-tokens/pause", {"paused": False}, {"X-Account-Token": tokenA})
        assert code == 200
        code, ax_self = hit(f"/v1/accounts/friend-tokens/{qr1}/accept", {}, {"X-Account-Token": tokenA})
        assert code == 409 and ax_self.get("error") == "不能加自己為好友", f"A25 自己接受應 409: {code} {ax_self}"
        code, ax_ok = hit(f"/v1/accounts/friend-tokens/{qr1}/accept", {}, {"X-Account-Token": tokenE2})
        assert code == 200 and ax_ok.get("friends") == [contactA] and ax_ok.get("contact") == contactA, \
            f"A25 接受 QR 成好友: {code} {ax_ok}"
        code, fr_e = hit("/v1/accounts/friends", None, {"X-Account-Token": tokenE2})
        assert code == 200 and contactA in fr_e.get("friends", []), f"A25 E2 好友含 A: {fr_e}"
        code, ax_again = hit(f"/v1/accounts/friend-tokens/{qr1}/accept", {}, {"X-Account-Token": tokenE2})
        assert code == 409 and ax_again.get("error") == "你們已經是好友了", f"A25 已是好友應 409: {code} {ax_again}"
        code, ax_nf = hit("/v1/accounts/friend-tokens/nope/accept", {}, {"X-Account-Token": tokenE2})
        assert code == 404, f"A25 找不到 token 應 404: {code}"
        # 撤銷全部
        code, rv = hit("/v1/accounts/friend-tokens", None, {"X-Account-Token": tokenA}, method="DELETE")
        assert code == 200 and rv.get("ok") is True, f"A25 撤銷全部: {code} {rv}"
        code, prev_rv = hit(f"/v1/accounts/friend-tokens/{qr1}", None, {})
        assert prev_rv.get("status") == "expired", f"A25 撤銷後 expired: {prev_rv}"
        # 聯絡人雜湊比對
        import hashlib as _hl
        hh = _hl.sha256("+886912345678".encode()).hexdigest()
        code, cm = hit("/v1/accounts/contacts/match", {"hashes": [hh, hh.upper()]}, {"X-Account-Token": tokenA})
        assert code == 200 and cm.get("matches") == [], f"A25 聯絡人比對: {code} {cm}"
        code, _ = hit("/v1/accounts/contacts/match", {"hashes": ["xyz"]}, {"X-Account-Token": tokenA})
        assert code == 400 and _.get("error") == "電話雜湊不對", f"A25 壞雜湊應 400: {code} {_}"
        code, _ = hit("/v1/accounts/contacts/match", {"hashes": ["ab" * 8] * 1001}, {"X-Account-Token": tokenA})
        assert code == 400, f"A25 超過 1000 應 400: {code}"
        code, _ = hit("/v1/accounts/contacts/match", {"hashes": []})
        assert code == 401, f"A25 比對無憑證應 401: {code}"
        # prefs
        code, pf0 = hit("/v1/accounts/prefs", None, {"X-Account-Token": tokenA})
        assert code == 200 and pf0["prefs"] == {"favorites": [], "updated_at": None, "has_favorites": False}, \
            f"A25 prefs 初始: {code} {pf0}"
        code, pf1 = hit("/v1/accounts/prefs", {"favorites": ["ride", "hiking", "ball", "golf"]},
                        {"X-Account-Token": tokenA}, method="PUT")
        assert code == 200 and pf1["prefs"]["favorites"] == ["ride", "hiking", "ball", "golf"] \
            and pf1["prefs"].get("has_favorites") is True and isinstance(pf1["prefs"].get("updated_at"), int), \
            f"A25 prefs PUT: {code} {pf1}"
        code, pf2 = hit("/v1/accounts/prefs", {"favorites": ["ride", "ride", "care"]},
                        {"X-Account-Token": tokenA}, method="PUT")
        assert code == 200 and pf2["prefs"]["favorites"] == ["ride", "care"], f"A25 prefs 去重: {pf2}"
        code, pf3 = hit("/v1/accounts/prefs", None, {"X-Account-Token": tokenA})
        assert code == 200 and pf3["prefs"]["favorites"] == ["ride", "care"], f"A25 prefs GET: {pf3}"
        code, _ = hit("/v1/accounts/prefs", {"favorites": ["ride", "hiking", "ball", "golf", "dinner"]},
                      {"X-Account-Token": tokenA}, method="PUT")
        assert code == 400 and _.get("error") == "常用活動最多 4 個", f"A25 超過 4 個應 400: {code} {_}"
        code, _ = hit("/v1/accounts/prefs", {"favorites": ["swim"]},
                      {"X-Account-Token": tokenA}, method="PUT")
        assert code == 400 and _.get("error") == "不認識的活動", f"A25 未知活動應 400: {code} {_}"
        code, _ = hit("/v1/accounts/prefs", {"favorites": "ride"},
                      {"X-Account-Token": tokenA}, method="PUT")
        assert code == 400, f"A25 非陣列應 400: {code}"
        # /invite 落地頁（公開）
        code, fq2 = hit("/v1/accounts/friend-tokens", {"kind": "link"}, {"X-Account-Token": tokenA})
        lk3 = fq2["token"]
        code, page, ctype = hit_raw(f"/invite/{lk3}")
        assert code == 200 and "text/html" in ctype and "大D" in page.decode("utf-8") \
            and "邀請你加入大D" in page.decode("utf-8"), f"A25 落地頁: {code} {ctype}"
        code, page2, _ = hit_raw("/invite/nope")
        assert code == 200 and "邀請連結無效" in page2.decode("utf-8"), f"A25 無效落地頁: {code}"

        # ---- 4t) A26：帳號模式通話（calls／presence／answer／decline／hangup／cancel／signal／signals／ICE／push） ----
        contactE2 = regE["contact"]
        code, ice = hit("/v1/accounts/calls/ice", None, {"X-Account-Token": tokenA})
        assert code == 200 and isinstance(ice.get("ice_servers"), list) and isinstance(ice.get("ttl_sec"), int) \
            and any("stun:chat.bluemagpie.app:3478" in s.get("urls", []) for s in ice["ice_servers"]), \
            f"A26 ICE 應有 STUN: {code} {ice}"
        code, _ = hit("/v1/accounts/calls/ice", None, {})
        assert code == 401, f"A26 ICE 無憑證應 401: {code}"
        # 一對一：撥打／來電長輪詢／接聽／掛斷
        code, c1 = hit("/v1/accounts/calls", {"to": contactB, "video": True}, {"X-Account-Token": tokenA})
        assert code == 200 and c1["call"]["kind"] == "dm" and c1["call"]["to"] == contactB \
            and c1["call"]["from"] == contactA and c1["call"]["video"] is True \
            and c1["call"]["state"] == "ringing" and c1["call"]["expires_at"] - c1["call"]["created_at"] == 60000, \
            f"A26 撥打 DM: {code} {c1}"
        call1 = c1["call"]["id"]
        mems = {m["contact"]: m["state"] for m in c1["call"]["members"]}
        assert mems == {contactA: "joined", contactB: "ringing"}, f"A26 DM members: {mems}"
        code, pr_b = hit("/v1/accounts/calls/presence", {"wait": 1, "live": []}, {"X-Account-Token": tokenB})
        assert code == 200 and any(c["id"] == call1 and c["state"] == "ringing" for c in pr_b.get("calls", [])), \
            f"A26 B presence 響鈴: {code} {pr_b}"
        code, pr_a = hit("/v1/accounts/calls/presence", {"wait": 0, "live": [call1]}, {"X-Account-Token": tokenA})
        assert code == 200 and any(c["id"] == call1 for c in pr_a.get("calls", [])), f"A26 A presence live: {code} {pr_a}"
        code, pr_none = hit("/v1/accounts/calls/presence", {"wait": 0, "live": []}, {"X-Account-Token": tokenA})
        assert code == 200 and pr_none.get("calls") == [], f"A26 A 無來電: {code} {pr_none}"
        code, get1 = hit(f"/v1/accounts/calls/{call1}", None, {"X-Account-Token": tokenB})
        assert code == 200 and get1["call"]["id"] == call1 and get1["call"]["room"], f"A26 GET call: {code} {get1}"
        code, _ = hit(f"/v1/accounts/calls/{call1}", None, {"X-Account-Token": tokenB}, method="GET")
        assert code == 200
        code, get403 = hit(f"/v1/accounts/calls/{call1}", None, {"X-Account-Token": contactE2 and tokenE2})
        assert code == 403 and get403.get("error") == "你不在這通電話裡", f"A26 非成員 GET 應 403: {code} {get403}"
        code, _ = hit("/v1/accounts/calls/nope", None, {"X-Account-Token": tokenA})
        assert code == 404, f"A26 找不到通話應 404: {code}"
        # 不認識的人／非好友不能打
        code, badcall = hit("/v1/accounts/calls", {"to": contactE2}, {"X-Account-Token": tokenB})
        assert code == 403 and badcall.get("error") == "只能打給自己的好友", f"A26 非好友撥打應 403: {code} {badcall}"
        code, _ = hit("/v1/accounts/calls", {"to": contactA}, {"X-Account-Token": tokenA})
        assert code == 400, f"A26 打給自己應 400: {code}"
        code, _ = hit("/v1/accounts/calls", {"to": contactB, "gid": g23id}, {"X-Account-Token": tokenA})
        assert code == 400, f"A26 to/gid 同時給應 400: {code}"
        # signaling（接聽前 offer）
        code, sg1 = hit(f"/v1/accounts/calls/{call1}/signal",
                        {"to": contactB, "signal": {"type": "offer", "sdp": "v=0\r\no=- 1 1 IN IP4 127.0.0.1"}},
                        {"X-Account-Token": tokenA})
        assert code == 200 and sg1.get("ok") is True and isinstance(sg1.get("seq"), int), f"A26 signal offer: {code} {sg1}"
        code, sl_b = hit(f"/v1/accounts/calls/{call1}/signals", {"after": 0, "wait": 0},
                         {"X-Account-Token": tokenB})
        assert code == 200 and len(sl_b.get("signals", [])) == 1 \
            and sl_b["signals"][0]["from"] == contactA \
            and sl_b["signals"][0]["signal"]["type"] == "offer", f"A26 B signals: {code} {sl_b}"
        code, sl_a = hit(f"/v1/accounts/calls/{call1}/signals", {"after": 0, "wait": 0},
                         {"X-Account-Token": tokenA})
        assert code == 200 and sl_a.get("signals") == [], f"A26 自己的訊號不回給自己: {sl_a}"
        seq0 = sg1["seq"]
        code, ptt1 = hit(f"/v1/accounts/calls/{call1}/signal",
                         {"to": contactB, "signal": {"type": "ptt", "state": "start"}},
                         {"X-Account-Token": tokenA})
        assert code == 200 and ptt1.get("ok") is True, f"A27 ptt start: {code} {ptt1}"
        code, pttl = hit(f"/v1/accounts/calls/{call1}/signals", {"after": seq0, "wait": 0},
                         {"X-Account-Token": tokenB})
        assert any(x["signal"].get("type") == "ptt" and x["signal"].get("state") == "start"
                   for x in pttl.get("signals", [])), f"A27 B 收到 ptt: {pttl}"
        code, pttbad = hit(f"/v1/accounts/calls/{call1}/signal",
                           {"to": contactB, "signal": {"type": "ptt", "state": "hold"}},
                           {"X-Account-Token": tokenA})
        assert code == 400 and pttbad.get("error") == "訊號格式不對", f"A27 ptt 壞 state 應 400: {code} {pttbad}"
        code, rct = hit(f"/v1/accounts/calls/{call1}/signal",
                        {"to": contactB, "signal": {"type": "reaction", "id": "heart"}},
                        {"X-Account-Token": tokenA})
        assert code == 200 and rct.get("ok") is True, f"A28 reaction: {code} {rct}"
        code, rctl = hit(f"/v1/accounts/calls/{call1}/signals", {"after": 0, "wait": 0},
                         {"X-Account-Token": tokenB})
        assert any(x["signal"].get("type") == "reaction" and x["signal"].get("id") == "heart"
                   for x in rctl.get("signals", [])), f"A28 B 收到 reaction: {rctl}"
        code, rctbad = hit(f"/v1/accounts/calls/{call1}/signal",
                           {"to": contactB, "signal": {"type": "reaction", "id": "bogus"}},
                           {"X-Account-Token": tokenA})
        assert code == 400 and rctbad.get("error") == "訊號格式不對", f"A28 壞 reaction 應 400: {code} {rctbad}"
        code, rctmiss = hit(f"/v1/accounts/calls/{call1}/signal",
                            {"to": contactB, "signal": {"type": "reaction"}},
                            {"X-Account-Token": tokenA})
        assert code == 400, f"A28 缺 reaction id 應 400: {code}"
        # A29 board 訊號（show／image 分片／mark／clear／end）
        code, bd1 = hit(f"/v1/accounts/calls/{call1}/signal",
                        {"to": contactB, "signal": {"type": "board", "op": "show", "board": "bd1",
                                                     "page": "p1", "i": 0, "n": 1}},
                        {"X-Account-Token": tokenA})
        assert code == 200 and bd1.get("ok") is True, f"A29 board show: {code} {bd1}"
        code, bd2 = hit(f"/v1/accounts/calls/{call1}/signal",
                        {"to": contactB, "signal": {"type": "board", "op": "image", "board": "bd1",
                                                     "page": "p1", "i": 0, "n": 1, "d": "QUJD" * 1000}},
                        {"X-Account-Token": tokenA})
        assert code == 200, f"A29 board image 4000 字: {code} {bd2}"
        code, bd3 = hit(f"/v1/accounts/calls/{call1}/signal",
                        {"to": contactB, "signal": {"type": "board", "op": "mark", "board": "bd1",
                                                     "page": "p1", "x": 0.1, "y": 0.2, "u": 0.3, "v": 0.4}},
                        {"X-Account-Token": tokenA})
        assert code == 200, f"A29 board mark: {code} {bd3}"
        code, bdl = hit(f"/v1/accounts/calls/{call1}/signals", {"after": 0, "wait": 0},
                        {"X-Account-Token": tokenB})
        btypes = [(x["signal"].get("type"), x["signal"].get("op")) for x in bdl.get("signals", [])]
        assert ("board", "image") in btypes and ("board", "mark") in btypes, f"A29 B 收到 board 訊號: {btypes}"
        code, bdbad = hit(f"/v1/accounts/calls/{call1}/signal",
                          {"to": contactB, "signal": {"type": "board", "op": "nope", "board": "bd1"}},
                          {"X-Account-Token": tokenA})
        assert code == 400 and bdbad.get("error") == "訊號格式不對", f"A29 壞 board op 應 400: {code} {bdbad}"
        code, bdbig = hit(f"/v1/accounts/calls/{call1}/signal",
                          {"to": contactB, "signal": {"type": "board", "op": "image", "board": "bd1", "d": "x" * 70000}},
                          {"X-Account-Token": tokenA})
        assert code == 400, f"A29 超大 image 分片應 400: {code}"
        code, bdbd = hit(f"/v1/accounts/calls/{call1}/signal",
                         {"to": contactB, "signal": {"type": "board", "op": "show", "board": ""}},
                         {"X-Account-Token": tokenA})
        assert code == 400, f"A29 缺 board id 應 400: {code}"
        code, sg_bad = hit(f"/v1/accounts/calls/{call1}/signal",
                           {"to": contactB, "signal": {"type": "nope"}}, {"X-Account-Token": tokenA})
        assert code == 400 and sg_bad.get("error") == "訊號格式不對", f"A26 壞 signal 應 400: {code} {sg_bad}"
        code, sg_big = hit(f"/v1/accounts/calls/{call1}/signal",
                           {"to": contactB, "signal": {"type": "offer", "sdp": "x" * 65537}},
                           {"X-Account-Token": tokenA})
        assert code == 400, f"A26 sdp 太大應 400: {code}"
        code, sg_nm = hit(f"/v1/accounts/calls/{call1}/signal",
                          {"to": contactE2, "signal": {"type": "bye"}}, {"X-Account-Token": tokenA})
        assert code == 400, f"A26 signal 非成員應 400: {code}"
        code, sg_self = hit(f"/v1/accounts/calls/{call1}/signal",
                            {"to": contactA, "signal": {"type": "bye"}}, {"X-Account-Token": tokenA})
        assert code == 400, f"A26 signal 自己應 400: {code}"
        # 接聽 → active
        code, ans = hit(f"/v1/accounts/calls/{call1}/answer", {}, {"X-Account-Token": tokenB})
        assert code == 200 and ans["call"]["state"] == "active" \
            and {m["contact"]: m["state"] for m in ans["call"]["members"]}[contactB] == "joined", \
            f"A26 B 接聽: {code} {ans}"
        code, ans_again = hit(f"/v1/accounts/calls/{call1}/answer", {}, {"X-Account-Token": tokenB})
        assert code == 409, f"A26 重複接聽應 409: {code} {ans_again}"
        # 掛斷 → ended；再接聽 409
        code, hg = hit(f"/v1/accounts/calls/{call1}/hangup", {}, {"X-Account-Token": tokenA})
        assert code == 200 and hg["call"]["state"] == "ended", f"A26 A 掛斷: {code} {hg}"
        code, ans_ended = hit(f"/v1/accounts/calls/{call1}/answer", {}, {"X-Account-Token": tokenB})
        assert code == 409, f"A26 結束後接聽應 409: {code}"
        # decline
        code, c2 = hit("/v1/accounts/calls", {"to": contactB}, {"X-Account-Token": tokenA})
        call2 = c2["call"]["id"]
        code, _ = hit(f"/v1/accounts/calls/{call2}/decline", {}, {"X-Account-Token": tokenA})
        assert code == 409, f"A26 撥打者 decline 應 409: {code}"
        code, dec = hit(f"/v1/accounts/calls/{call2}/decline", {}, {"X-Account-Token": tokenB})
        assert code == 200 and dec["call"]["state"] == "declined", f"A26 B 拒接: {code} {dec}"
        # cancel（呼叫者響鈴中取消）
        code, c3 = hit("/v1/accounts/calls", {"to": contactB}, {"X-Account-Token": tokenA})
        call3 = c3["call"]["id"]
        code, _ = hit(f"/v1/accounts/calls/{call3}/cancel", {}, {"X-Account-Token": tokenB})
        assert code == 403 and _.get("error") == "只有撥打者可以取消", f"A26 非撥打者取消應 403: {code} {_}"
        code, can = hit(f"/v1/accounts/calls/{call3}/cancel", {}, {"X-Account-Token": tokenA})
        assert code == 200 and can["call"]["state"] == "cancelled", f"A26 取消: {code} {can}"
        # 群組通話（g23 A+B）：接通／caption 廣播／逐一離開
        code, gc = hit("/v1/accounts/calls", {"gid": g23id, "video": False}, {"X-Account-Token": tokenA})
        assert code == 200 and gc["call"]["kind"] == "group" and gc["call"]["gid"] == g23id \
            and len(gc["call"]["members"]) == 2, f"A26 群組撥打: {code} {gc}"
        gcall = gc["call"]["id"]
        code, gb = hit(f"/v1/accounts/calls/{gcall}/answer", {}, {"X-Account-Token": tokenB})
        assert code == 200 and gb["call"]["state"] == "active", f"A26 群組接聽: {code} {gb}"
        code, cap = hit(f"/v1/accounts/calls/{gcall}/signal",
                        {"to": "*", "signal": {"type": "caption", "text": "你好", "lang": "zh"}},
                        {"X-Account-Token": tokenA})
        assert code == 200 and cap.get("ok") is True, f"A26 caption 廣播: {code} {cap}"
        code, gsl_b = hit(f"/v1/accounts/calls/{gcall}/signals", {"after": 0, "wait": 0},
                          {"X-Account-Token": tokenB})
        assert any(x["signal"]["type"] == "caption" and x["signal"]["text"] == "你好" for x in gsl_b.get("signals", [])), \
            f"A26 群組 caption 收到: {gsl_b}"
        code, gsl_a = hit(f"/v1/accounts/calls/{gcall}/signals", {"after": 0, "wait": 0},
                          {"X-Account-Token": tokenA})
        assert not any(x["from"] == contactA for x in gsl_a.get("signals", [])), f"A26 廣播不回給自己: {gsl_a}"
        code, ptg = hit(f"/v1/accounts/calls/{gcall}/signal",
                        {"to": "*", "signal": {"type": "ptt", "state": "start"}},
                        {"X-Account-Token": tokenA})
        assert code == 200 and ptg.get("ok") is True, f"A27 群組 ptt 廣播: {code} {ptg}"
        code, gp = hit(f"/v1/accounts/calls/{gcall}/signals", {"after": 0, "wait": 0},
                       {"X-Account-Token": tokenB})
        assert any(x["signal"].get("type") == "ptt" and x["signal"].get("state") == "start"
                   for x in gp.get("signals", [])), f"A27 群組 B 收到 ptt: {gp}"
        code, grct = hit(f"/v1/accounts/calls/{gcall}/signal",
                         {"to": "*", "signal": {"type": "reaction", "id": "got_it"}},
                         {"X-Account-Token": tokenA})
        assert code == 200 and grct.get("ok") is True, f"A28 群組 reaction 廣播: {code} {grct}"
        code, gp2 = hit(f"/v1/accounts/calls/{gcall}/signals", {"after": 0, "wait": 0},
                        {"X-Account-Token": tokenB})
        assert any(x["signal"].get("type") == "reaction" and x["signal"].get("id") == "got_it"
                   for x in gp2.get("signals", [])), f"A28 群組 B 收到 reaction: {gp2}"
        code, gb_hg = hit(f"/v1/accounts/calls/{gcall}/hangup", {}, {"X-Account-Token": tokenB})
        assert code == 200 and gb_hg["call"]["state"] == "active", f"A26 群組一人離開仍 active: {code} {gb_hg}"
        code, ga_hg = hit(f"/v1/accounts/calls/{gcall}/hangup", {}, {"X-Account-Token": tokenA})
        assert code == 200 and ga_hg["call"]["state"] == "ended", f"A26 群組最後一人離開 ended: {code} {ga_hg}"
        # 群組 3 人：第二人接聽（修正）→ active、全部 joined
        code, g26 = hit("/v1/talk/groups", {"name": "A26通話團", "members": [contactB, contactE2],
                                             "kind": "activity"}, {"X-Account-Token": tokenA})
        assert code == 200, f"A26 建 3 人團: {code} {g26}"
        g26id = g26["id"]
        code, _ = hit("/v1/talk/groups/join", {"code": g26id}, {"X-Account-Token": tokenB})
        assert code == 200, f"A26 B 加入 3 人團: {code}"
        code, _ = hit("/v1/talk/groups/join", {"code": g26id}, {"X-Account-Token": tokenE2})
        assert code == 200, f"A26 E2 加入 3 人團: {code}"
        code, c3g = hit("/v1/accounts/calls", {"gid": g26id}, {"X-Account-Token": tokenA})
        assert code == 200 and len(c3g["call"]["members"]) == 3, f"A26 3 人團撥打: {code} {c3g}"
        c3gid = c3g["call"]["id"]
        code, a_b = hit(f"/v1/accounts/calls/{c3gid}/answer", {}, {"X-Account-Token": tokenB})
        assert code == 200 and a_b["call"]["state"] == "active", f"A26 第二人 B 接聽: {code} {a_b}"
        code, a_e = hit(f"/v1/accounts/calls/{c3gid}/answer", {}, {"X-Account-Token": tokenE2})
        assert code == 200 and a_e["call"]["state"] == "active" \
            and all(m["state"] == "joined" for m in a_e["call"]["members"]), \
            f"A26 第三人 E2 接聽: {code} {a_e}"
        for tk in (tokenB, tokenE2, tokenA):
            hit(f"/v1/accounts/calls/{c3gid}/hangup", {}, {"X-Account-Token": tk})
        # 帳號推播 token 登記／取消（不測實際送）
        code, pu = hit("/v1/accounts/push", {"platform": "fcm", "token": "fake-fcm-token-e2e",
                                              "env": "sandbox", "call": True, "video": False},
                       {"X-Account-Token": tokenB})
        assert code == 200 and pu.get("ok") is True, f"A26 push 登記: {code} {pu}"
        code, pub = hit("/v1/accounts/push", {"platform": "bad", "token": "x"}, {"X-Account-Token": tokenB})
        assert code == 400 and pub.get("error") == "不認得的推播平台", f"A26 push 壞平台應 400: {code} {pub}"
        code, pu0 = hit("/v1/accounts/push", {"platform": "fcm", "token": ""}, {"X-Account-Token": tokenB})
        assert code == 200 and pu0.get("ok") is True, f"A26 push 取消: {code} {pu0}"
        code, _ = hit("/v1/accounts/push", {"platform": "fcm", "token": "x"}, {})
        assert code == 401, f"A26 push 無憑證應 401: {code}"

        # ---- 4u) A27：鈴聲與提醒音設定跨裝置同步（sound-prefs） ----
        code, so0 = hit("/v1/accounts/sound-prefs", None, {"X-Account-Token": tokenA})
        s0 = so0["sounds"]
        assert code == 200 and s0.get("has_sounds") is False and s0.get("updated_at") is None \
            and s0.get("call") == "magpie" and s0.get("msg") == "chirp" \
            and s0.get("remind") == {"safety": "alarm", "meet": "horn", "care": "dingdong",
                                     "vote": "wood3", "suggest": "chime"} \
            and s0.get("targets") == {} and s0.get("labels") == {} and s0.get("own") == [] \
            and s0.get("vib") == "rhythm" and s0.get("night") is True and s0.get("fade") is True, \
            f"A27 sound-prefs 預設: {code} {so0}"
        code, _ = hit("/v1/accounts/sound-prefs", None, {})
        assert code == 401, f"A27 GET 無憑證應 401: {code}"
        full_sounds = {"call": "own1", "msg": "drop",
                       "remind": {"vote": "wood3", "safety": "alarm"},
                       "targets": {f"c:{contactB}": "morning", f"g:{g23id}": "own1"},
                       "labels": {f"c:{contactB}": "阿明"},
                       "vib": "strong", "night": False, "fade": False,
                       "own": [{"id": "own1", "name": "我的鈴聲"}]}
        code, so1 = hit("/v1/accounts/sound-prefs", {"sounds": full_sounds},
                        {"X-Account-Token": tokenA}, method="PUT")
        s1 = so1.get("sounds", {})
        assert code == 200 and s1.get("has_sounds") is True and isinstance(s1.get("updated_at"), int) \
            and s1.get("call") == "own1" and s1.get("msg") == "drop" \
            and s1.get("remind", {}).get("vote") == "wood3" and s1["remind"].get("meet") == "horn" \
            and s1.get("targets") == full_sounds["targets"] and s1.get("labels") == full_sounds["labels"] \
            and s1.get("own") == [{"id": "own1", "name": "我的鈴聲"}] \
            and s1.get("vib") == "strong" and s1.get("night") is False and s1.get("fade") is False, \
            f"A27 sound-prefs PUT: {code} {so1}"
        code, so2 = hit("/v1/accounts/sound-prefs", None, {"X-Account-Token": tokenA})
        assert code == 200 and so2["sounds"].get("call") == "own1" \
            and so2["sounds"].get("has_sounds") is True and so2["sounds"].get("targets") == full_sounds["targets"], \
            f"A27 sound-prefs GET 持久: {so2}"
        bad_sounds = [
            ({"remind": {"safety": "silent"}}, "平安異常不能設靜音"),
            ({"targets": {f"c:{contactB}": "nope"}}, "不認識的聲音"),
            ({"targets": {f"c:{contactB}": "ownX"}}, "不認識的聲音"),
            ({"call": "ownX"}, "不認識的聲音"),
            ({"call": "default"}, "不認識的聲音"),
            ({"msg": "magpie"}, "不認識的聲音"),
            ({"own": [{"id": f"own{i}", "name": f"n{i}"} for i in range(11)]}, "鈴聲設定不對"),
            ({"own": [{"id": "ownA", "name": ""}]}, "鈴聲設定不對"),
            ({"own": [{"id": "ownA", "name": "x" * 25}]}, "鈴聲設定不對"),
            ({"own": [{"id": "ownA", "name": "a"}, {"id": "ownA", "name": "b"}]}, "鈴聲設定不對"),
            ({"vib": "bad"}, "鈴聲設定不對"),
            ({"night": "yes"}, "鈴聲設定不對"),
            ({"targets": {"x:1": "morning"}}, "鈴聲設定不對"),
            ({"labels": {"x:1": "阿明"}}, "鈴聲設定不對"),
            ({"bogus": 1}, "鈴聲設定不對"),
            ({"remind": {"badkey": "alarm"}}, "鈴聲設定不對"),
        ]
        for extra, msg in bad_sounds:
            code, rr = hit("/v1/accounts/sound-prefs", {"sounds": extra},
                           {"X-Account-Token": tokenA}, method="PUT")
            assert code == 400 and rr.get("error") == msg, f"A27 壞設定 {extra} 應 400「{msg}」: {code} {rr}"
        code, _ = hit("/v1/accounts/sound-prefs", {"nope": {}}, {"X-Account-Token": tokenA}, method="PUT")
        assert code == 400, f"A27 缺 sounds 應 400: {code}"
        code, _ = hit("/v1/accounts/sound-prefs", {"sounds": {}}, {}, method="PUT")
        assert code == 401, f"A27 PUT 無憑證應 401: {code}"

        # ---- 4v) A31：解除好友／封鎖／退群／轉讓／解散 ----
        _, regF = register_via_ceremony(b"chat-e2e-A31F", source_ip="10.31.0.1")
        _, regG = register_via_ceremony(b"chat-e2e-A31G", source_ip="10.31.0.2")
        tokenC, contactC = regF["device_secret"], regF["contact"]
        tokenE, contactE = regG["device_secret"], regG["contact"]
        code, ftC = hit("/v1/accounts/friend-tokens", {"kind": "link"}, {"X-Account-Token": tokenC})
        assert code == 200 and ftC.get("token"), f"A31 C 建 friend token: {code} {ftC}"
        code, accCE = hit(f"/v1/accounts/friend-tokens/{ftC['token']}/accept", {},
                          {"X-Account-Token": tokenE})
        assert code == 200 and contactC in accCE.get("friends", []), f"A31 E 接受 C 好友: {code} {accCE}"
        code, frC = hit("/v1/accounts/friends", None, {"X-Account-Token": tokenC})
        code2, frE = hit("/v1/accounts/friends", None, {"X-Account-Token": tokenE})
        assert code == 200 and contactE in frC.get("friends", []) and contactC in frE.get("friends", []), \
            f"A31 好友建立: {frC} {frE}"
        # 解除好友（雙向消失、不通知；非好友 DM 403「不是好友」）
        code, rm = hit("/v1/accounts/friends/remove", {"peer": contactE, "delete_history": True},
                       {"X-Account-Token": tokenC})
        assert code == 200 and rm.get("ok") is True, f"A31 解除好友: {code} {rm}"
        code, frC = hit("/v1/accounts/friends", None, {"X-Account-Token": tokenC})
        code2, frE = hit("/v1/accounts/friends", None, {"X-Account-Token": tokenE})
        assert contactE not in frC.get("friends", []) and contactC not in frE.get("friends", []), \
            f"A31 解除好友雙向消失: {frC} {frE}"
        code, dmrm = hit("/v1/accounts/dm", {"peer": contactE, "kind": "text", "text": "hi",
                                             "client": "a" * 32}, {"X-Account-Token": tokenC})
        assert code == 403 and dmrm.get("error") == "不是好友", f"A31 非好友 DM 應 403 不是好友: {code} {dmrm}"
        # 封鎖／名單／解除封鎖（被封者無通知、不回「你被封鎖」）
        code, bl = hit("/v1/accounts/blocks", {"peer": contactE}, {"X-Account-Token": tokenC})
        assert code == 200 and bl.get("ok") is True, f"A31 封鎖: {code} {bl}"
        code, bll = hit("/v1/accounts/blocks", None, {"X-Account-Token": tokenC})
        assert code == 200 and any(b["contact"] == contactE and isinstance(b.get("at"), int)
                                   for b in bll.get("blocks", [])), f"A31 封鎖名單: {code} {bll}"
        code, bllE = hit("/v1/accounts/blocks", None, {"X-Account-Token": tokenE})
        assert code == 200 and bllE.get("blocks") == [], f"A31 被封者名單應空: {bllE}"
        code, dmb = hit("/v1/accounts/dm", {"peer": contactE, "kind": "text", "text": "hi",
                                            "client": "b" * 32}, {"X-Account-Token": tokenC})
        assert code == 403 and "封鎖" not in str(dmb.get("error", "")), f"A31 封鎖後 DM 應 403 不揭露: {code} {dmb}"
        code, invb = hit("/v1/accounts/invites/targeted", {"to": contactE}, {"X-Account-Token": tokenC})
        assert code == 404, f"A31 封鎖後邀請應 404: {code} {invb}"
        code, ub = hit(f"/v1/accounts/blocks/{contactE}", None, {"X-Account-Token": tokenC}, method="DELETE")
        assert code == 200 and ub.get("ok") is True, f"A31 解除封鎖: {code} {ub}"
        code, bll2 = hit("/v1/accounts/blocks", None, {"X-Account-Token": tokenC})
        assert code == 200 and bll2.get("blocks") == [], f"A31 解除封鎖後名單空: {bll2}"
        code, frC2 = hit("/v1/accounts/friends", None, {"X-Account-Token": tokenC})
        assert contactE not in frC2.get("friends", []), f"A31 解除封鎖不自動加回好友: {frC2}"
        # 群組：owner 不能直接退；轉讓；新 owner 解散；解散不可復原
        code, g31 = hit("/v1/talk/groups", {"name": "A31群", "members": [contactB], "kind": "friend"},
                        {"X-Account-Token": tokenA})
        assert code == 200, f"A31 建團: {code} {g31}"
        g31id = g31["id"]
        code, _ = hit("/v1/talk/groups/join", {"code": g31id}, {"X-Account-Token": tokenB})
        assert code == 200
        code, lvown = hit(f"/v1/talk/groups/{g31id}/leave", {"reason": "x"}, {"X-Account-Token": tokenA})
        assert code == 409 and lvown.get("error") == "owner_must_transfer_or_dissolve", \
            f"A31 owner leave 應 409: {code} {lvown}"
        code, trbad = hit(f"/v1/talk/groups/{g31id}/transfer", {"to": contactB}, {"X-Account-Token": tokenB})
        assert code == 403, f"A31 非 owner 轉讓應 403: {code} {trbad}"
        code, trmissing = hit(f"/v1/talk/groups/{g31id}/transfer", {"to": contactC}, {"X-Account-Token": tokenA})
        assert code == 400, f"A31 轉讓非成員應 400: {code} {trmissing}"
        code, tr = hit(f"/v1/talk/groups/{g31id}/transfer", {"to": contactB}, {"X-Account-Token": tokenA})
        assert code == 200 and tr.get("group", {}).get("owner") == contactB, f"A31 轉讓: {code} {tr}"
        code, gm = hit(f"/v1/talk/groups/{g31id}?after=0&wait=0", None, {"X-Account-Token": tokenB})
        assert any(m.get("kind") == "transfer" for m in gm.get("msgs", [])), f"A31 轉讓系統訊息: {gm.get('msgs')}"
        code, dsbad = hit(f"/v1/talk/groups/{g31id}/dissolve", {}, {"X-Account-Token": tokenA})
        assert code == 403, f"A31 非 owner 解散應 403: {code} {dsbad}"
        code, ds = hit(f"/v1/talk/groups/{g31id}/dissolve", {"reason": "測試"}, {"X-Account-Token": tokenB})
        assert code == 200 and ds.get("ok") is True, f"A31 解散: {code} {ds}"
        code, gl = hit("/v1/talk/groups", None, {"X-Account-Token": tokenB})
        gv = next((g for g in gl.get("groups", []) if g["id"] == g31id), None)
        assert gv and gv.get("dissolved") is True and gv.get("archived") is True \
            and isinstance(gv.get("dissolved_at"), int), f"A31 解散後清單 dissolved: {gv}"
        code, unarc = hit(f"/v1/talk/groups/{g31id}/unarchive", {}, {"X-Account-Token": tokenB})
        assert code == 409 and unarc.get("error") == "已解散，不能復原", f"A31 解散不可復原: {code} {unarc}"
        code, dsmsg = hit(f"/v1/talk/groups/{g31id}/msg", {"kind": "text", "text": "還在嗎",
                                                          "client": "c" * 32}, {"X-Account-Token": tokenB})
        assert code == 409 and dsmsg.get("error") == "已封存，只能查看", f"A31 解散後唯讀: {code} {dsmsg}"
        # 轉讓後原 owner 可以退出（一般成員）；退群後清單不再列、系統訊息 leave
        code, g31b = hit("/v1/talk/groups", {"name": "A31群二", "members": [contactB], "kind": "friend"},
                         {"X-Account-Token": tokenA})
        assert code == 200, f"A31 建團2: {code} {g31b}"
        g31bid = g31b["id"]
        code, _ = hit("/v1/talk/groups/join", {"code": g31bid}, {"X-Account-Token": tokenB})
        code, _ = hit(f"/v1/talk/groups/{g31bid}/transfer", {"to": contactB}, {"X-Account-Token": tokenA})
        assert code == 200
        code, lv = hit(f"/v1/talk/groups/{g31bid}/leave", {"reason": "先走", "delete_history": True},
                       {"X-Account-Token": tokenA})
        assert code == 200 and lv.get("ok") is True, f"A31 轉讓後 leave: {code} {lv}"
        code, gla = hit("/v1/talk/groups", None, {"X-Account-Token": tokenA})
        assert not any(g["id"] == g31bid for g in gla.get("groups", [])), f"A31 退群後清單不列: {gla}"
        code, gmb = hit(f"/v1/talk/groups/{g31bid}?after=0&wait=0", None, {"X-Account-Token": tokenB})
        lvm = [m for m in gmb.get("msgs", []) if m.get("kind") == "leave"]
        assert lvm and lvm[-1].get("who") == contactA and "whoName" in lvm[-1], f"A31 leave 系統訊息: {lvm}"

        # ---- 4w) A30：通話紀錄（自動寫入／查詢／回撥清除／未接提醒／timeline） ----
        code, _ = hit("/v1/accounts/call-log", None, {})
        assert code == 401, f"A30 call-log 無憑證應 401: {code}"
        # 已接視訊通話：A out／B in；PTT／字幕旗標
        code, ca30 = hit("/v1/accounts/calls", {"to": contactB, "video": True}, {"X-Account-Token": tokenA})
        assert code == 200, f"A30 撥打: {code} {ca30}"
        c30 = ca30["call"]["id"]
        code, _ = hit(f"/v1/accounts/calls/{c30}/answer", {}, {"X-Account-Token": tokenB})
        assert code == 200
        code, _ = hit(f"/v1/accounts/calls/{c30}/signal", {"to": contactB, "signal": {"type": "ptt", "state": "start"}},
                      {"X-Account-Token": tokenA})
        assert code == 200
        code, _ = hit(f"/v1/accounts/calls/{c30}/signal",
                      {"to": contactB, "signal": {"type": "caption", "text": "哈囉", "lang": "zh-TW"}},
                      {"X-Account-Token": tokenA})
        assert code == 200
        code, _ = hit(f"/v1/accounts/calls/{c30}/hangup", {}, {"X-Account-Token": tokenA})
        assert code == 200
        code, clA = hit("/v1/accounts/call-log", None, {"X-Account-Token": tokenA})
        assert code == 200, f"A30 call-log A: {code} {clA}"
        eA = next((e for e in clA.get("entries", []) if e["call_id"] == c30), None)
        assert eA and eA["dir"] == "out" and eA["kind"] == "video" and eA["peer"] == contactB \
            and eA["member_contact"] == contactA and eA["ptt"] is True and eA["translated"] is True \
            and eA["participants"] == 2 and isinstance(eA["dur_sec"], int) and isinstance(eA["ring_sec"], int) \
            and eA["returned"] is False and eA["reminded"] is False and isinstance(eA["at"], int), \
            f"A30 A 紀錄: {eA}"
        code, clB = hit("/v1/accounts/call-log", None, {"X-Account-Token": tokenB})
        eB = next((e for e in clB.get("entries", []) if e["call_id"] == c30), None)
        assert eB and eB["dir"] == "in" and eB["peer"] == contactA and eB["member_contact"] == contactB, \
            f"A30 B 紀錄: {eB}"
        # 未接（取消）：B missed、A out_missed；下一次撥出清除 B 的 returned
        code, cm = hit("/v1/accounts/calls", {"to": contactB}, {"X-Account-Token": tokenA})
        assert code == 200
        cmid = cm["call"]["id"]
        code, _ = hit(f"/v1/accounts/calls/{cmid}/cancel", {}, {"X-Account-Token": tokenA})
        assert code == 200
        code, clBm = hit("/v1/accounts/call-log?filter=missed", None, {"X-Account-Token": tokenB})
        em = next((e for e in clBm.get("entries", []) if e["call_id"] == cmid), None)
        assert code == 200 and em and em["dir"] == "missed" and em["returned"] is False \
            and clBm.get("missed_unreturned", 0) >= 1, f"A30 未接 B: {clBm}"
        code, clAm = hit("/v1/accounts/call-log?filter=missed", None, {"X-Account-Token": tokenA})
        eam = next((e for e in clAm.get("entries", []) if e["call_id"] == cmid), None)
        assert eam and eam["dir"] == "out_missed", f"A30 撥出未接 A: {eam}"
        code, cm2 = hit("/v1/accounts/calls", {"to": contactB}, {"X-Account-Token": tokenA})
        assert code == 200
        cm2id = cm2["call"]["id"]
        code, _ = hit(f"/v1/accounts/calls/{cm2id}/decline", {}, {"X-Account-Token": tokenB})
        assert code == 200
        code, clBm2 = hit("/v1/accounts/call-log?filter=missed", None, {"X-Account-Token": tokenB})
        em2 = next((e for e in clBm2.get("entries", []) if e["call_id"] == cmid), None)
        assert em2 and em2["returned"] is True, f"A30 回撥清除 returned: {em2}"
        code, cld = hit("/v1/accounts/call-log", None, {"X-Account-Token": tokenB})
        ed = next((e for e in cld.get("entries", []) if e["call_id"] == cm2id), None)
        assert ed and ed["dir"] == "declined", f"A30 拒接 B: {ed}"
        code, clAd = hit("/v1/accounts/call-log", None, {"X-Account-Token": tokenA})
        ead = next((e for e in clAd.get("entries", []) if e["call_id"] == cm2id), None)
        assert ead and ead["dir"] == "out_missed", f"A30 拒接 A: {ead}"
        # 單筆 reminded／returned
        code, rr = hit(f"/v1/accounts/call-log/{em['id']}/reminded", {}, {"X-Account-Token": tokenB})
        assert code == 200 and rr.get("ok") is True, f"A30 reminded: {code} {rr}"
        code, rr2 = hit(f"/v1/accounts/call-log/{em['id']}/returned", {"returned": False},
                        {"X-Account-Token": tokenB})
        assert code == 200, f"A30 returned 單筆: {code} {rr2}"
        code, clBm3 = hit("/v1/accounts/call-log", None, {"X-Account-Token": tokenB})
        em3 = next((e for e in clBm3.get("entries", []) if e["id"] == em["id"]), None)
        assert em3 and em3["reminded"] is True and em3["returned"] is False, f"A30 旗標持久: {em3}"
        # timeline（好友＋群組）
        code, tla = hit(f"/v1/accounts/dialog/{contactB}/timeline", None, {"X-Account-Token": tokenA})
        assert code == 200 and any(x["kind"] == "call" and x["call"]["call_id"] == c30
                                   for x in tla.get("timeline", [])), f"A30 DM timeline: {code} {tla}"
        code, tlg = hit(f"/v1/accounts/dialog/{g23id}/timeline", None, {"X-Account-Token": tokenA})
        assert code == 200 and tlg.get("is_group") is True, f"A30 群組 timeline: {code} {tlg}"
        code, badf = hit("/v1/accounts/call-log?filter=bogus", None, {"X-Account-Token": tokenA})
        assert code == 400, f"A30 壞 filter 應 400: {code}"

        # ---- 4x) A32／A33／A34：登山深度、家庭平安、群組佈告欄 ----
        code, gx = hit("/v1/talk/groups", {"name": "A34佈告欄", "members": [contactB], "kind": "friend"},
                       {"X-Account-Token": tokenA})
        assert code == 200, f"4x 建團: {code} {gx}"
        gxid = gx["id"]
        code, _ = hit("/v1/talk/groups/join", {"code": gxid}, {"X-Account-Token": tokenB})
        assert code == 200
        # A34：佈告欄（與對話分開、public_nutrition/public_place 控制）
        code, brd0 = hit(f"/v1/talk/groups/{gxid}/board", None, {"X-Account-Token": tokenA})
        assert code == 200 and brd0.get("posts") == [], f"A34 空佈告欄: {code} {brd0}"
        code, bbad = hit(f"/v1/talk/groups/{gxid}/board", {"kind": "text", "text": ""}, {"X-Account-Token": tokenA})
        assert code == 400 and bbad.get("error") == "內容不能是空的", f"A34 空文字應 400: {code} {bbad}"
        code, bp1 = hit(f"/v1/talk/groups/{gxid}/board",
                        {"kind": "food", "text": "🍜 牛肉麵", "kcal": 520, "protein": 28,
                         "public_nutrition": False, "public_place": False, "lat": 25.03, "lon": 121.56},
                        {"X-Account-Token": tokenA})
        assert code == 200 and bp1.get("post", {}).get("id"), f"A34 貼文: {code} {bp1}"
        p1id = bp1["post"]["id"]
        code, brd1 = hit(f"/v1/talk/groups/{gxid}/board", None, {"X-Account-Token": tokenB})
        e1 = next((p for p in brd1.get("posts", []) if p["id"] == p1id), None)
        assert e1 and e1["kind"] == "food" and e1["text"] == "🍜 牛肉麵" and e1["by"] == contactA \
            and "byName" in e1 and "kcal" not in e1 and "protein" not in e1 \
            and "lat" not in e1 and "lon" not in e1, f"A34 未公開營養/地點不應出現: {e1}"
        code, bp2 = hit(f"/v1/talk/groups/{gxid}/board",
                        {"kind": "food", "text": "🍜 公開牛肉麵", "kcal": 520, "protein": 28,
                         "public_nutrition": True, "public_place": True, "lat": 25.03, "lon": 121.56},
                        {"X-Account-Token": tokenA})
        assert code == 200
        code, brd2 = hit(f"/v1/talk/groups/{gxid}/board", None, {"X-Account-Token": tokenA})
        e2 = next((p for p in brd2.get("posts", []) if p["id"] == bp2["post"]["id"]), None)
        assert e2 and e2.get("kcal") == 520 and e2.get("protein") == 28.0 or e2.get("protein") == 28, \
            f"A34 公開營養: {e2}"
        assert e2.get("lat") == 25.03 and e2.get("lon") == 121.56, f"A34 公開地點: {e2}"
        # 佈告欄不塞重複群組訊息
        code, gpollx = hit(f"/v1/talk/groups/{gxid}?after=0&wait=0", None, {"X-Account-Token": tokenB})
        assert not any("牛肉麵" in str(m.get("text") or "") for m in gpollx.get("msgs", [])), \
            f"A34 佈告欄不應進對話: {gpollx.get('msgs')}"
        # 照片佈告欄（A19 群組媒體）
        jpgx = b"\xff\xd8\xff\xe0" + b"e2e-board-jpeg" * 8
        code, mu1 = hit(f"/v1/talk/groups/{gxid}/media",
                        {"kind": "photo", "mime": "image/jpeg", "name": "b.jpg", "bytes_base64": t._b64(jpgx)},
                        {"X-Account-Token": tokenA})
        assert code == 200 and mu1.get("media_id"), f"A34 照片上傳: {code} {mu1}"
        code, bp3 = hit(f"/v1/talk/groups/{gxid}/board",
                        {"kind": "photo", "text": "照片卡", "media_id": mu1["media_id"]},
                        {"X-Account-Token": tokenA})
        assert code == 200 and bp3["post"].get("media_id") == mu1["media_id"], f"A34 照片貼文: {code} {bp3}"
        # 刪除：非作者/非 owner 403；作者可刪
        code, delbad = hit(f"/v1/talk/groups/{gxid}/board/{p1id}", None,
                           {"X-Account-Token": tokenB}, method="DELETE")
        assert code == 403, f"A34 非作者刪除應 403: {code} {delbad}"
        code, delok = hit(f"/v1/talk/groups/{gxid}/board/{p1id}", None,
                          {"X-Account-Token": tokenA}, method="DELETE")
        assert code == 200 and delok.get("ok") is True, f"A34 刪除: {code} {delok}"
        # A33：家庭平安（batt／回診日期／週報空物件）
        t_at = int(time.time() * 1000) + 86400000
        code, srep = hit(f"/v1/talk/groups/{gxid}/deep/safety/report",
                         {"state": "ok", "batt": 73}, {"X-Account-Token": tokenA})
        assert code == 200, f"A33 平安回報: {code} {srep}"
        code, sbad = hit(f"/v1/talk/groups/{gxid}/deep/safety/report",
                         {"state": "ok", "batt": 150}, {"X-Account-Token": tokenA})
        assert code == 400, f"A33 壞 batt 應 400: {code} {sbad}"
        code, ap = hit(f"/v1/talk/groups/{gxid}/appointments",
                       {"title": "回診", "at": t_at, "note": "帶健保卡", "who": contactB},
                       {"X-Account-Token": tokenA})
        assert code == 200 and ap.get("ok") is True and ap.get("appointment", {}).get("id"), \
            f"A33 新增回診: {code} {ap}"
        code, apbad = hit(f"/v1/talk/groups/{gxid}/appointments",
                          {"title": "壞", "at": "x"}, {"X-Account-Token": tokenA})
        assert code == 400, f"A33 壞 at 應 400: {code} {apbad}"
        code, apwho = hit(f"/v1/talk/groups/{gxid}/appointments",
                          {"title": "壞", "at": t_at, "who": "nope"}, {"X-Account-Token": tokenA})
        assert code == 404, f"A33 非成員 who 應 404: {code} {apwho}"
        code, saf = hit(f"/v1/talk/groups/{gxid}/deep/safety?week=1", None, {"X-Account-Token": tokenB})
        assert code == 200, f"A33 safety GET: {code} {saf}"
        sv = saf["safety"]
        sa = next((x for x in sv["statuses"] if x["contact"] == contactA), None)
        sb = next((x for x in sv["statuses"] if x["contact"] == contactB), None)
        assert sa and sa["state"] == "ok" and sa["batt"] == 73 and sb and sb["batt"] is None, \
            f"A33 statuses batt: {sv['statuses']}"
        na = next((a for a in sv.get("next_appointments", []) if a["title"] == "回診"), None)
        assert na and na["at"] == t_at and na["note"] == "帶健保卡" and na["who"] == contactB \
            and na["made_by"] == contactA and isinstance(na["created_at"], int), f"A33 next_appointments: {sv}"
        assert sv.get("week_food") == {}, f"A33 week_food 空: {sv.get('week_food')}"
        # A32：登山深度（手錶資料白名單／休息／攻頂／nudge／廣播／finish summary）
        ev_at = int(time.time() * 1000) + 7 * 86400000
        code, eh = hit(f"/v1/talk/groups/{gxid}/events",
                       {"title": "登山", "sample": "hiking", "at": ev_at, "invite_scope": "all",
                        "place": {"name": "主峰", "lat": 24.5, "lon": 121.3}},
                       {"X-Account-Token": tokenA})
        assert code == 200, f"A32 建活動: {code} {eh}"
        ehid = eh.get("id") or eh.get("event", {}).get("id")
        code, eget = hit(f"/v1/talk/groups/{gxid}/events/{ehid}", None, {"X-Account-Token": tokenA})
        evd = eget.get("event", eget) if isinstance(eget, dict) else {}
        assert code == 200 and evd.get("place", {}).get("lat") == 24.5 \
            and evd.get("place", {}).get("lon") == 121.3, f"A32 活動 place lat/lon: {evd.get('place')}"
        code, rsv = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/rsvp", {"answer": "yes"},
                        {"X-Account-Token": tokenB})
        assert code == 200, f"A32 B rsvp: {code} {rsv}"
        full_rep = {"alt": 1234.5, "dist_km": 3.2, "remain_km": 2.1, "climb_m": 450,
                    "remain_climb_m": 320, "hr": 132, "hr_max": 175, "hr_zone": 3,
                    "steps": 5200, "kcal": 310, "moving_sec": 1800, "elapsed_sec": 2400,
                    "rest_sec": 600, "split": [{"km": 0.4, "pace": 15.2}, {"km": 0.8, "pace": 14.8}],
                    "pace": 14.5, "summit": False}
        code, hrp = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/report", full_rep,
                        {"X-Account-Token": tokenA})
        assert code == 200, f"A32 report: {code} {hrp}"
        hs = hrp["deep"]["sessions"][0] if hrp["deep"].get("sessions") else None
        assert hs and hs.get("alt") == 1234.5 and hs.get("dist_km") == 3.2 and hs.get("remain_km") == 2.1 \
            and hs.get("climb_m") == 450 and hs.get("remain_climb_m") == 320 and hs.get("hr") == 132 \
            and hs.get("hr_max") == 175 and hs.get("hr_zone") == 3 and hs.get("steps") == 5200 \
            and hs.get("kcal") == 310 and hs.get("moving_sec") == 1800 and hs.get("elapsed_sec") == 2400 \
            and hs.get("rest_sec") == 600 and hs.get("pace") == 14.5 and hs.get("summit") is False \
            and len(hs.get("split") or []) == 2, f"A32 session 欄位: {hs}"
        code, hbad = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/report",
                         {"hr_zone": 9}, {"X-Account-Token": tokenA})
        assert code == 400, f"A32 壞 hr_zone 應 400: {code} {hbad}"
        code, hbad2 = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/report",
                          {"split": [{"km": 0.4, "pace": 1}] * 11}, {"X-Account-Token": tokenA})
        assert code == 400, f"A32 split >10 應 400: {code} {hbad2}"
        code, r1 = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/rest", {"on": True},
                       {"X-Account-Token": tokenA})
        ss = r1["deep"]["sessions"][0]
        assert code == 200 and ss.get("resting") is True, f"A32 rest: {code} {r1}"
        code, r2 = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/rest", {"on": False},
                       {"X-Account-Token": tokenA})
        assert code == 200 and r2["deep"]["sessions"][0].get("resting") is False
        code, sm = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/summit",
                       {"lat": 24.51, "lon": 121.31}, {"X-Account-Token": tokenA})
        ss = sm["deep"]["sessions"][0]
        assert code == 200 and isinstance(ss.get("summit_at"), int) and ss.get("summit") is True, f"A32 summit: {ss}"
        # B 回報＋完成 → finish summary
        code, _ = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/report",
                      {"alt": 1000, "dist_km": 2.0, "steps": 3000, "kcal": 200, "hr_max": 160,
                       "elapsed_sec": 1500}, {"X-Account-Token": tokenB})
        code, _ = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/report",
                      {"contact": contactA, "steps": 3100}, {"X-Account-Token": tokenB})
        assert code == 403, f"A32 非主辦人改別人報告應 403: {code}"
        code, _ = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/report",
                      {"contact": contactB, "steps": 3100}, {"X-Account-Token": tokenA})
        assert code == 200
        code, fB = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/finish", {},
                       {"X-Account-Token": tokenB})
        assert code == 200 and fB["deep"]["finish"][-1]["summary"].get("steps") == 3100 \
            and fB["deep"]["finish"][-1]["summary"].get("alt") == 1000 \
            and fB["deep"]["finish"][-1]["summary"].get("dist_km") == 2.0, f"A32 B finish: {fB}"
        code, fA = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/finish", {},
                       {"X-Account-Token": tokenA})
        fa_sum = fA["deep"]["finish"][-1]["summary"]
        assert code == 200 and fa_sum.get("alt") == 1234.5 and fa_sum.get("dist_km") == 3.2 \
            and fa_sum.get("steps") == 5200 and fa_sum.get("kcal") == 310 \
            and fa_sum.get("hr_max") == 175 and fa_sum.get("elapsed_sec") == 2400, f"A32 A finish: {fa_sum}"
        # nudge（私下提醒；不進 timeline；presence 收；ack 清）
        code, nd = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/nudge",
                       {"to": contactB, "kind": "sweep"}, {"X-Account-Token": tokenA})
        assert code == 200 and nd.get("nudge", {}).get("id"), f"A32 nudge: {code} {nd}"
        nid = nd["nudge"]["id"]
        code, prB = hit("/v1/talk/presence", {"watch": []}, {"X-Account-Token": tokenB})
        nlist = [n for n in prB.get("nudges", []) if n.get("id") == nid]
        assert code == 200 and nlist and nlist[0]["from"] == contactA and nlist[0]["kind"] == "sweep" \
            and nlist[0].get("fromName") is not None and nlist[0]["gid"] == gxid, f"A32 B presence nudges: {prB.get('nudges')}"
        code, prA = hit("/v1/talk/presence", {"watch": []}, {"X-Account-Token": tokenA})
        assert not any(n.get("id") == nid for n in prA.get("nudges", [])), f"A32 別人看不到 nudge: {prA.get('nudges')}"
        code, gpollx2 = hit(f"/v1/talk/groups/{gxid}?after=0&wait=0", None, {"X-Account-Token": tokenB})
        assert not any("sweep" in str(m) for m in gpollx2.get("msgs", [])), f"A32 nudge 不進 timeline: {gpollx2.get('msgs')}"
        code, ack = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/nudge/{nid}/ack", {},
                        {"X-Account-Token": tokenB})
        assert code == 200 and ack.get("ok") is True, f"A32 ack: {code} {ack}"
        code, prB2 = hit("/v1/talk/presence", {"watch": []}, {"X-Account-Token": tokenB})
        assert not any(n.get("id") == nid for n in prB2.get("nudges", [])), f"A32 ack 後 nudge 消失: {prB2.get('nudges')}"
        code, ndbad = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/nudge",
                          {"to": contactA, "kind": "sweep"}, {"X-Account-Token": tokenA})
        assert code == 403, f"A32 nudge 自己應 403: {code} {ndbad}"
        # 語音廣播（A19 群組媒體 kind=voice）
        vbytes = b"\x00\x00\x00\x18ftypmp42" + b"e2e-voice" * 20
        code, mv = hit(f"/v1/talk/groups/{gxid}/media",
                       {"kind": "voice", "mime": "audio/mp4", "name": "v.m4a",
                        "bytes_base64": t._b64(vbytes), "dur": 3},
                       {"X-Account-Token": tokenA})
        assert code == 200 and mv.get("media_id"), f"A32 語音上傳: {code} {mv}"
        code, bc = hit(f"/v1/talk/groups/{gxid}/events/{ehid}/deep/hiking/broadcast",
                       {"media_id": mv["media_id"], "dur_sec": 3}, {"X-Account-Token": tokenA})
        assert code == 200 and bc["deep"].get("broadcasts"), f"A32 broadcast: {code} {bc}"
        code, gpb = hit(f"/v1/talk/groups/{gxid}?after=0&wait=0", None, {"X-Account-Token": tokenB})
        vmsgs = [m for m in gpb.get("msgs", []) if m.get("kind") == "hiking_voice"]
        assert vmsgs and vmsgs[-1].get("media_id") == mv["media_id"], f"A32 hiking_voice 群組訊息: {gpb.get('msgs')}"

        # ---- 4g) A8：指定對象好友邀請待處理佇列 ----
        _, regF = register_via_ceremony(b"chat-e2e-F", source_ip="5.6.7.8")
        _, regG = register_via_ceremony(b"chat-e2e-G", source_ip="5.6.7.9")
        _, regH = register_via_ceremony(b"chat-e2e-H", source_ip="5.6.7.10")
        cF, tF = regF["contact"], regF["device_secret"]
        cG, tG = regG["contact"], regG["device_secret"]
        cH, tH = regH["contact"], regH["device_secret"]
        code, tinv = hit("/v1/accounts/invites/incoming", {"to": cG}, {"X-Account-Token": tF})
        assert code == 200 and tinv.get("id"), f"A8 建指定邀請: {code} {tinv}"
        code, inc = hit("/v1/accounts/invites/incoming", None, {"X-Account-Token": tG})
        assert code == 200 and isinstance(inc, list) and len(inc) == 1 \
            and inc[0].get("id") == tinv["id"] and inc[0].get("from", {}).get("contact") == cF \
            and inc[0].get("via_group") is None and isinstance(inc[0].get("at"), int), f"A8 佇列: {code} {inc}"
        code, acc8 = hit(f"/v1/accounts/invites/incoming/{tinv['id']}/accept", {}, {"X-Account-Token": tG})
        assert code == 200 and acc8.get("friend_contact") == cF, f"A8 接受: {code} {acc8}"
        code, ff = hit("/v1/accounts/friends", None, {"X-Account-Token": tF})
        assert code == 200 and ff.get("friends") == [cG], f"A8 好友: {ff}"
        code, ff2 = hit(f"/v1/accounts/friends", None, {"X-Account-Token": tG})
        assert code == 200 and ff2.get("friends") == [cF], f"A8 雙向: {ff2}"
        code, _ = hit("/v1/accounts/invites/incoming", {"to": cG}, {"X-Account-Token": tF})
        assert code == 409, f"A8 已好友再邀 409: {code}"
        # 婉拒
        code, tinv2 = hit("/v1/accounts/invites/incoming", {"to": cH}, {"X-Account-Token": tG})
        assert code == 200 and tinv2.get("id"), f"A8 建第二邀請: {code} {tinv2}"
        code, dec = hit(f"/v1/accounts/invites/incoming/{tinv2['id']}/decline", {}, {"X-Account-Token": tH})
        assert code == 200 and dec == {"ok": True}, f"A8 婉拒: {code} {dec}"
        code, incH = hit("/v1/accounts/invites/incoming", None, {"X-Account-Token": tH})
        assert code == 200 and incH == [], f"A8 婉拒後清單空的: {incH}"

        # ---- 4h) A9：一對一通話沿用 talk 端點並接受 X-Account-Token ----
        code, call9 = hit("/v1/talk/call", {"to": contactB, "name": "秀蘭阿姨", "lang": "zh-TW"},
                          {"X-Account-Token": tokenA})
        print("4h talk/call A→B ->", code, "| room:", call9.get("room") if isinstance(call9, dict) else call9)
        assert code == 200 and call9.get("room") and call9.get("code"), f"A9 帳號 token 通話: {code} {call9}"

        # ---- 4i) A10：邀請 429 回 retry_after ----
        # （主機預設每來源每小時 5 次；用專屬來源 IP 連送 6 次）
        codes10 = []
        for _ in range(6):
            c10, b10 = hit("/v1/accounts/invites", {}, {"X-Account-Token": tokenA,
                                                         "X-Dylan-Client-IP": "10.99.88.1"})
            codes10.append((c10, b10))
        assert codes10[0][0] == 200 and codes10[-1][0] == 429 \
            and isinstance(codes10[-1][1].get("retry_after"), int) and codes10[-1][1]["retry_after"] > 0, \
            f"A10 429 retry_after: {codes10}"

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
