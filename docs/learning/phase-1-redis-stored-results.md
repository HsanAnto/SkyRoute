# Phase 1 - Stored results in Redis

## What it is

*Cache aside*: the service looks in Redis first; when nothing is there it asks the provider and stores the answer with an expiry. Redis removes the entry by itself when the time is over.

*Eviction* is different: when Redis reaches its memory limit it removes entries before they expire. The policy decides which. `volatile-ttl` only touches entries that have an expiry, starting with the one closest to it.

## Why SkyRoute uses it

Provider calls are slow and limited (900 real Ignav calls ever). The same search within 30 minutes is answered from Redis, and offer details read the same entry. The quota counters live in the same Redis and must never be evicted.

## How it is implemented here

- Key `search:v1:{provider}:{fingerprint}`; the fingerprint is the SHA-256 of the normalized search. `v1` is the format version: a new format uses a new prefix, so old entries are never read and simply expire.
- The value and its 30-minute expiry are set by one `SET` command, so an entry without expiry cannot exist. Entries over 1 MB are not stored.
- Redis runs with `maxmemory 80mb` and `maxmemory-policy volatile-ttl`. Counters have no expiry.
- The Lettuce client waits at most 200 ms to connect and per command, rejects commands while disconnected, and tries to reconnect at least every 2 s. A background task makes the first connection, so a service started without Redis does not make requests wait.

## How it is tested

`RedisStoredResultsAdapterTest` and `RedisClientTest`, with a real Redis container of the version named in the Compose file: write, read, expiry, another format version, an entry that is too large, a full Redis, a paused Redis and a connection cut in the middle of a script.

## Spike

The spike asks how results are written, expired and read after a format change, what happens at the memory limit, how the client behaves when Redis is down from the start, and whether it repeats a command after a reconnection.

### Outcome (run 2026-12-21)

`redis:8.12.2-alpine` with the settings above and a 128 MB container limit, Lettuce 7.8.0, Spring Data Redis 4.2.1.

- **Expiry**: an entry stored for 700 ms read back with 623 ms left and was gone after 800 ms. An entry under the old prefix is not found with a new key.
- **Memory limit**: 200 entries of 1 MB were all accepted. Redis kept 79 keys and evicted 123, the closest to expiry first; the counter still read `899`.
- **Nothing left to evict**: with entries that never expire, write 77 was refused with `OOM command not allowed`. The counter kept its value. A failed store is harmless.
- **Slow Redis**: with the container paused, a read failed after 203 ms. After resuming, the next read took 6 ms.
- **Redis stopped**: reads failed in 0 ms with `Currently not connected`. After 8 s down it answered again 1.2 s after the container started.
- **Down from the start**: with the default lazy connection, 10 requests at the same time queue behind each other's connection attempt and the slowest waited 2,073 ms. This confirms that the first connection must be made in the background and never by a request. With a background connector the service was connected 0.8 s after Redis started.
- **Repeated commands**: a script that adds 1 was sent, and its connection was cut before the answer.

| Client settings (3 s command timeout, to give a repeat time to happen) | Counter, from 1 |
| --- | --- |
| Commands queued while disconnected (default), default replay | 2: sent again |
| Commands queued while disconnected, `replayFilter` that filters everything | 2: still sent again |
| Commands rejected while disconnected | 1: dropped, the caller got an error after 90 ms |

  `DisconnectedBehavior.REJECT_COMMANDS` is what prevents the repeat. `replayFilter` alone did not, so the service does not rely on it.
- **Tracing**: Redis spans join the trace of the caller. Reading the correlation ID when the observation starts puts it on the Redis span, although that span ends on a Redis client thread.
