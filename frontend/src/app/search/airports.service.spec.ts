import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { BOGOTA, MADRID } from '../../testing/answers';
import { GATEWAY, provideTestApi, testApi } from '../../testing/api';
import { AirportsService, airportWithCode } from './airports.service';

describe('AirportsService', () => {
  let service: AirportsService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: provideTestApi() });
    service = TestBed.inject(AirportsService);
    http = testApi();
  });
  afterEach(() => http.verify());

  function suggest(answer: unknown, status = 200): unknown {
    let outcome: unknown;
    service.suggest('bog').subscribe((value) => (outcome = value));
    http
      .expectOne(`${GATEWAY}/api/v1/airports?query=bog`)
      .flush(answer as object, { status, statusText: 'x' });
    return outcome;
  }

  it('gives the airports in the order received', () => {
    expect(suggest([MADRID, BOGOTA])).toEqual({ kind: 'options', airports: [MADRID, BOGOTA] });
  });

  it('gives none for an empty answer', () => {
    expect(suggest([])).toEqual({ kind: 'none' });
  });

  it.each([
    ['an error', { type: '/problems/service-unavailable' }, 503],
    ['an answer that is no list', { airports: [] }, 200],
    ['a list with nothing usable', [{ iataCode: 'bog' }, null], 200],
  ])('is unavailable after %s', (_case, answer, status) => {
    expect(suggest(answer, status)).toEqual({ kind: 'unavailable' });
  });

  it('leaves out an entry without its parts and shows at most 10', () => {
    const many = Array.from({ length: 12 }, () => BOGOTA);

    expect(suggest([{ iataCode: 'MDE' }, ...many])).toEqual({
      kind: 'options',
      airports: many.slice(0, 10),
    });
  });

  it('finds one airport by its exact code', () => {
    const outcome = { kind: 'options', airports: [MADRID, BOGOTA] } as const;

    expect(airportWithCode(outcome, 'BOG')).toBe(BOGOTA);
    expect(airportWithCode(outcome, 'BO')).toBeNull();
    expect(airportWithCode({ kind: 'none' }, 'BOG')).toBeNull();
    expect(airportWithCode({ kind: 'unavailable' }, 'BOG')).toBeNull();
  });
});
