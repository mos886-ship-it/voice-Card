"""Optional shared last-seen state for the S1 communication service."""

import os

# Retain recent last-seen timestamps across an S1 process restart.
RETENTION_SECONDS = 86400
KEY_PREFIX = "dylan:talk:seen:v1:"
RECORD = """
local previous = redis.call('GET', KEYS[1])
if not previous or tonumber(previous) < tonumber(ARGV[1]) then
    redis.call('SET', KEYS[1], ARGV[1], 'EX', ARGV[2])
end
"""


class Presence:
    def __init__(self, redis=None, redis_error=()):
        self.local = {}
        self.redis = redis
        self.redis_error = redis_error

    def record(self, contact, timestamp):
        if timestamp <= self.local.get(contact, float("-inf")):
            return
        self.local[contact] = timestamp
        if self.redis is not None:
            try:
                self.redis.eval(RECORD, 1, KEY_PREFIX + contact, timestamp, RETENTION_SECONDS)
            except self.redis_error:
                pass

    def lookup(self, contacts):
        ids = list(contacts)
        result = {contact: self.local[contact] for contact in ids if contact in self.local}
        if self.redis is None:
            return result
        # Bound response size for administrative reads over many contacts.
        for offset in range(0, len(ids), 1000):
            batch = ids[offset:offset + 1000]
            try:
                values = self.redis.mget([KEY_PREFIX + contact for contact in batch])
            except self.redis_error:
                break
            for contact, value in zip(batch, values):
                if value is not None:
                    result[contact] = max(float(value), result.get(contact, float("-inf")))
        return result


def from_env():
    url = os.environ.get("DYLAN_TALK_REDIS_URL")
    if not url:
        return Presence()
    import redis

    from redis.backoff import NoBackoff
    from redis.retry import Retry

    client = redis.Redis.from_url(
        url, socket_connect_timeout=0.15, socket_timeout=0.15, retry=Retry(NoBackoff(), 0),
    )
    return Presence(client, redis.exceptions.RedisError)
