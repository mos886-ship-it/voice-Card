"""DP1 照片中繼格式的參考測試（python dp1_test.py，需要 cryptography；主機服務本身不用）。"""
import unittest
import dp1


class DP1Test(unittest.TestCase):
    def test_round_trip_and_tamper(self):
        from cryptography.hazmat.primitives.asymmetric import ec
        rec = ec.generate_private_key(ec.SECP256R1())
        blob = dp1.seal(dp1.public_bytes(rec), "a" * 32, b"\xff\xd8hello\xff\xd9")
        self.assertTrue(blob.startswith(dp1.MAGIC))
        self.assertEqual(dp1.open_sealed(rec, "a" * 32, blob), b"\xff\xd8hello\xff\xd9")
        with self.assertRaises(Exception):
            dp1.open_sealed(rec, "b" * 32, blob)                       # 照片 id 換了打不開
        bad = blob[:-1] + bytes([blob[-1] ^ 1])
        with self.assertRaises(Exception):
            dp1.open_sealed(rec, "a" * 32, bad)                        # 被改過打不開

    def test_fixed_vector_is_stable(self):
        rec = dp1._fixed(int(dp1.VECTOR["recipient_private_hex"], 16))
        blob = bytes.fromhex(dp1.vector_blob_hex())
        self.assertEqual(dp1.open_sealed(rec, dp1.VECTOR["photo_id"], blob).hex(), dp1.VECTOR["plain_hex"])


if __name__ == "__main__":
    unittest.main()
