# Frontend Components - u4-search-ui

Inputs: `functional-spec.md` (workflows WF1 to WF6, rules R1 to R9, messages), `inception/refined-mockups/mockups.md` (S1, S2), `inception/refined-mockups/interaction-spec.md`, `inception/refined-mockups/design-system-mapping.md`, `contracts/openapi/public-search.yaml`.

## Hierarchy

```
AppShell                    (exists since phase 0; gets the SkyRoute theme)
  main#main-content
    RouterOutlet
      SearchPage            (route "/", replaces SkeletonCheckPage)
        Notice              (M32, M33)
        SearchForm
          TripTypeField
          AirportField      (From)
          SwapButton
          AirportField      (To)
          TravelDates       (Depart, Return)
          PassengerPicker
            PassengerPanel  (dialog under the field, or bottom sheet on mobile)
          CabinField, CurrencyField
      ResultsPage           (route "/results")
        SearchSummary       (h1 and "Change search")
        ResultsStatus       (count, M7, announcements)
        LoadingCards
        OfferList
          OfferCard
            SliceRow        (one or two)
            PriceBlock
            BookingAction
        Notice              (M8, M11, M12)
```

An unknown address opens `SearchPage`, as today. The folders are `search/`, `results/` and `shared/` under `frontend/src/app/`; `skeleton-check/` is removed.

## Components

| Component | Inputs | Local state | Outputs and behavior |
| --- | --- | --- | --- |
| SearchPage | Address parameters; from ResultsPage after a `400`, the refused fields and the correlation ID, handed over with the move and used once | Whether M32 or M33 is shown | Reads the address (WF3), passes values and messages to the form, opens ResultsPage on a valid submit |
| SearchForm | `initial` search, `refused` fields | Values, which fields were left, whether a submit is waiting | Checks R1 to R3; emits `submitted` with a valid search; moves focus to the first wrong field |
| TripTypeField | `value` | none | Emits the type; two radio buttons |
| AirportField | `label`, `value`, `exclude`, `error` | Text, options, state (functional-spec, Airport field) | WF1; emits the airport, the accepted code or nothing |
| SwapButton | none | none | Emits `swapped`; named "Swap From and To" |
| TravelDates | `depart`, `return`, `roundTrip`, errors | none | Two date pickers; days outside R2 cannot be picked. Typed dates are read only in the two formats of R2; the default Material reading of dates is replaced, because it would take "03/04/2027" as 4 March |
| PassengerPicker | `value`, `error` | Open or closed | Shows "2 adults, 1 child"; opens the panel; focus returns to it on close |
| PassengerPanel | `value` | none | A dialog named "Passengers" with three steppers, the rule text (R3) and "Done"; Tab stays inside it; emits every change. Not a Material menu, which closes on Tab |
| CabinField, CurrencyField | `value`, `error` | none | Economy, Premium economy, Business, First; USD, EUR, COP |
| ResultsPage | Address parameters | Page state (functional-spec, Results page), offers, how many are shown, correlation ID | WF3 to WF5; one search at a time |
| SearchSummary | `search` | none | "BOG -> MAD 10 Mar - 24 Mar 1 adult Economy USD" as h1, the arrow read as "to"; emits `change` |
| ResultsStatus | `state`, `count`, `slow` | none | Count, M34, M7; polite announcements |
| LoadingCards | none | none | Three placeholders, hidden from screen readers; no movement when the system asks for less motion |
| OfferList | `offers`, `shown`, `travelers` | none | Cards and "Show more"; focus to the first new card |
| OfferCard | `offer`, `travelers` | none | An article with an h3 such as "Iberia, 15:35 to 07:45 next day, nonstop, USD 1,250.00". A round trip names both slices |
| SliceRow | `slice` | none | Airline, times, day mark, duration, stops |
| PriceBlock | `price`, `approximate`, `travelers` | none | Amount, "approx.", "total, N travelers" |
| BookingAction | `offer` | None of its own: it shows the state BookingLinkService keeps for its offer | WF6; named "Book on Ignav, opens in a new tab"; emits `searchAgain` |
| Notice | `kind`, `text`, `action`, `reference` | none | Icon and text, one optional button, "Reference: <ID>" when given (R6) |

Selectors use the prefix of the mockups, `sr-`, for the new components. The shell components keep `app-`.

## Services and shared parts

| Part | Responsibility |
| --- | --- |
| ApiClient (extended) | Gains a read call, and passes on the refused fields of a `400`. Correlation ID and the 10 s limit stay as they are |
| TelemetryService (changed) | The booking-link call appears in traces as `/api/v1/offers/{offerId}/booking-link`, in its name and its address, never with the offer ID |
| AirportsService | `GET /airports`; finds one airport by its exact code (WF3 step 4) |
| SearchService | `POST /searches`; turns the answer into one of the outcomes of WF4 |
| BookingLinkService | `POST /offers/{offerId}/booking-link`; turns the answer into one of the outcomes of WF6. It owns each running lookup and its waiting tab, so both end normally when the card or the page is gone (WF6 step 7). A new search clears the states it keeps |
| WaitingTab | Opens the tab in the press, shows M35, cuts its access to SkyRoute, then sends it to a link or closes it; says when it was blocked or closed |
| Search address | Search to address and address to search, with the wrong fields (R4). Used by both pages |
| Search rules | R1 to R3 as plain functions with no page code. Used by the form and the address |
| Today | The current date, replaceable in tests (exists in the skeleton page; moves to `shared/`) |
| Pipes | `srDate`, `srTime`, `srDuration`, `srMoney`, fixed English formats. `srMoney` replaces `money.ts` |
| Provider names | `IGNAV` is shown as "Ignav"; a provider with no known name shows its code |

## Interaction flows

**Search**: type "bog", pick Bogota, type "mad", pick Madrid, choose dates, press "Search flights". ResultsPage opens, focus goes to its h1, "Searching flights" and then "42 flights" are announced.

**Correct a search**: "Change search" opens SearchPage filled in. A valid submit opens a new ResultsPage; Back walks through the pages in the order they were seen.

**Book**: a press opens the tab, the button shows "Getting your link...", the tab goes to Ignav. On any other outcome the tab closes and the card shows the reason beside the button.

**Passengers**: Enter opens the panel with focus on its first enabled stepper. Tab moves between steppers, Escape or "Done" closes it, and each change is announced, for example "2 adults".

## Form validation

| Field | Checked | Message |
| --- | --- | --- |
| From, To | On leaving, once the text is settled; on submit | M30; M2 while suggestions fail |
| To | Also when either airport changes and both are chosen | M3 |
| Depart | On leaving, on submit | M40 when empty, M41 when not readable, M5 when out of range |
| Return (round trip) | On leaving, on submit, and when Depart changes | M40 when empty, M41 when not readable, M4 when before Depart |
| Passengers | At every step in the panel; on submit | "At least 1 adult.", "Up to 9 passengers.", M6 |
| Cabin, currency | From the address only: the lists offer valid values | M31 |

The API checks the same rules again (U2 BR2.1 to BR2.6).

## Layout

| Width | S1 | S2 |
| --- | --- | --- |
| Mobile, under 600 px | One column, full-width button, passengers in a bottom sheet | Price and button under the slices |
| Tablet, 600 to 1023 px | From and To side by side, the rest in rows | One column, price on the right |
| Desktop, 1024 px and up | As the mockup | One column in phase 1; the filter column arrives with U8 |

At 320 px wide or 200% zoom, neither page scrolls sideways. Touch targets are at least 44 by 44 px on mobile.

## Look

The approved theme of `design-system-mapping.md` replaces the default Material colors used in phase 0, in light and dark mode. Roboto Flex and the Material Symbols used are bundled with the app; nothing is loaded from another site.

## API integration

| Call | Used by | Answers handled |
| --- | --- | --- |
| `GET /api/v1/airports?query=` | AirportField, SearchPage | `200`; anything else is M2 |
| `POST /api/v1/searches` | ResultsPage | `200`, `400`, `413`, `503`, `504`, no answer (WF4 table) |
| `POST /api/v1/offers/{offerId}/booking-link` | BookingAction | `200`, `404`, `410`, `413`, `503`, `504`, no answer (WF6 table) |

The offer ID is never read or shortened. It is placed in the address of the call only when it has the characters `search-service` uses (NFR9.8); any other ID counts as an offer with no link. No contract changes in this Unit.
