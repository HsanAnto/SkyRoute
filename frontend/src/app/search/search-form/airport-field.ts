import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  input,
  model,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { FormValueControl, ValidationError } from '@angular/forms/signals';
import { MatAutocomplete, MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInput, MatInputModule } from '@angular/material/input';
import { Subscription, switchMap, tap, timer } from 'rxjs';
import { LiveRegion } from '../../shared/live-region/live-region';
import { readAirportCode } from '../../shared/search/search-rules';
import { Airport } from '../../shared/search/search.model';
import { AirportsOutcome, AirportsService, airportWithCode } from '../airports.service';

export const SUGGESTIONS_DELAY_MS = 250;
const MIN_LENGTH = 2;

/** What an airport field holds: its text, and the code of the chosen airport or `null` while nothing is chosen. */
export interface AirportEntry {
  readonly text: string;
  readonly code: string | null;
  /** The code comes from the page address: the field looks for its name by itself (WF3 step 4). */
  readonly given?: true;
}

export const NO_AIRPORT: AirportEntry = { text: '', code: null };

/** The suggestions for one text: not asked yet, asked, or answered. */
interface Suggestions {
  readonly text: string;
  readonly state: 'waiting' | 'asking' | AirportsOutcome;
}

/**
 * From or To with suggestions (WF1). Only the answer to the latest text counts. A text left without a choice is
 * settled once its suggestions are there: an exact code is chosen, or accepted when suggestions fail; anything else
 * is an error. Meanwhile the field shows none.
 */
@Component({
  selector: 'sr-airport-field',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [LiveRegion, MatAutocompleteModule, MatFormFieldModule, MatInputModule],
  template: `
    <mat-form-field subscriptSizing="dynamic">
      <mat-label>{{ label() }}</mat-label>
      <input
        #input
        matInput
        type="text"
        maxlength="60"
        spellcheck="false"
        [attr.data-testid]="testId()"
        [value]="value().text"
        [matAutocomplete]="list"
        (input)="typed(input.value)"
        (focus)="leftWithPanelOpen = false"
        (blur)="left()"
      />
      <mat-autocomplete
        #list
        [displayWith]="chosenText"
        (optionSelected)="choose($event.option.value)"
        (closed)="panelClosed()"
      >
        @if (searching()) {
          <mat-option disabled data-testid="airport-searching">Searching airports...</mat-option>
        }
        @for (airport of options(); track airport.iataCode) {
          <mat-option [value]="airport" data-testid="airport-option">
            {{ airport.city }} - {{ airport.name }} ({{ airport.iataCode }}), {{ airport.country }}
          </mat-option>
        }
      </mat-autocomplete>
      @if (hint(); as text) {
        <mat-hint>{{ text }}</mat-hint>
      }
      @if (error(); as text) {
        <mat-error>{{ text }}</mat-error>
      }
    </mat-form-field>
    <sr-live-region [text]="found()" />
  `,
  styles: `
    :host,
    mat-form-field {
      display: block;
      width: 100%;
    }
  `,
})
export class AirportField implements FormValueControl<AirportEntry> {
  readonly label = input.required<'From' | 'To'>();
  readonly value = model<AirportEntry>(NO_AIRPORT);
  readonly errors = input<readonly ValidationError.WithOptionalFieldTree[]>([]);
  readonly touched = input(false);
  readonly touch = output();

  private readonly airports = inject(AirportsService);
  private readonly element = viewChild.required<string, ElementRef<HTMLInputElement>>('input', {
    read: ElementRef,
  });
  private readonly matInput = viewChild.required(MatInput);
  private readonly list = viewChild.required(MatAutocomplete);

  private readonly suggestions = signal<Suggestions | null>(null);
  private readonly editing = signal(false);
  private readonly settling = signal(false);
  private asking: Subscription | null = null;
  private waitingForSettled: (() => void)[] = [];
  protected leftWithPanelOpen = false;

  protected readonly testId = computed(() => `airport-${this.label().toLowerCase()}`);
  protected readonly searching = computed(() => this.suggestions()?.state === 'asking');
  protected readonly options = computed<readonly Airport[]>(() => {
    const state = this.suggestions()?.state;
    return typeof state === 'object' && state.kind === 'options' ? state.airports : [];
  });

  /** M1 or M2. Material's message area under the field announces it, so the live region does not. */
  protected readonly hint = computed(() => {
    const suggestions = this.suggestions();
    if (typeof suggestions?.state !== 'object') {
      return null;
    }
    switch (suggestions.state.kind) {
      case 'none':
        return `No airports match '${suggestions.text}'.`;
      case 'unavailable':
        return 'Airport suggestions unavailable. Type the 3-letter code.';
      case 'options':
        return null;
    }
  });

  protected readonly found = computed(() => {
    const count = this.settling() ? 0 : this.options().length;
    return count === 0 ? '' : count === 1 ? '1 airport found' : `${count} airports found`;
  });

  protected readonly error = computed(() => {
    const [first] = this.errors();
    if (!first || this.editing() || this.settling()) {
      return null;
    }
    // Two chosen airports that are equal are wrong at once, not only after leaving the field (M3).
    if (!this.touched() && first.kind !== 'same-airport') {
      return null;
    }
    const state = this.suggestions()?.state;
    const unavailable = typeof state === 'object' && state.kind === 'unavailable';
    return [first.message, unavailable && !this.value().code ? this.hint() : null]
      .filter(Boolean)
      .join(' ');
  });

  private readonly matcher = {
    isErrorState: () => this.error() !== null,
    isSignalErrorState: () => this.error() !== null,
  };

  constructor() {
    // Set here and not in the template: the first message can be there before the template gives its inputs.
    effect(() => {
      this.error();
      const input = this.matInput();
      input.errorStateMatcher = this.matcher;
      input.updateErrorState();
    });
    effect(() => {
      if (this.value().given) {
        untracked(() => void this.settle());
      }
    });
    inject(DestroyRef).onDestroy(() => {
      this.asking?.unsubscribe();
      this.resolveWaiting();
    });
  }

  focus(): void {
    this.element().nativeElement.focus();
  }

  /**
   * Settles the text as when the traveler leaves the field; done once its suggestions are there. "Search flights"
   * and the swap wait for it.
   */
  settle(): Promise<void> {
    const text = this.value().text.trim();
    if (this.value().code === null && text.length >= MIN_LENGTH && !this.answerFor(text)) {
      this.settling.set(true);
      if (this.suggestions()?.text !== text) {
        this.ask(text, 0);
      }
      return new Promise((resolve) => this.waitingForSettled.push(resolve));
    }
    this.finish();
    return Promise.resolve();
  }

  /**
   * The form starts again with other values: what the field knew about its old text no longer counts. The search for
   * the name of a given code can already run at this point, so it starts again too.
   */
  reset(): void {
    this.replaceSuggestions(null);
    this.settling.set(false);
    this.resolveWaiting();
    if (this.value().given) {
      void this.settle();
    }
  }

  /** For the swap, together with the values: an answer belongs to its text, not to the field. */
  swapSuggestions(other: AirportField): void {
    const mine = this.suggestions();
    this.replaceSuggestions(other.suggestions());
    other.replaceSuggestions(mine);
  }

  protected chosenText(this: void, airport: Airport | null): string {
    return airport ? `${airport.city} (${airport.iataCode})` : '';
  }

  protected typed(entered: string): void {
    this.value.set({ text: entered, code: null });
    this.editing.set(true);
    const text = entered.trim();
    if (text.length >= MIN_LENGTH) {
      this.settling.set(this.waitingForSettled.length > 0);
      this.ask(text, SUGGESTIONS_DELAY_MS);
      return;
    }
    this.asking?.unsubscribe();
    this.suggestions.set(null);
    if (this.waitingForSettled.length > 0) {
      this.finish();
    }
  }

  protected choose(airport: Airport): void {
    this.asking?.unsubscribe();
    this.suggestions.set(null);
    this.value.set({ text: this.chosenText(airport), code: airport.iataCode });
    this.editing.set(false);
  }

  /** While the panel is open, a press on an option also takes the focus: the choice comes first. */
  protected left(): void {
    if (this.list().isOpen) {
      this.leftWithPanelOpen = true;
    } else {
      void this.settle();
    }
  }

  protected panelClosed(): void {
    if (this.leftWithPanelOpen) {
      this.leftWithPanelOpen = false;
      void this.settle();
    }
  }

  /** Only a finished answer is taken over; a text without one is asked again when it is settled. */
  private replaceSuggestions(suggestions: Suggestions | null): void {
    this.asking?.unsubscribe();
    this.suggestions.set(typeof suggestions?.state === 'object' ? suggestions : null);
    this.editing.set(false);
  }

  private ask(text: string, delay: number): void {
    this.asking?.unsubscribe();
    this.suggestions.set({ text, state: 'waiting' });
    this.asking = timer(delay)
      .pipe(
        tap(() => this.suggestions.set({ text, state: 'asking' })),
        switchMap(() => this.airports.suggest(text)),
      )
      .subscribe((outcome) => {
        this.suggestions.set({ text, state: outcome });
        if (this.settling()) {
          this.finish();
        }
      });
  }

  private answerFor(text: string): AirportsOutcome | null {
    const suggestions = this.suggestions();
    return suggestions?.text === text && typeof suggestions.state === 'object'
      ? suggestions.state
      : null;
  }

  /** The table of WF1 step 6. */
  private finish(): void {
    const { text, code } = this.value();
    if (code === null) {
      const typedCode = readAirportCode(text);
      const outcome = this.answerFor(text.trim());
      const airport = typedCode && outcome ? airportWithCode(outcome, typedCode) : null;
      if (airport) {
        this.choose(airport);
      } else {
        const accepted = outcome?.kind === 'unavailable' ? typedCode : null;
        this.value.set({ text: accepted ?? text, code: accepted });
      }
    }
    this.editing.set(false);
    this.settling.set(false);
    this.touch.emit();
    this.resolveWaiting();
  }

  private resolveWaiting(): void {
    const waiting = this.waitingForSettled;
    this.waitingForSettled = [];
    waiting.forEach((resolve) => resolve());
  }
}
