# Rough Mockups - Questions

Inputs read: `ideation/intent-capture/intent-statement.md`, `ideation/scope-definition/scope-document.md`, `ideation/scope-definition/intent-backlog.md`, plus `docs/02-architecture.md` (frontend screens), `docs/04-api-contracts.md` (offer shape), `docs/06-non-functional-requirements.md` (accessibility) and `docs/07-backlog.md` (frontend items).

## Q1. What the documents already settle for the screens

- **Screens in this intent**: search, results, offer details with seat map, passenger details and checkout with a 10-minute hold countdown, confirmation, "My bookings" with cancellation, sign-in and sign-up. No alerts page and no admin view. (`docs/02-architecture.md`, scope document)
- **Design system**: Angular Material, no other brand guidelines. (`docs/07-backlog.md` F0-5)
- **Accessibility**: keyboard-navigable and WCAG AA contrast, checked with Lighthouse or axe in CI. (`docs/06-non-functional-requirements.md`)
- **Round trips**: one result card shows the outbound and return flights together at one price, because providers return the trip as one offer. (`docs/04-api-contracts.md`)
- **Two kinds of result**: real providers send you to their site ("Book on..."), SkyRoute Air offers are booked inside SkyRoute. (intent statement)

A. All correct
B. Some need changing (say which and how)
X. Other (please specify)

[Answer]: A. All correct

## Q2. [Designer] Devices

Which screen sizes must the MVP work on?

A. Desktop first, and usable on a phone (layout adapts; checked at phone width)
B. Phone first, then larger screens
C. Desktop only
D. Not yet defined
X. Other (please specify)

[Answer]: A. Desktop first, and usable on a phone (layout adapts; checked at phone width)

## Q3. [Designer] Where search and results live

A. Home page is the search form; searching opens a separate results page whose URL holds the search, with a compact form on top to change it
B. One page: the form stays on top and results appear below it
C. Not yet defined
X. Other (please specify)

[Answer]: A. Home page is the search form; searching opens a separate results page whose URL holds the search, with a compact form on top to change it

## Q4. [Designer] When a traveler must sign in

Search is public; booking requires an account. When is the traveler asked to sign in?

A. When they press "Book" on a SkyRoute Air offer; after signing in they land on the seat map for that offer
B. Before choosing a seat is fine to browse; sign-in is asked when they confirm the seat and the hold starts
C. Not yet defined
X. Other (please specify)

[Answer]: B. Before choosing a seat is fine to browse; sign-in is asked when they confirm the seat and the hold starts

## Q5. [Designer] How provider status is shown in results

Each search shows the state of each provider (responded, cached, quota exhausted, error). Where?

A. A slim strip above the results, one chip per provider with an icon and a word; a warning line when results are partial
B. A collapsible panel beside the filters
C. Only a warning when something went wrong; details on request
D. Not yet defined
X. Other (please specify)

[Answer]: A. A slim strip above the results, one chip per provider with an icon and a word; a warning line when results are partial

## Q6. [Designer] "Available on N sites" on a result card

A. The card shows the cheapest price and its "Book on..." button, plus "Available on 3 sites"; pressing it expands the other sites and prices inside the card
B. Every site's price and button is always visible on the card
C. Not yet defined
X. Other (please specify)

[Answer]: A. The card shows the cheapest price and its "Book on..." button, plus "Available on 3 sites"; pressing it expands the other sites and prices inside the card

## Q7. [Designer] Filters on a phone and on a desktop

A. Desktop: filter column on the left of the results. Phone: a "Filters" button opens them in a bottom sheet
B. Filters as a row of drop-down chips above the results on every screen size
C. Not yet defined
X. Other (please specify)

[Answer]: A. Desktop: filter column on the left of the results. Phone: a "Filters" button opens them in a bottom sheet

## Q8. [Designer] When the 10-minute hold runs out during checkout

A. The form locks and a message explains the seat was released, with one button to go back to the seat map; data typed so far is kept
B. The traveler is sent back to the results page with a message
C. Not yet defined
X. Other (please specify)

[Answer]: A. The form locks and a message explains the seat was released, with one button to go back to the seat map; data typed so far is kept

## Consolidated Summary Confirmation

- Screens, design system, accessibility, round-trip cards and the two kinds of result stand as listed in Q1.
- Desktop first; every screen adapts and is checked at phone width.
- The home page is the search form. Results have their own page whose address holds the search (so it can be shared or reloaded), with a compact form on top to change it.
- Anyone can open an offer and browse its seat map. Sign-in is asked when the traveler confirms a seat; after signing in they return with that seat still selected, and the hold starts. This means the seat map must be viewable without an account.
- A slim status strip above the results shows one chip per provider (icon plus word); a warning line appears when results are partial.
- Result cards show the cheapest price with its button, plus "Available on N sites", which expands the other sites and prices inside the card.
- Filters: a left column on desktop; a "Filters" button opening a bottom sheet on a phone.
- When the hold runs out, the checkout form locks, a message says the seat was released, and one button returns to the seat map; typed passenger data is kept.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
