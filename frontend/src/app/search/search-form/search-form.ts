import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  input,
  linkedSignal,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { FieldTree, form, FormField, hidden, submit, validate } from '@angular/forms/signals';
import { MatButtonModule } from '@angular/material/button';
import { TODAY } from '../../shared/format/today';
import { LiveRegion } from '../../shared/live-region/live-region';
import { CalendarDate, toIso } from '../../shared/search/calendar-date';
import { FieldProblems, SearchDraft, SearchField } from '../../shared/search/search-address';
import { PROBLEM_TEXTS } from '../../shared/search/search-messages';
import {
  departureDays,
  departureProblem,
  FieldProblem,
  passengerProblem,
  returnProblem,
} from '../../shared/search/search-rules';
import { Cabin, Currency, Passengers, Search } from '../../shared/search/search.model';
import { AirportEntry, AirportField, NO_AIRPORT } from './airport-field';
import { CabinField, CurrencyField } from './choice-fields';
import { PassengerPicker } from './passenger-picker';
import { SwapButton } from './swap-button';
import { TravelDates } from './travel-dates';
import { TripType, TripTypeField } from './trip-type-field';

/** What the form starts with: its values, and the message of each field that needs another look. */
export interface FormStart {
  readonly draft: SearchDraft;
  readonly problems: FieldProblems;
}

interface FormValues {
  tripType: TripType;
  from: AirportEntry;
  to: AirportEntry;
  depart: CalendarDate | null;
  return: CalendarDate | null;
  passengers: Passengers;
  cabin: Cabin;
  currency: Currency;
}

/** A problem found outside the form. It counts until the value of its field changes. */
interface Noted {
  readonly problem: FieldProblem;
  readonly value: string;
}

/**
 * The search form (WF2) as one Signal Form. Its rules are the plain functions the page address uses too. A field is
 * checked when it is left, and all of them on "Search flights"; then the focus goes to the first wrong one.
 */
@Component({
  selector: 'sr-search-form',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    AirportField,
    CabinField,
    CurrencyField,
    FormField,
    LiveRegion,
    MatButtonModule,
    PassengerPicker,
    SwapButton,
    TravelDates,
    TripTypeField,
  ],
  template: `
    <form novalidate data-testid="search-form" (submit)="send($event)">
      <sr-trip-type-field [field]="fields.tripType" />
      <div class="airports">
        <sr-airport-field #from label="From" [formField]="fields.from" />
        <sr-swap-button (swapped)="swap()" />
        <sr-airport-field #to label="To" [formField]="fields.to" />
      </div>
      <sr-travel-dates
        [depart]="fields.depart"
        [return]="fields.return"
        [roundTrip]="fields.tripType().value() === 'round-trip'"
        [days]="days()"
        (departChanged)="departChanged()"
        (left)="readToday()"
      />
      <div class="options">
        <sr-passenger-picker [formField]="fields.passengers" [hint]="hintOf('passengers')" />
        <sr-cabin-field [field]="fields.cabin" [hint]="hintOf('cabin')" />
        <sr-currency-field [field]="fields.currency" [hint]="hintOf('currency')" />
      </div>
      <button matButton="filled" class="send" type="submit" data-testid="search-flights">
        Search flights
      </button>
    </form>
    <sr-live-region [text]="swapped()" />
  `,
  styleUrl: './search-form.scss',
})
export class SearchForm {
  readonly start = input.required<FormStart>();
  readonly submitted = output<Search>();
  /** "Search flights" was pressed, whatever comes of it. */
  readonly pressed = output();

  private readonly today = inject(TODAY);
  private readonly fromField = viewChild.required<AirportField>('from');
  private readonly toField = viewChild.required<AirportField>('to');

  /** Read again at each check, so a page left open past midnight refuses the old day (R2). */
  private readonly now = signal(this.today());
  protected readonly days = computed(() => departureDays(this.now()));
  protected readonly swapped = signal('');
  private readonly noted = linkedSignal(() => notedProblems(this.start()));
  private readonly values = linkedSignal(() => startValues(this.start().draft));
  private waiting = false;
  private destroyed = false;

  protected readonly fields = form(this.values, (path) => {
    validate(path.from, ({ value }) => this.wrong('from', value().code ? null : 'airport'));
    validate(path.to, ({ value, valueOf }) => {
      const { code } = value();
      const same = code !== null && code === valueOf(path.from).code;
      return this.wrong('to', !code ? 'airport' : same ? 'same-airport' : null);
    });
    validate(path.depart, ({ value }) =>
      this.wrong('depart', departureProblem(value(), this.now())),
    );
    hidden(path.return, { when: ({ valueOf }) => valueOf(path.tripType) === 'one-way' });
    validate(path.return, ({ value, valueOf }) =>
      this.wrong('return', returnProblem(value(), valueOf(path.depart))),
    );
    validate(path.passengers, ({ value }) => this.wrong('passengers', passengerProblem(value())));
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
    // Another address on the open page starts the form again, with nothing left of the old values. A field that starts
    // with a message shows it at once, not only after it is left.
    effect(() => {
      const names = Object.keys(this.start().problems) as SearchField[];
      untracked(() => {
        this.fields().reset();
        names.forEach((name) => this.fields[name]().markAsTouched());
      });
    });
    effect(() => {
      const values = this.values();
      const noted = Object.entries(this.noted()) as [SearchField, Noted][];
      const left = noted.filter(([name, { value }]) => textOf(values, name) === value);
      if (left.length < noted.length) {
        this.noted.set(Object.fromEntries(left));
      }
    });
  }

  protected hintOf(name: SearchField): string | null {
    return this.noted()[name]?.problem === 'usual-value' ? PROBLEM_TEXTS['usual-value'] : null;
  }

  protected readToday(): void {
    this.now.set(this.today());
  }

  /** A return already filled in is checked against the new departure. */
  protected departChanged(): void {
    this.readToday();
    if (this.fields.return().value()) {
      this.fields.return().markAsTouched();
    }
  }

  protected async swap(): Promise<void> {
    if (this.waiting) {
      return;
    }
    if (!(await this.settleAirports())) {
      return;
    }
    const { from, to } = this.values();
    this.values.update((values) => ({ ...values, from: to, to: from }));
    this.fromField().swapSuggestions(this.toField());
    this.swapped.set(`From ${to.text || 'empty'}, To ${from.text || 'empty'}`);
  }

  protected async send(event: Event): Promise<void> {
    event.preventDefault();
    if (this.waiting) {
      return;
    }
    this.pressed.emit();
    if (!(await this.settleAirports())) {
      return;
    }
    this.readToday();
    await submit(this.fields, {
      action: async () => {
        const search = toSearch(this.values());
        if (search) {
          this.submitted.emit(search);
        }
        return null;
      },
      onInvalid: () => {
        const { from, to, depart, return: back, passengers } = this.fields;
        const inPageOrder: FieldTree<unknown>[] = [from, to, depart, back, passengers];
        inPageOrder
          .find((field) => field().invalid())?.()
          .focusBoundControl();
      },
    });
  }

  /**
   * A press waits for texts still being settled; a second press meanwhile does nothing (WF2 step 7). `false` when the
   * form is gone or has started again meanwhile: the press was for the old values.
   */
  private async settleAirports(): Promise<boolean> {
    const start = this.start();
    this.waiting = true;
    try {
      await Promise.all([this.fromField().settle(), this.toField().settle()]);
    } finally {
      this.waiting = false;
    }
    return !this.destroyed && this.start() === start;
  }

  private wrong(name: SearchField, found: FieldProblem | null) {
    const noted = this.noted()[name]?.problem;
    const problem = noted && noted !== 'usual-value' ? noted : found;
    return problem ? { kind: problem, message: PROBLEM_TEXTS[problem] } : null;
  }
}

type NotedProblems = Readonly<Partial<Record<SearchField, Noted>>>;

function notedProblems({ draft, problems }: FormStart): NotedProblems {
  const values = startValues(draft);
  return Object.fromEntries(
    Object.entries(problems).map(([name, problem]) => [
      name,
      { problem, value: textOf(values, name as SearchField) },
    ]),
  );
}

function startValues(draft: SearchDraft): FormValues {
  return {
    tripType: draft.roundTrip ? 'round-trip' : 'one-way',
    from: givenAirport(draft.from),
    to: givenAirport(draft.to),
    depart: draft.depart,
    return: draft.return,
    passengers: draft.passengers,
    cabin: draft.cabin,
    currency: draft.currency,
  };
}

function givenAirport(code: string | null): AirportEntry {
  return code ? { text: code, code: null, given: true } : NO_AIRPORT;
}

/** The value of a field as text, to see whether it changed. An airport is the same with or without its name. */
function textOf(values: FormValues, name: SearchField): string {
  switch (name) {
    case 'from':
    case 'to':
      return values[name].code ?? values[name].text.trim().toUpperCase();
    case 'depart':
    case 'return': {
      const date = values[name];
      return date ? toIso(date) : '';
    }
    case 'passengers': {
      const { adults, children, infants } = values.passengers;
      return `${adults} ${children} ${infants}`;
    }
    case 'cabin':
    case 'currency':
      return values[name];
  }
}

function toSearch(values: FormValues): Search | null {
  const { from, to, depart, passengers, cabin, currency } = values;
  if (!from.code || !to.code || !depart) {
    return null;
  }
  return {
    from: from.code,
    to: to.code,
    depart,
    return: values.tripType === 'round-trip' ? values.return : null,
    passengers,
    cabin,
    currency,
  };
}
