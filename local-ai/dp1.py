"""DP1：照片中繼的加密格式（參考實作，給測試與跨平台核對用；主機本身不加解密、也拿不到私鑰）。

收件手機有一把 P-256 裝置金鑰，公鑰（未壓縮 65 位元組）登記到大D的主機（POST /v1/talk/key）。
發件手機：
  1. 產生一次性的 P-256 金鑰 eph。
  2. shared = ECDH(eph 私鑰, 收件公鑰) 的 x 座標（32 位元組）。
  3. key = HKDF-SHA256(ikm=shared, salt=eph 公鑰(65)‖收件公鑰(65), info="dylan-photo-v1|"+照片 id, 長度 32)。
  4. AES-256-GCM(key, nonce 12 位元組隨機, aad=照片 id 的 ASCII) 加密 JPEG。
  5. 密文 = b"DP1\\x00"(4) ‖ eph 公鑰(65) ‖ nonce(12) ‖ ciphertext‖tag(16)。
Android（java.security ECDH＋自寫 HKDF＋AES/GCM）與 iOS（CryptoKit P256＋HKDF＋AES.GCM）照同一個格式；用 VECTOR 核對。
"""
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.hkdf import HKDF

MAGIC = b"DP1\x00"


def public_bytes(key):
    return key.public_key().public_bytes(serialization.Encoding.X962, serialization.PublicFormat.UncompressedPoint)


def _key(shared, eph_pub, recipient_pub, photo_id):
    return HKDF(algorithm=hashes.SHA256(), length=32, salt=eph_pub + recipient_pub,
                info=("dylan-photo-v1|" + photo_id).encode()).derive(shared)


def seal(recipient_pub: bytes, photo_id: str, jpeg: bytes, eph=None, nonce=None) -> bytes:
    import os
    eph = eph or ec.generate_private_key(ec.SECP256R1())
    nonce = nonce or os.urandom(12)
    peer = ec.EllipticCurvePublicKey.from_encoded_point(ec.SECP256R1(), recipient_pub)
    shared = eph.exchange(ec.ECDH(), peer)
    eph_pub = public_bytes(eph)
    ct = AESGCM(_key(shared, eph_pub, recipient_pub, photo_id)).encrypt(nonce, jpeg, photo_id.encode())
    return MAGIC + eph_pub + nonce + ct


def open_sealed(private_key, photo_id: str, blob: bytes) -> bytes:
    if not blob.startswith(MAGIC) or len(blob) < 4 + 65 + 12 + 16:
        raise ValueError("not DP1")
    eph_pub, nonce, ct = blob[4:69], blob[69:81], blob[81:]
    peer = ec.EllipticCurvePublicKey.from_encoded_point(ec.SECP256R1(), eph_pub)
    shared = private_key.exchange(ec.ECDH(), peer)
    return AESGCM(_key(shared, eph_pub, public_bytes(private_key), photo_id)).decrypt(nonce, ct, photo_id.encode())


def _fixed(n):
    return ec.derive_private_key(n, ec.SECP256R1())


# 固定的核對資料（兩支手機的單元測試要能打開這段密文，並且用同樣的 eph／nonce 算出一模一樣的密文）
VECTOR = {
    "recipient_private_hex": format(0x1D2C3B4A5968778695A4B3C2D1E0F00112233445566778899AABBCCDDEEFF00, "064x"),
    "eph_private_hex": format(0x0F1E2D3C4B5A69788796A5B4C3D2E1F0FFEEDDCCBBAA99887766554433221100, "064x"),
    "nonce_hex": "000102030405060708090a0b",
    "photo_id": "0123456789abcdef0123456789abcdef",
    "plain_hex": "ffd8ffe000104a46494600ffd9",
}


def vector_blob_hex():
    v = VECTOR
    rec = _fixed(int(v["recipient_private_hex"], 16))
    eph = _fixed(int(v["eph_private_hex"], 16))
    return seal(public_bytes(rec), v["photo_id"], bytes.fromhex(v["plain_hex"]), eph=eph,
                nonce=bytes.fromhex(v["nonce_hex"])).hex()


if __name__ == "__main__":
    rec = _fixed(int(VECTOR["recipient_private_hex"], 16))
    print("recipient_public_hex", public_bytes(rec).hex())
    print("blob_hex", vector_blob_hex())
