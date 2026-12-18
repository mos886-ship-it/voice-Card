import unittest

from talk_presence import KEY_PREFIX, Presence, RETENTION_SECONDS


class FakeRedis:
    def __init__(self):
        self.values = {}
        self.offline = False

    def eval(self, script, nkeys, key, stamp, ttl):
        if self.offline:
            raise ConnectionError
        assert nkeys == 1 and ttl == RETENTION_SECONDS
        self.values[key] = max(stamp, self.values.get(key, -1))

    def mget(self, keys):
        if self.offline:
            raise ConnectionError
        return [self.values.get(key) for key in keys]


class PresenceTests(unittest.TestCase):
    def test_presence_is_shared_and_older_updates_cannot_overwrite_newer_time(self):
        redis = FakeRedis()
        first = Presence(redis, ConnectionError)
        second = Presence(redis, ConnectionError)
        first.record("person", 100)
        second.record("person", 90)
        self.assertEqual(second.lookup(["person", "absent"]), {"person": 100})
        self.assertEqual(redis.values, {KEY_PREFIX + "person": 100})

    def test_redis_unavailability_preserves_local_activity(self):
        redis = FakeRedis()
        redis.offline = True
        presence = Presence(redis, ConnectionError)
        presence.record("person", 101)
        self.assertEqual(presence.lookup(["person", "absent"]), {"person": 101})
