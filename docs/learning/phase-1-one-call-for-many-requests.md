# Phase 1 - One call for many requests

## What it is

*Request coalescing* (also *single flight*) joins equal requests that arrive at the same moment: one does the work and the others wait for its result. When the service runs in several copies, the agreement needs a place they share. Here it is a *claim* in Redis: an entry with an owner and an expiry.

## Why SkyRoute uses it

A booking link costs one call of the free allowance. People press a button twice when nothing happens, and two browsers can show the same offer. Without a claim each press would spend a call.

## How it is implemented here

- `take-claim.lua` looks for the link and for a claim, and creates the claim when neither exists. Redis runs one script at a time, so exactly one press gets it.
- The holder takes a call place, reserves, calls the adapter, and finishes with `finish-claim.lua`: it stores the link with the expiry of its search and removes the claim, or leaves a state that says what went wrong.
- The other presses look every 100 ms and answer the same as the holder.
- A running claim ends by itself after the time limit of the lookup plus 2.5 s (8.8 s by default), so a holder that dies does not block the offer. An ended one stays for 5 s, so that the waiting presses can read it.
- Each stored search has a `storingId`. Links and claims carry it, so a slow holder cannot write a link into a newer search.
- The claim protects one call per offer. The quota reservation is still what protects the allowance.

## How it is tested

`RedisBookingLinksAdapterTest` with a real Redis container, written before the adapter: 50 presses over two instances, each state, a holder that dies, a late holder and the expiry of every entry. `RequestBookingLinkTest` covers the order of the steps with fake ports.

## Spike

The spike asks whether 50 presses over two instances make one call, and what happens when the first one dies.

### Outcome (run 2026-12-22)

`redis:8.12.2-alpine`, two Lettuce clients, 50 threads released together, a call of 700 ms.

| Way of taking the claim | Calls per round | Answers |
| --- | --- | --- |
| One Lua script | 1, 1, 1, 1, 1 | One holder and 49 waiting presses, all with the same link, after 722 to 783 ms |
| Look, then set, in two commands | 50, 32, 37 | The control: the same test shows the race |

- **The first press dies**: with a claim of 2 s, the 50 waiting presses saw it disappear and stopped after 2.1 s. None of them made a call. A press after that got the claim and the link, with one call.
- **A late holder**: a holder of an older search finished after a newer search was stored. It wrote nothing.
- **Expiry**: the link ended at the same millisecond as its search.

A waiting press that finds the claim gone answers "try again" and does not take over. Taking over would be faster for the traveler, but the first call may have been made and counted, and a second one would spend the allowance again.
