import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Icon } from '../../shared/icon/icon';
import { LiveRegion } from '../../shared/live-region/live-region';
import { PROBLEM_TEXTS } from '../../shared/search/search-messages';
import { PassengerKind, PassengerProblem, passengerStep } from '../../shared/search/search-rules';
import { Passengers } from '../../shared/search/search.model';

interface Kind {
  readonly key: PassengerKind;
  readonly title: string;
  readonly ages: string;
  readonly spoken: string;
  readonly one: string;
  readonly many: string;
}

const KINDS: readonly Kind[] = [
  {
    key: 'adults',
    title: 'Adults',
    ages: '12+',
    spoken: 'Adults, 12 and over',
    one: 'adult',
    many: 'adults',
  },
  {
    key: 'children',
    title: 'Children',
    ages: '2-11',
    spoken: 'Children, 2 to 11',
    one: 'child',
    many: 'children',
  },
  {
    key: 'infants',
    title: 'Infants',
    ages: "under 2, on an adult's lap",
    spoken: "Infants, under 2, on an adult's lap",
    one: 'infant',
    many: 'infants',
  },
];

const RULES: readonly PassengerProblem[] = ['no-adult', 'too-many', 'infant-without-adult'];

/**
 * Three steppers. A step that would break a rule is disabled and the rule is shown as text (R3). A disabled button
 * keeps the focus, so the keyboard position is not lost. The dialog around it is made by `PassengerPicker`.
 */
@Component({
  selector: 'sr-passenger-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon, LiveRegion, MatButtonModule],
  template: `
    @for (row of rows(); track row.kind.key) {
      <div class="row" role="group" [attr.aria-label]="row.kind.spoken">
        <span class="name">
          {{ row.kind.title }} <span class="ages">({{ row.kind.ages }})</span>
        </span>
        <button
          matIconButton
          type="button"
          disabledInteractive
          [disabled]="!row.minus.next"
          [attr.aria-label]="'Remove ' + row.kind.one"
          [attr.aria-describedby]="row.minus.problem ? ruleId(row.minus.problem) : null"
          [attr.cdkFocusInitial]="firstEnabled === row.kind.key + '-minus' ? '' : null"
          [attr.data-testid]="row.kind.key + '-minus'"
          (click)="change(row.kind, row.minus.next)"
        >
          <sr-icon name="minus" />
        </button>
        <span class="count" [attr.data-testid]="row.kind.key + '-count'">
          {{ value()[row.kind.key] }}
        </span>
        <button
          matIconButton
          type="button"
          disabledInteractive
          [disabled]="!row.plus.next"
          [attr.aria-label]="'Add ' + row.kind.one"
          [attr.aria-describedby]="row.plus.problem ? ruleId(row.plus.problem) : null"
          [attr.cdkFocusInitial]="firstEnabled === row.kind.key + '-plus' ? '' : null"
          [attr.data-testid]="row.kind.key + '-plus'"
          (click)="change(row.kind, row.plus.next)"
        >
          <sr-icon name="plus" />
        </button>
      </div>
    }
    <div class="bottom">
      <div class="rules">
        @for (rule of blocking(); track rule) {
          <p data-testid="passenger-rule" [id]="ruleId(rule)">{{ texts[rule] }}</p>
        }
      </div>
      <button matButton type="button" data-testid="passengers-done" (click)="done.emit()">
        Done
      </button>
    </div>
    <sr-live-region [text]="changed()" />
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
      padding: 1rem;
    }
    .row {
      display: flex;
      align-items: center;
      gap: 0.25rem;
      min-height: 3rem;
    }
    .name {
      flex: 1;
      font: var(--mat-sys-body-large);
    }
    .ages {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-medium);
    }
    .count {
      min-width: 1.5rem;
      text-align: center;
      font: var(--mat-sys-title-medium);
      font-variant-numeric: tabular-nums;
    }
    .bottom {
      display: flex;
      align-items: flex-end;
      gap: 1rem;
      margin-top: 0.5rem;
    }
    .rules {
      flex: 1;
      min-height: 2.5rem;
    }
    p {
      margin: 0;
    }
  `,
})
export class PassengerPanel {
  readonly value = input.required<Passengers>();
  readonly valueChange = output<Passengers>();
  readonly done = output();

  protected readonly texts = PROBLEM_TEXTS;
  protected readonly rows = computed(() =>
    KINDS.map((kind) => ({
      kind,
      minus: passengerStep(this.value(), kind.key, -1),
      plus: passengerStep(this.value(), kind.key, 1),
    })),
  );
  protected readonly blocking = computed(() => {
    const problems = this.rows().flatMap((row) => [row.minus.problem, row.plus.problem]);
    return RULES.filter((rule) => problems.includes(rule));
  });
  /** The new count of the last change, for example "2 adults". */
  protected readonly changed = signal('');
  private first: string | null = null;

  /** Where the focus starts: worked out once, when the panel opens. */
  protected get firstEnabled(): string {
    this.first ??= this.rows()
      .flatMap((row) => [
        { id: `${row.kind.key}-minus`, step: row.minus },
        { id: `${row.kind.key}-plus`, step: row.plus },
      ])
      .filter(({ step }) => step.next)[0].id;
    return this.first;
  }

  protected ruleId(rule: PassengerProblem): string {
    return `passenger-rule-${rule}`;
  }

  protected change(kind: Kind, next: Passengers | null): void {
    if (!next) {
      return;
    }
    const count = next[kind.key];
    this.valueChange.emit(next);
    this.changed.set(`${count} ${count === 1 ? kind.one : kind.many}`);
  }
}
