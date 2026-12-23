import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { aProblem, anOffer, CORRELATION_ID, LINK } from '../../testing/answers';
import { GATEWAY, provideTestApi, testApi } from '../../testing/api';
import { fakeTab, stubWindowOpen } from '../../testing/fake-tab';
import { API_TIMEOUT_MS } from '../core/api-client';
import { BookingLinkService } from './booking-link.service';

const URL = `${GATEWAY}/api/v1/offers/offer-1/booking-link`;
const WITH_LINK = { available: true, bookingLink: LINK };

describe('BookingLinkService', () => {
  let service: BookingLinkService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: provideTestApi() });
    service = TestBed.inject(BookingLinkService);
    http = testApi();
  });
  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  function answer(body: unknown, status = 200, url = URL): void {
    http.expectOne(url).flush(body as object, {
      status,
      statusText: 'x',
      headers: { 'X-Correlation-Id': CORRELATION_ID },
    });
  }

  it('opens the tab in the press, cuts its way back and writes in it before asking', () => {
    const tab = fakeTab();
    const open = stubWindowOpen(tab);

    service.book(anOffer());

    expect(open).toHaveBeenCalledExactlyOnceWith('', '_blank');
    expect(tab.opener).toBeNull();
    expect(tab.document.title).toBe('SkyRoute');
    expect(tab.document.documentElement.lang).toBe('en');
    expect(tab.document.body.textContent).toBe(
      'Getting your link from Ignav... If nothing happens, close this tab and press the button again.',
    );
    expect(service.stateOf('offer-1')).toEqual({ kind: 'looking-up' });
    const request = http.expectOne(URL);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toBeNull();
  });

  it('sends the tab to the link and forgets both', () => {
    const tab = fakeTab();
    stubWindowOpen(tab);

    service.book(anOffer());
    answer(WITH_LINK);

    expect(tab.location.replace).toHaveBeenCalledExactlyOnceWith(LINK);
    expect(tab.close).not.toHaveBeenCalled();
    expect(service.stateOf('offer-1')).toEqual({ kind: 'ready' });
  });

  it.each([
    ['no link exists', { available: false }, 200, { kind: 'unavailable' }],
    [
      'the link is refused',
      { available: true, bookingLink: 'http://x.example' },
      200,
      { kind: 'unavailable' },
    ],
    ['the offer is gone', aProblem(410, '/problems/offer-unavailable'), 410, { kind: 'expired' }],
    ['the offer is unknown', aProblem(404, '/problems/not-found'), 404, { kind: 'expired' }],
    [
      'links are paused',
      aProblem(503, '/problems/provider-paused'),
      503,
      { kind: 'problem', reason: 'paused' },
    ],
    [
      'the lookup failed',
      aProblem(503, '/problems/no-provider-available'),
      503,
      { kind: 'problem', reason: 'failed' },
    ],
    [
      'the answer has another status',
      aProblem(500, 'about:blank'),
      500,
      { kind: 'problem', reason: 'failed' },
    ],
    ['the answer cannot be read', { link: LINK }, 200, { kind: 'problem', reason: 'failed' }],
    ['the link is missing', { available: true }, 200, { kind: 'problem', reason: 'failed' }],
  ])('closes the tab when %s', (_case, body, status, state) => {
    const tab = fakeTab();
    stubWindowOpen(tab);

    service.book(anOffer());
    answer(body, status);

    expect(tab.close).toHaveBeenCalledOnce();
    expect(tab.location.replace).not.toHaveBeenCalled();
    const reference = state.kind === 'unavailable' ? {} : { correlationId: CORRELATION_ID };
    expect(service.stateOf('offer-1')).toEqual({ ...state, ...reference });
  });

  it('closes the tab after 15 s with no answer, or with no network', () => {
    vi.useFakeTimers();
    const tabs = [fakeTab(), fakeTab()];
    stubWindowOpen(...tabs);

    service.book(anOffer());
    http.expectOne(URL);
    vi.advanceTimersByTime(API_TIMEOUT_MS);
    expect(service.stateOf('offer-1')).toMatchObject({ kind: 'problem', reason: 'failed' });

    service.book(anOffer());
    http.expectOne(URL).error(new ProgressEvent('error'), { status: 0 });
    expect(service.stateOf('offer-1')).toMatchObject({ kind: 'problem', reason: 'failed' });
    tabs.forEach((tab) => expect(tab.closed).toBe(true));
  });

  it('shows the link when the browser blocked the tab', () => {
    stubWindowOpen(null);

    service.book(anOffer());
    answer(WITH_LINK);

    expect(service.stateOf('offer-1')).toEqual({ kind: 'link-shown', link: LINK });
  });

  it('shows the link when the traveler closed the tab, and opens no second one', () => {
    const tab = fakeTab();
    const open = stubWindowOpen(tab);

    service.book(anOffer());
    tab.closed = true;
    answer(WITH_LINK);

    expect(service.stateOf('offer-1')).toEqual({ kind: 'link-shown', link: LINK });
    expect(tab.location.replace).not.toHaveBeenCalled();
    expect(open).toHaveBeenCalledOnce();
  });

  it('makes no call and opens no tab for an ID with other characters', () => {
    const open = stubWindowOpen();

    service.book(anOffer({ offerId: '../searches' }));

    expect(open).not.toHaveBeenCalled();
    expect(service.stateOf('../searches')).toEqual({ kind: 'unavailable' });
  });

  it('makes one request for a card pressed twice, and a new one for a later press', () => {
    const open = stubWindowOpen(fakeTab(), fakeTab());

    service.book(anOffer());
    service.book(anOffer());
    expect(open).toHaveBeenCalledTimes(1);
    answer(WITH_LINK);

    service.book(anOffer());
    expect(open).toHaveBeenCalledTimes(2);
    answer(WITH_LINK);
  });

  it('runs two lookups at once, each with its own tab and state', () => {
    const [first, second] = [fakeTab(), fakeTab()];
    stubWindowOpen(first, second);

    service.book(anOffer());
    service.book(anOffer({ offerId: 'offer-2' }));
    answer({ available: false }, 200, `${GATEWAY}/api/v1/offers/offer-2/booking-link`);

    expect(second.closed).toBe(true);
    expect(first.closed).toBe(false);
    expect(service.stateOf('offer-1')).toEqual({ kind: 'looking-up' });
    answer(WITH_LINK);
    expect(first.location.replace).toHaveBeenCalledWith(LINK);
    expect(service.stateOf('offer-2')).toEqual({ kind: 'unavailable' });
  });

  it('ends a lookup whose card is gone, without showing its state on a newer card', () => {
    const [first, second] = [fakeTab(), fakeTab()];
    stubWindowOpen(first, second);

    service.book(anOffer());
    const old = http.expectOne(URL);
    service.clear();
    expect(service.stateOf('offer-1')).toEqual({ kind: 'ready' });
    service.book(anOffer());
    old.flush({ available: false });

    expect(first.closed).toBe(true);
    expect(service.stateOf('offer-1')).toEqual({ kind: 'looking-up' });
    answer(WITH_LINK);
    expect(second.location.replace).toHaveBeenCalledWith(LINK);
  });

  it('still goes to the link when the tab does not accept its text', () => {
    vi.spyOn(console, 'debug').mockImplementation(() => undefined);
    const tab = fakeTab();
    Object.defineProperty(tab, 'document', {
      get: () => {
        throw new Error('no document');
      },
    });
    stubWindowOpen(tab);

    service.book(anOffer());
    answer(WITH_LINK);

    expect(tab.opener).toBeNull();
    expect(tab.location.replace).toHaveBeenCalledWith(LINK);
  });
});
