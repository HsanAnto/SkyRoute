# Security Design - u4-search-ui

Inputs: `construction/u4-search-ui/nfr-requirements/security-requirements.md`, `performance-requirements.md` and `tech-stack-decisions.md`, `construction/u4-search-ui/functional-design/functional-spec.md` (WF3, WF6, R4 to R9), `inception/contract-design/contract-summary.md` (C1, C8), `nfr-design-questions.md`. There is no login or personal data in this Unit, so there is no authentication or encryption design. HTTPS arrives with AWS in phase 5.

## Content policy and headers (NFR9.1 to NFR9.5)

| Rule | Value | Reason |
| --- | --- | --- |
| `default-src` | `'none'` | Anything not listed is blocked: plug-ins, frames, media |
| `script-src` | `'self'` | No script written inside a page |
| `style-src` | `'self' 'unsafe-inline'` | Angular Material adds styles |
| `img-src`, `font-src` | `'self'` | Everything is bundled |
| `connect-src` | `'self'`, gateway origin, Collector origin | The only calls the page makes |
| `base-uri` | `'self'` | `index.html` has a base address; no text can change it to another site |
| `form-action` | `'none'` | The form is handled in the page and never sent to an address |
| `frame-ancestors` | `'none'` | No other site can show SkyRoute inside its page |

**Where it comes from.** The container's start script already checks the two addresses and writes `config.json`. It now also writes a small file with all four headers, which nginx reads when it starts. One place, one check, no disagreement. nginx forgets inherited headers in any block that sets its own, so every block includes that file.

**Check of the addresses.** The accepted form of NFR9.3 is a list of allowed characters, not a list of forbidden ones. The origin (scheme, host, port) is cut from the checked address. On a bad value the script names the setting, does not repeat the value, and the container stops.

**Check of the build.** After the production build, `ci-frontend.yml` reads the built `index.html` and fails when it has a script without a file, an `on...` handler or a `javascript:` address.

**Development.** `ng serve` has no policy, so the policy is tested on the container: Playwright runs against it and fails on any message about a blocked resource.

## Texts from outside (NFR9.6, NFR9.7)

- All texts go through Angular's normal output, which shows markup as text. The app has no use of `innerHTML` and none of the `bypassSecurityTrust...` functions. An ESLint rule forbids both.
- Icons are drawings written in the template of one component. Angular Material's own icon registry is not used, because it would need one of those functions.
- The address of a page is read by one function that gives a search or a list of wrong fields. It checks length first, then form, then the rules R1 to R3. A wrong value is dropped there, so no other code sees it.
- What goes to the API is built field by field from the checked search, never by copying what was received.

## Opening the provider's site (NFR9.8 to NFR9.11)

```
press -> open an empty tab -> cut its way back -> write M35 in it -> ask for the link
answer with a link -> check the link -> send the tab there, forget the tab
any other outcome  -> close the tab, show the reason on the card
```

- **Order**: the tab is opened and cut before the call starts, in the press itself. An empty tab belongs to SkyRoute until it leaves, so its text is written as plain text, with its own language and title.
- **Check of the link**: one function, used for links of the search, links of a press and M39. It reads the text as an address and accepts only `https`, a host, no user name or password, and at most 2048 characters.
- **Referrer**: the page's `no-referrer` rule also covers a tab it sends away. Direct links repeat it in the link itself.
- **Blocked or closed tab**: the page asks whether the tab still exists when the answer arrives. If not, it shows M39 and never opens a second tab by itself.
- **Offer ID**: a second function gives the address of the link call, or nothing when the ID does not have the allowed form. Then no call is made and the button says "Link unavailable".

## Traces (NFR15.2, NFR11.1 to NFR11.3)

| Where | Today | Change |
| --- | --- | --- |
| Page, name and address of a span | The query is removed; the offer ID would appear | The offer part becomes `{offerId}` |
| Gateway, `http.uri` of its server span | The offer ID is hidden; the airport text appears | The query of `/api/v1/airports` is removed |
| `search-service` | Neither appears | None |

The gateway change extends the rule that hides offer IDs: it looks at every value of a span, so a later library version that renames the attribute is covered too. The query is cut, not replaced, so all airport calls have the same address.

`verify.sh` asks for airports with a marker text and its own correlation ID. It waits, as for the search trace, until the trace holds the gateway's server span, the gateway's client span and the span of `search-service`, and only then looks for the marker in all of them. If a span is still missing after 30 s the check fails, because an absent marker would prove nothing.

The reference under an error is the correlation ID of the failed call: from its `ApiError`, or, when a `200` was refused because it cannot be read or none of its offers can be used, from the `ApiResponse` that brought it. Both already hold the ID the gateway answered, or the one sent when there was no answer.

## What stays in the browser (NFR15.1, NFR15.3)

Nothing is written to cookies or storage. Refused fields and the correlation ID travel to S1 in the page's history entry, are read once and removed from it. The history entry never holds typed text, a link or an offer.

The app writes to the console only when tracing fails, at debug level, as today.

## Supply chain (NFR10.1, NFR10.2, NFR9.13)

- `ci-frontend.yml` gets one more Trivy step, on `package-lock.json`, with the same settings as the image scan: critical findings that have a fix fail the build. Development packages are left out, because they are not shipped.
- Licenses: the texts of the Open Font License and Apache 2.0 are in `frontend/public/licenses/`, with a line saying which files each covers. They are served with the app.
- Playwright and axe are development packages. The image copies only the built files.

## Tests never leave the machine (NFR9.12, NFR17.2)

1. Before any test, the Playwright start step makes sure that real calls are off, as described below. If they are not, or it cannot tell, the run ends with an error.
2. Every request of the browser goes through one filter: the frontend, gateway and Collector are let through; the stand-in's link address (`www.example.com`) gets an answer made by the test; anything else is stopped and fails the test.
3. The test's answer page reports whether it can see the SkyRoute tab and which referrer it received, which proves NFR9.10 and NFR9.11.

**The mode check.** `scripts/require-stand-in.sh` only defines functions: running the file checks nothing and ends without an error. The start step must load it and call the function, from the main folder of the repository, because its Compose path is relative:

```
bash -c '. scripts/require-stand-in.sh && require_stand_in'
```

- The run goes on only when the command ends with 0 **and** its output has the line `PASS  real Ignav calls are off`. The second condition catches a command that did nothing.
- Any other end stops the run: another exit code, no `bash`, no Docker, or no answer in 30 s.
- It is a start step of Playwright itself, not of `e2e.yml`, so it also protects a run on the laptop. It cannot be skipped by choosing one test.
- **Which `bash`.** On Windows the start step uses the `bash` of Git for Windows, which it finds from the place of `git`. The first `bash` in the path can be the one of WSL, which does not see the same Docker and folders. When it finds none, it stops and says that Git Bash is needed.
- **Its own test** starts Playwright with a false `docker` command first in the path, for three cases: mode on, mode unreadable and mode off. Only "off" may reach the first test. The fourth case, a script that prints nothing, calls the check directly with a temporary folder that holds an empty `scripts/require-stand-in.sh`. The check takes the main folder as a parameter, and the start step always gives it the real one, worked out from its own location. No setting or variable can change it, so a normal run cannot be pointed at another script. It runs in `e2e.yml` before the real tests, beside `scripts/test-require-stand-in.sh`.

## Risks accepted

- Inline styles stay allowed. A harmful style could change how the page looks but cannot run code or send data elsewhere.
- Anyone with a shared address starts a search by opening it. The limits of U2 and U3 bound its cost.
- Safari is not tested, so its rules for new tabs are not proven.
