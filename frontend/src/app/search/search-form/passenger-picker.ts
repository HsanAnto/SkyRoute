import { CdkTrapFocus } from '@angular/cdk/a11y';
import { BreakpointObserver } from '@angular/cdk/layout';
import { CdkConnectedOverlay, CdkOverlayOrigin } from '@angular/cdk/overlay';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  ElementRef,
  inject,
  input,
  model,
  output,
  signal,
  TemplateRef,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormValueControl, ValidationError } from '@angular/forms/signals';
import { MatBottomSheet, MatBottomSheetRef } from '@angular/material/bottom-sheet';
import { MatButtonModule } from '@angular/material/button';
import { passengersText } from '../../shared/format/formats';
import { Passengers, STARTING_PASSENGERS } from '../../shared/search/search.model';
import { PassengerPanel } from './passenger-panel';

const MOBILE = '(max-width: 599.98px)';

/**
 * Shows "2 adults, 1 child" and opens the panel: a dialog under the field, or a bottom sheet on mobile. Tab stays
 * inside it, Escape and "Done" close it, and the focus comes back to this button.
 */
@Component({
  selector: 'sr-passenger-picker',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CdkConnectedOverlay, CdkOverlayOrigin, CdkTrapFocus, MatButtonModule, PassengerPanel],
  template: `
    <button
      #button
      #origin="cdkOverlayOrigin"
      class="field"
      type="button"
      cdkOverlayOrigin
      aria-haspopup="dialog"
      aria-describedby="passengers-message"
      data-testid="passengers"
      [class.wrong]="error()"
      [attr.aria-expanded]="open()"
      (click)="show()"
    >
      <span class="label">Passengers</span>
      <span class="count">{{ text() }}</span>
    </button>
    <p id="passengers-message" aria-live="polite" [class.wrong]="error()">
      {{ error() ?? hint() ?? '' }}
    </p>

    <ng-template
      cdkConnectedOverlay
      cdkConnectedOverlayHasBackdrop
      cdkConnectedOverlayBackdropClass="cdk-overlay-transparent-backdrop"
      [cdkConnectedOverlayOrigin]="origin"
      [cdkConnectedOverlayOpen]="overlayOpen()"
      (backdropClick)="close()"
      (detach)="close()"
    >
      <div
        class="dialog"
        role="dialog"
        aria-label="Passengers"
        cdkTrapFocus
        cdkTrapFocusAutoCapture
      >
        <sr-passenger-panel [value]="value()" (valueChange)="value.set($event)" (done)="close()" />
      </div>
    </ng-template>
    <ng-template #sheetContent>
      <sr-passenger-panel [value]="value()" (valueChange)="value.set($event)" (done)="close()" />
    </ng-template>
  `,
  styles: `
    :host {
      display: block;
    }
    .field {
      position: relative;
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      justify-content: center;
      box-sizing: border-box;
      width: 100%;
      min-height: 3.5rem;
      padding: 0.5rem 1rem;
      border: none;
      border-bottom: 1px solid var(--mat-sys-on-surface-variant);
      border-radius: var(--mat-sys-corner-extra-small-top);
      background: var(--mat-sys-surface-variant);
      color: var(--mat-sys-on-surface);
      text-align: start;
      cursor: pointer;
    }
    /* The arrow of a list, as on the fields beside it. */
    .field::after {
      content: '';
      position: absolute;
      inset-inline-end: 1rem;
      top: calc(50% - 2.5px);
      border: 5px solid transparent;
      border-top-color: var(--mat-sys-on-surface-variant);
    }
    .field:focus-visible {
      outline: 2px solid var(--mat-sys-primary);
    }
    .field.wrong {
      border-color: var(--mat-sys-error);
    }
    .label {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .count {
      font: var(--mat-sys-body-large);
    }
    p {
      margin: 0;
      padding: 0 1rem;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    p.wrong {
      color: var(--mat-sys-error);
    }
    .dialog {
      width: min(22rem, calc(100vw - 2rem));
      border: 1px solid var(--mat-sys-outline);
      border-radius: var(--sr-card-radius);
      background: var(--mat-sys-surface);
      color: var(--mat-sys-on-surface);
      box-shadow: var(--mat-sys-level3);
    }
  `,
})
export class PassengerPicker implements FormValueControl<Passengers> {
  readonly value = model<Passengers>(STARTING_PASSENGERS);
  readonly errors = input<readonly ValidationError.WithOptionalFieldTree[]>([]);
  readonly touched = input(false);
  readonly touch = output();
  /** M31, after the counts in the address were wrong. */
  readonly hint = input<string | null>(null);

  private readonly destroyRef = inject(DestroyRef);
  private readonly breakpoints = inject(BreakpointObserver);
  private readonly sheets = inject(MatBottomSheet);
  private readonly button = viewChild.required<ElementRef<HTMLButtonElement>>('button');
  private readonly sheetContent = viewChild.required<TemplateRef<unknown>>('sheetContent');

  private readonly sheet = signal<MatBottomSheetRef | null>(null);
  protected readonly overlayOpen = signal(false);
  protected readonly open = computed(() => this.overlayOpen() || this.sheet() !== null);
  protected readonly text = computed(() => passengersText(this.value()));
  protected readonly error = computed(() =>
    this.touched() ? (this.errors()[0]?.message ?? null) : null,
  );

  constructor() {
    this.destroyRef.onDestroy(() => this.sheet()?.dismiss());
  }

  focus(): void {
    this.button().nativeElement.focus();
  }

  protected show(): void {
    if (!this.breakpoints.isMatched(MOBILE)) {
      this.overlayOpen.set(true);
      return;
    }
    const sheet = this.sheets.open(this.sheetContent(), {
      ariaLabel: 'Passengers',
      autoFocus: '[cdkFocusInitial]',
      restoreFocus: true,
    });
    this.sheet.set(sheet);
    sheet
      .afterDismissed()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => {
        this.sheet.set(null);
        this.touch.emit();
      });
  }

  protected close(): void {
    this.sheet()?.dismiss();
    if (this.overlayOpen()) {
      this.overlayOpen.set(false);
      this.touch.emit();
    }
  }
}
