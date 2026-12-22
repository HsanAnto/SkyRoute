import { Observable } from 'rxjs';
import { SearchOutcome, SearchService } from '../app/results/search.service';
import { Offer, Search } from '../app/shared/search/search.model';

/** Notes each search, and answers when the test says so. */
export class FakeSearches implements Pick<SearchService, 'search'> {
  readonly asked: { search: Search; answer: (outcome: SearchOutcome) => void; dropped: boolean }[] =
    [];

  search(search: Search): Observable<SearchOutcome> {
    return new Observable((subscriber) => {
      let answered = false;
      const asked = {
        search,
        dropped: false,
        answer: (outcome: SearchOutcome) => {
          answered = true;
          subscriber.next(outcome);
          subscriber.complete();
        },
      };
      this.asked.push(asked);
      return () => (asked.dropped = !answered);
    });
  }

  answer(outcome: SearchOutcome): void {
    this.asked.at(-1)?.answer(outcome);
  }

  found(offers: readonly Offer[]): void {
    this.answer({ kind: 'offers', offers });
  }
}
