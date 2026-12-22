import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  linkedSignal,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { map } from 'rxjs';
import { TODAY } from '../../shared/format/today';
import { openedFirst } from '../../shared/navigation/opened-first';
import { Notice } from '../../shared/notice/notice';
import { Refusal } from '../../shared/search/refusal';
import { readAddress, toAddress } from '../../shared/search/search-address';
import { Search } from '../../shared/search/search.model';
import { SearchForm } from '../search-form/search-form';
import { withRefused } from './form-start';

const CHECK_FIELDS = 'Some details of this search need another look. Check the marked fields.'; // M32
const NOT_ACCEPTED = 'The search was not accepted. Check the form and try again.'; // M33

interface PageNotice {
  readonly text: string;
  readonly reference: string | null;
}

/**
 * S1. The form starts with the search in the page address, if there is one (WF3), and a valid search opens the
 * results page.
 */
@Component({
  selector: 'sr-search-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Notice, SearchForm],
  template: `
    <h1 #heading tabindex="-1">Find the best flight price across airlines and travel sites</h1>
    @if (notice(); as shown) {
      <sr-notice
        kind="error"
        data-testid="search-notice"
        [text]="shown.text"
        [reference]="shown.reference"
      />
    }
    <sr-search-form [start]="start()" (pressed)="pressed()" (submitted)="open($event)" />
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 1.5rem;
    }
    h1 {
      margin: 0;
      font: var(--mat-sys-headline-medium);
    }
  `,
})
export class SearchPage {
  private readonly router = inject(Router);
  private readonly today = inject(TODAY);
  private readonly heading = viewChild.required<ElementRef<HTMLElement>>('heading');
  private readonly noticeShown = viewChild(Notice);

  /** The address, with what the results page handed over in the same move. */
  private readonly opening = toSignal(
    inject(ActivatedRoute).queryParamMap.pipe(
      map((params) => {
        const info = this.router.currentNavigation()?.extras.info;
        return {
          reading: readAddress(params, this.today()),
          refusal: info instanceof Refusal ? info : null,
        };
      }),
    ),
    { requireSync: true },
  );

  protected readonly start = computed(() => {
    const { reading, refusal } = this.opening();
    return withRefused(reading, refusal?.fields ?? []);
  });

  protected readonly notice = linkedSignal<PageNotice | null>(() => {
    const { refusal } = this.opening();
    if (refusal?.fields.length === 0) {
      return { text: NOT_ACCEPTED, reference: refusal.correlationId };
    }
    return Object.keys(this.start().problems).length > 0
      ? { text: CHECK_FIELDS, reference: null }
      : null;
  });

  constructor() {
    const first = openedFirst();
    afterNextRender(() => {
      const notice = this.noticeShown();
      if (notice) {
        notice.focus();
      } else if (!first) {
        this.heading().nativeElement.focus();
      }
    });
  }

  /** The form checks everything again now, and shows what it finds at each field. */
  protected pressed(): void {
    this.notice.set(null);
  }

  protected open(search: Search): void {
    void this.router.navigate(['/results'], { queryParams: toAddress(search) });
  }
}
