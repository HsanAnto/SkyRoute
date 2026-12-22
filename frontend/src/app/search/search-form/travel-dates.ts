import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { FieldTree, FormField, ValidationError } from '@angular/forms/signals';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { CalendarDate } from '../../shared/search/calendar-date';
import { PROBLEM_TEXTS } from '../../shared/search/search-messages';
import { DayRange } from '../../shared/search/search-rules';
import { provideCalendarDates } from './calendar-date-adapter';

/** Depart, and Return for a round trip: typed or picked. Days outside R2 cannot be picked. */
@Component({
  selector: 'sr-travel-dates',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormField, MatDatepickerModule, MatFormFieldModule, MatInputModule],
  providers: provideCalendarDates(),
  template: `
    <mat-form-field subscriptSizing="dynamic">
      <mat-label>Depart</mat-label>
      <input
        matInput
        autocomplete="off"
        data-testid="depart"
        [formField]="depart()"
        [matDatepicker]="departPicker"
        [min]="days().first"
        [max]="days().last"
        (dateChange)="departChanged.emit()"
        (blur)="left.emit()"
      />
      <mat-datepicker-toggle
        matIconSuffix
        aria-label="Choose the departure date"
        data-testid="depart-calendar"
        [for]="departPicker"
      />
      <mat-datepicker #departPicker />
      @if (departError(); as text) {
        <mat-error>{{ text }}</mat-error>
      }
    </mat-form-field>
    @if (roundTrip()) {
      <mat-form-field subscriptSizing="dynamic">
        <mat-label>Return</mat-label>
        <input
          matInput
          autocomplete="off"
          data-testid="return"
          [formField]="return()"
          [matDatepicker]="returnPicker"
          [min]="depart()().value() ?? days().first"
          (blur)="left.emit()"
        />
        <mat-datepicker-toggle
          matIconSuffix
          aria-label="Choose the return date"
          data-testid="return-calendar"
          [for]="returnPicker"
        />
        <mat-datepicker #returnPicker [startAt]="return()().value() ?? depart()().value()" />
        @if (returnError(); as text) {
          <mat-error>{{ text }}</mat-error>
        }
      </mat-form-field>
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-wrap: wrap;
      gap: 1rem;
    }
    mat-form-field {
      flex: 1 1 12rem;
      min-width: 0;
    }
  `,
})
export class TravelDates {
  readonly depart = input.required<FieldTree<CalendarDate | null>>();
  readonly return = input.required<FieldTree<CalendarDate | null>>();
  readonly roundTrip = input.required<boolean>();
  readonly days = input.required<DayRange>();
  readonly departChanged = output();
  /** One of the fields was left, so it is checked now. */
  readonly left = output();

  protected readonly departError = computed(() => dateError(this.depart()().errors()));
  protected readonly returnError = computed(() => dateError(this.return()().errors()));
}

/** Material reports a text it cannot read; every other message comes from the rules of the form. */
function dateError(errors: readonly ValidationError[]): string | null {
  return errors.some((error) => error.kind === 'matDatepickerParse')
    ? PROBLEM_TEXTS['unreadable-date']
    : (errors.find((error) => error.message)?.message ?? null);
}
