# Phase 1 - Signal Forms

## What it is

Signal Forms (`@angular/forms/signals`) is Angular's form library built on signals. The data is one ordinary signal, the *model*. `form(model, schema)` gives a tree of fields with the same shape as the model, and each field has signals for its value, its errors and whether it was touched. The rules live in the schema, next to each other, and run again by themselves when a value they read changes.

A *custom control* is a component that takes part in a form like an input does. Here it only needs a `value` model.

## Why SkyRoute uses it

The search form has rules between fields: To must differ from From, Return must not be before Depart, and infants need adults. With signals the rule for Return reads Depart, so moving Depart checks Return again with no extra code. The shell already uses signals and no Zone.js, so the form follows the same model.

## How it is implemented here

- `SearchForm` holds one form with every field. Its rules call the plain functions of `shared/search/`, which the search address uses too, so both always agree.
- Material inputs and selects are bound with `[formField]`. They show an error when the field is invalid and touched, which is after leaving it.
- The date picker works with `CalendarDate`, a date with no time zone, through our own date adapter. The adapter reads only "10 Mar 2027" and "2027-03-10".
- `AirportField` and `PassengerPicker` are custom controls.
- A field refused by the API is one more rule: it fails while the value is still the refused one.
- On "Search flights" the form marks every field as touched and moves the focus to the first wrong field.

## How it is tested

The rules are tested as plain functions, at each limit and one past it. The form is tested with Angular Testing Library: what the traveler types, which message appears and where the focus goes.

## Spike

The spike asks whether Signal Forms can do rules between fields, errors only after leaving a field, messages from the API, Material fields, a date picker with our own date type and a custom passenger picker.

### Outcome (run 2026-12-22)

Angular and Material 22.3.4, one form with all of these, 8 component tests and one browser test in Chromium and Firefox.

| Question | Result |
| --- | --- |
| Rule between fields | Works: changing Depart checks Return again |
| Errors only after leaving, all of them on submit | Works: Material's own matcher reads the Signal Forms state |
| Message from the API | Works as a rule that compares the value with the refused one; it goes away when the value changes |
| Date picker with our own date type | Works; "31 Feb 2027" gives the error kind `matDatepickerParse` and the text stays in the field |
| Custom passenger control in a CDK overlay | Works; Escape closes it and the focus returns to its button |
| Focus on the first wrong field | Works with `focusBoundControl()`, in an order we give |

- The date adapter must return an invalid *object* for a text it cannot read. The date picker treats `null` as an empty field, and the traveler would see the wrong message.
- A rule checks a field again but does not show its message until the field is touched. When Depart changes, the form marks a filled Return as touched.
- An airport typed and left before its suggestions arrive is invalid for a moment. The field needs its own error matcher that stays quiet while it waits.
