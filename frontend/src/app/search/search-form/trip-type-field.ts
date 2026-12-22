import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { FieldTree, FormField } from '@angular/forms/signals';
import { MatRadioModule } from '@angular/material/radio';

export type TripType = 'one-way' | 'round-trip';

@Component({
  selector: 'sr-trip-type-field',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormField, MatRadioModule],
  template: `
    <mat-radio-group aria-label="Trip type" data-testid="trip-type" [formField]="field()">
      <mat-radio-button value="one-way" data-testid="trip-one-way">One way</mat-radio-button>
      <mat-radio-button value="round-trip" data-testid="trip-round-trip">
        Round trip
      </mat-radio-button>
    </mat-radio-group>
  `,
  styles: `
    mat-radio-group {
      display: flex;
      flex-wrap: wrap;
      gap: 0 1rem;
    }
  `,
})
export class TripTypeField {
  readonly field = input.required<FieldTree<TripType>>();
}
