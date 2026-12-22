import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { FieldTree, FormField } from '@angular/forms/signals';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { Cabin, CABINS, CURRENCIES, Currency } from '../../shared/search/search.model';

const STYLES = `
  :host,
  mat-form-field {
    display: block;
    width: 100%;
  }
`;

/** The list offers only valid values, so its one message is a hint: M31, after a value from the address was wrong. */
@Component({
  selector: 'sr-cabin-field',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormField, MatFormFieldModule, MatSelectModule],
  template: `
    <mat-form-field subscriptSizing="dynamic">
      <mat-label>Cabin</mat-label>
      <mat-select data-testid="cabin" [formField]="field()">
        @for (cabin of cabins; track cabin.value) {
          <mat-option [value]="cabin.value">{{ cabin.label }}</mat-option>
        }
      </mat-select>
      @if (hint(); as text) {
        <mat-hint>{{ text }}</mat-hint>
      }
    </mat-form-field>
  `,
  styles: STYLES,
})
export class CabinField {
  readonly field = input.required<FieldTree<Cabin>>();
  readonly hint = input<string | null>(null);
  protected readonly cabins = CABINS;
}

@Component({
  selector: 'sr-currency-field',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormField, MatFormFieldModule, MatSelectModule],
  template: `
    <mat-form-field subscriptSizing="dynamic">
      <mat-label>Currency</mat-label>
      <mat-select data-testid="currency" [formField]="field()">
        @for (currency of currencies; track currency) {
          <mat-option [value]="currency">{{ currency }}</mat-option>
        }
      </mat-select>
      @if (hint(); as text) {
        <mat-hint>{{ text }}</mat-hint>
      }
    </mat-form-field>
  `,
  styles: STYLES,
})
export class CurrencyField {
  readonly field = input.required<FieldTree<Currency>>();
  readonly hint = input<string | null>(null);
  protected readonly currencies = CURRENCIES;
}
