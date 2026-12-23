# Phase 1 - Quota counters in Redis

## What it is

A *race condition* appears when two requests read the same value, both decide there is room, and both act. Redis runs one Lua script at a time, so a script that checks and changes a counter cannot be interrupted between the two.

The *append-only file* is Redis's log of every write. With `appendfsync everysec` it reaches the disk once per second.

## Why SkyRoute uses it

Ignav gives 1,000 free calls ever, and SkyRoute stops at 900 (ADR 0007). Searches run at the same time and must not pass the limit together, and restarting Redis must not forget the calls already used.

## How it is implemented here

- One hash per provider, `quota:{provider}`, without expiry: `lifetime`, `month:yyyy-MM`, `day:yyyy-MM-dd` and `failed:yyyy-MM-dd`, in UTC.
- `reserve.lua` removes old fields, compares every limited counter with its cut-off, and adds 1 to all of them or changes nothing.
- A real call that was sent stays counted, also after a timeout. `settle.lua` runs only for the others: it gives the call back, and adds a failed call when the adapter failed. It never goes below zero.
- The service sends each script once. A script whose answer was lost may have run, and the count then stays too high, which is the safe side.
- Redis keeps its append-only file on the volume `redis-data`.

## How it is tested

`RedisQuotaAdapterTest` with a real Redis container, written before the adapter: 50 threads with one call left, each limit, each way a call can end, midnight, field clean-up and two service instances on one Redis. `scripts/verify.sh` restarts Redis and checks that a counter is still there.

## Spike

The spike asks whether 50 threads with one call left make exactly one call, and whether the counter survives a Redis restart.

### Outcome (run 2026-12-21)

`redis:8.12.2-alpine`, `lifetime` set to 899 with a cut-off of 900, 50 threads released together, 5 rounds.

| Way of counting | Calls made per round | Counter afterwards |
| --- | --- | --- |
| One Lua script | 1, 1, 1, 1, 1 | 900 |
| Read, compare in Java, then add | 50, 50, 50, 50, 50 | 949 |

The second row is the control: the same test shows the race when the check and the change are separate, so the first row is not luck.

| Restart | Counter |
| --- | --- |
| `docker restart` 2 s after a write | Kept (417) |
| `docker kill` 2 s after a write | Kept (418) |
| `docker restart` right after a write | Kept (419) |

Redis answered again within 0.2 s of starting. A kill in the same second as a write was not tried: `everysec` may lose that second, which the requirement accepts (NFR17.5).
