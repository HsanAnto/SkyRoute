import { anOffer, LINK } from '../../testing/answers';
import { acceptedLink, bookingLinkPath, bookingWay } from './booking-links';

describe('acceptedLink (R7)', () => {
  it('accepts an https address', () => {
    expect(acceptedLink(LINK)).toBe(LINK);
  });

  it.each([
    ['http', 'http://www.example.com/book'],
    ['a script', 'javascript:alert(1)'],
    ['a script in other clothes', ' JaVaScRiPt:alert(1)'],
    ['data', 'data:text/html,x'],
    ['a user name', 'https://ignav@www.example.com/'],
    ['a password', 'https://a:b@www.example.com/'],
    ['no scheme', 'www.example.com/book'],
    ['only a path', '/book'],
    ['no host', 'https://'],
    ['an empty text', ''],
    ['no text', undefined],
  ])('refuses %s', (_case, link) => {
    expect(acceptedLink(link)).toBeNull();
  });

  it('accepts 2048 characters and refuses one more', () => {
    const start = 'https://www.example.com/';
    const longest = start + 'a'.repeat(2048 - start.length);

    expect(acceptedLink(longest)).toBe(longest);
    expect(acceptedLink(`${longest}a`)).toBeNull();
  });
});

describe('bookingLinkPath (NFR9.8)', () => {
  it('holds an ID with the characters of search-service, up to 512', () => {
    expect(bookingLinkPath('Ab_9-')).toBe('/api/v1/offers/Ab_9-/booking-link');
    expect(bookingLinkPath('a'.repeat(512))).not.toBeNull();
  });

  it.each(['', '../searches', 'a/b', 'a?b', 'a%2Fb', 'a b', 'é', 'a'.repeat(513)])(
    'refuses "%s"',
    (id) => {
      expect(bookingLinkPath(id)).toBeNull();
    },
  );
});

describe('bookingWay', () => {
  it('uses the link of the offer when it passes the check', () => {
    expect(bookingWay(anOffer({ bookingLink: LINK }))).toEqual({ kind: 'link', link: LINK });
  });

  it('asks for the link when the offer says so', () => {
    expect(bookingWay(anOffer())).toEqual({ kind: 'on-request' });
  });

  it.each([
    ['no link and none on request', anOffer({ bookingLinkOnRequest: undefined })],
    [
      'a link that is refused',
      anOffer({ bookingLinkOnRequest: undefined, bookingLink: 'http://x.example' }),
    ],
    ['an ID that cannot be sent', anOffer({ offerId: 'a/b' })],
  ])('has no way with %s', (_case, offer) => {
    expect(bookingWay(offer)).toEqual({ kind: 'none' });
  });
});
