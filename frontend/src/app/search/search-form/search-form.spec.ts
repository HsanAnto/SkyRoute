import { render, screen, waitFor, within } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { Mock } from 'vitest';
import { BOGOTA, MADRID } from '../../../testing/answers';
import {
  FakeAirports,
  fromInput,
  GOOD_PARAMS,
  NOW,
  pressKey,
  provideFormFakes,
  startOf,
  toInput,
} from '../../../testing/search-form';
import { Search } from '../../shared/search/search.model';
import { FormStart, SearchForm } from './search-form';

const M30 = 'Choose an airport from the list.';
const FILLED = { ...GOOD_PARAMS };

describe('SearchForm', () => {
  let airports: FakeAirports;
  let submitted: Mock<(search: Search) => void>;
  let now: Date;

  beforeEach(() => {
    airports = new FakeAirports();
    submitted = vi.fn();
    now = NOW;
  });
  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  async function open(start: FormStart = startOf()) {
    const user = userEvent.setup();
    const view = await render(SearchForm, {
      inputs: { start },
      on: { submitted },
      providers: provideFormFakes(airports, () => now),
    });
    return { user, view };
  }

  /** With fake timers `user` moves the clock only when asked. */
  async function openWithClock() {
    vi.useFakeTimers();
    const user = userEvent.setup({ advanceTimers: (ms) => vi.advanceTimersByTime(ms) });
    await render(SearchForm, {
      inputs: { start: startOf() },
      providers: provideFormFakes(airports),
    });
    return user;
  }

  const send = () => screen.getByRole('button', { name: 'Search flights' });
  const passengers = () => screen.getByTestId('passengers');

  describe('airports (WF1)', () => {
    it('asks 250 ms after the last key, from 2 characters', async () => {
      const user = await openWithClock();

      await user.type(fromInput(), 'b');
      await vi.advanceTimersByTimeAsync(1000);
      expect(airports.asked).toEqual([]);

      await user.type(fromInput(), 'og');
      await vi.advanceTimersByTimeAsync(249);
      expect(airports.asked).toEqual([]);
      await vi.advanceTimersByTimeAsync(1);
      expect(airports.asked).toEqual(['bog']);
    });

    it('does not count spaces at the ends', async () => {
      const user = await openWithClock();

      await user.type(fromInput(), '  b ');
      await vi.advanceTimersByTimeAsync(1000);

      expect(airports.asked).toEqual([]);
    });

    it('shows that it is searching, then the options in the order received', async () => {
      const answer = airports.hold('bo');
      const { user } = await open();

      await user.type(fromInput(), 'bo');
      expect(await screen.findByRole('option', { name: 'Searching airports...' })).toHaveAttribute(
        'aria-disabled',
        'true',
      );
      answer.next({ kind: 'options', airports: [MADRID, BOGOTA] });

      const options = await screen.findAllByTestId('airport-option');
      expect(options.map((option) => option.textContent?.trim())).toEqual([
        'Madrid - Barajas (MAD), Spain',
        'Bogota - El Dorado (BOG), Colombia',
      ]);
      expect(screen.getByText('2 airports found')).toHaveAttribute('role', 'status');
    });

    it('fills the field with a picked option, and editing its text removes the choice', async () => {
      const { user } = await open();

      await user.type(fromInput(), 'bogo');
      await user.click(await screen.findByRole('option', { name: /El Dorado/ }));
      expect(fromInput()).toHaveValue('Bogota (BOG)');
      await user.tab();
      expect(screen.queryByText(M30)).toBeNull();

      await user.type(fromInput(), 'x');
      await user.tab();
      expect(await screen.findByText(M30)).toBeVisible();
    });

    it('drops an answer that arrives after a newer one', async () => {
      const early = airports.hold('bo');
      const late = airports.hold('mad');
      const { user } = await open();

      await user.type(fromInput(), 'bo');
      await waitFor(() => expect(airports.asked).toEqual(['bo']));
      await user.clear(fromInput());
      await user.type(fromInput(), 'mad');
      await waitFor(() => expect(airports.asked).toEqual(['bo', 'mad']));
      late.next({ kind: 'options', airports: [MADRID] });
      early.next({ kind: 'options', airports: [BOGOTA] });

      expect(await screen.findByRole('option', { name: /Barajas/ })).toBeVisible();
      expect(screen.queryByRole('option', { name: /El Dorado/ })).toBeNull();
    });

    it('says once that nothing matches, with the text typed as plain text', async () => {
      const { user } = await open();

      await user.type(fromInput(), '<b>zz</b>');

      expect(await screen.findByText("No airports match '<b>zz</b>'.")).toBeVisible();
      expect(screen.queryByText(/airports? found/)).toBeNull();
    });

    it('chooses an exact code left before its suggestions came, with no error meanwhile', async () => {
      const answer = airports.hold('bog');
      const { user } = await open();

      await user.type(fromInput(), 'bog');
      await user.tab();
      await waitFor(() => expect(airports.asked).toEqual(['bog']));
      expect(screen.queryByText(M30)).toBeNull();
      answer.next({ kind: 'options', airports: [MADRID, BOGOTA] });

      await waitFor(() => expect(fromInput()).toHaveValue('Bogota (BOG)'));
      expect(screen.queryByText(M30)).toBeNull();
    });

    it('accepts a code in capitals when suggestions fail, and asks again for the next text', async () => {
      airports.failing = true;
      const { user } = await open();

      await user.type(fromInput(), 'xyz');
      expect(
        await screen.findByText('Airport suggestions unavailable. Type the 3-letter code.'),
      ).toBeVisible();
      await user.tab();
      await waitFor(() => expect(fromInput()).toHaveValue('XYZ'));
      expect(screen.queryByText(M30)).toBeNull();

      airports.failing = false;
      await user.clear(fromInput());
      await user.type(fromInput(), 'mad');
      expect(await screen.findByRole('option', { name: /Barajas/ })).toBeVisible();
    });

    it.each([
      ['a code that is not in the answer', 'xyz', 'false'],
      ['a name that was not picked', 'bogota', 'true'],
      ['one character', 'b', 'false'],
    ])('shows an error after leaving %s', async (_case, text, listShown) => {
      const { user } = await open();

      await user.type(fromInput(), text);
      await waitFor(() => expect(airports.asked).toHaveLength(text.length > 1 ? 1 : 0));
      await waitFor(() => expect(fromInput()).toHaveAttribute('aria-expanded', listShown));
      pressKey('Escape');
      await user.tab();

      expect(await screen.findByText(M30)).toBeVisible();
      expect(fromInput()).toHaveAccessibleDescription(M30);
      expect(fromInput()).toHaveAttribute('aria-invalid', 'true');
    });

    it('keeps the help of a failure beside the error', async () => {
      airports.failing = true;
      const { user } = await open();

      await user.type(fromInput(), 'bogota');
      await screen.findByText(/suggestions unavailable/);
      await user.tab();

      expect(
        await screen.findByText(`${M30} Airport suggestions unavailable. Type the 3-letter code.`),
      ).toBeVisible();
    });

    it('refuses the same airport under To as soon as both are chosen', async () => {
      const { user } = await open(startOf({ ...FILLED, to: '' }));

      await user.type(toInput(), 'bog');
      await user.click(await screen.findByRole('option', { name: /El Dorado/ }));

      expect(await screen.findByText('Choose a different destination.')).toBeVisible();
      expect(toInput()).toHaveFocus();
    });

    it('swaps both, chosen or not, keeps the focus and announces the new values', async () => {
      const { user } = await open(startOf({ ...FILLED, to: '' }));
      await waitFor(() => expect(fromInput()).toHaveValue('Bogota (BOG)'));

      await user.click(screen.getByRole('button', { name: 'Swap From and To' }));

      await waitFor(() => expect(toInput()).toHaveValue('Bogota (BOG)'));
      expect(fromInput()).toHaveValue('');
      expect(screen.getByRole('button', { name: 'Swap From and To' })).toHaveFocus();
      expect(screen.getByText('From empty, To Bogota (BOG)')).toHaveAttribute('role', 'status');
    });

    it('swaps what a field says about its text together with the text', async () => {
      const { user } = await open(startOf({ ...FILLED, from: '' }));
      await waitFor(() => expect(toInput()).toHaveValue('Madrid (MAD)'));
      await user.type(fromInput(), 'zzzz');
      await screen.findByText("No airports match 'zzzz'.");

      await user.click(screen.getByRole('button', { name: 'Swap From and To' }));

      await waitFor(() => expect(fromInput()).toHaveValue('Madrid (MAD)'));
      expect(toInput()).toHaveValue('zzzz');
      expect(screen.queryByText(/No airports match/)).toBeNull();
      expect(fromInput()).not.toHaveAttribute('aria-invalid', 'true');
      expect(toInput()).toHaveAccessibleDescription(M30);
    });

    it('keeps the help of a failure with the text it belongs to after a swap', async () => {
      const { user } = await open(startOf({ ...FILLED, from: '' }));
      await waitFor(() => expect(toInput()).toHaveValue('Madrid (MAD)'));
      airports.failing = true;
      await user.type(fromInput(), 'bogota');
      await screen.findByText(/suggestions unavailable/);

      await user.click(screen.getByRole('button', { name: 'Swap From and To' }));

      await waitFor(() => expect(toInput()).toHaveValue('bogota'));
      expect(toInput()).toHaveAccessibleDescription(
        `${M30} Airport suggestions unavailable. Type the 3-letter code.`,
      );
      expect(screen.getAllByText(/suggestions unavailable/)).toHaveLength(1);
    });
  });

  describe('dates (R2)', () => {
    it('starts with a round trip, today and no return', async () => {
      await open();

      expect(screen.getByRole('radio', { name: 'Round trip' })).toBeChecked();
      expect(screen.getByTestId('depart')).toHaveValue('5 Jan 2027');
      expect(screen.getByTestId('return')).toHaveValue('');
      expect(passengers()).toHaveTextContent('1 adult');
      await waitFor(() => expect(screen.getByTestId('cabin')).toHaveTextContent('Economy'));
      expect(screen.getByTestId('currency')).toHaveTextContent('USD');
    });

    it.each([
      ['03/04/2027', 'Enter a date like 10 Mar 2027.'],
      ['31 Feb 2027', 'Enter a date like 10 Mar 2027.'],
      ['4 Jan 2027', 'Choose a date between today and 330 days from today.'],
      ['2 Dec 2027', 'Choose a date between today and 330 days from today.'],
    ])('explains what is wrong with a departure on "%s"', async (text, message) => {
      const { user } = await open();
      const depart = screen.getByTestId('depart');

      await user.clear(depart);
      await user.type(depart, text);
      await user.tab();

      expect(await screen.findByText(message)).toBeVisible();
      expect(depart).toHaveAccessibleDescription(message);
    });

    it('asks for a date that is missing', async () => {
      const { user } = await open();

      await user.clear(screen.getByTestId('depart'));
      await user.click(send());

      expect(await screen.findByText('Choose a departure date.')).toBeVisible();
      expect(screen.getByText('Choose a return date.')).toBeVisible();
    });

    it('checks a filled return again when the departure moves, and does not change it', async () => {
      const { user } = await open(startOf(FILLED));
      const depart = screen.getByTestId('depart');

      await user.clear(depart);
      await user.type(depart, '2027-03-25');
      await user.tab();

      expect(
        await screen.findByText('Return must be on or after the departure date.'),
      ).toBeVisible();
      expect(depart).toHaveValue('25 Mar 2027');
      expect(screen.getByTestId('return')).toHaveValue('24 Mar 2027');
    });

    it('cannot pick a day before today', async () => {
      const { user } = await open();

      await user.click(screen.getByRole('button', { name: 'Choose the departure date' }));

      expect(await screen.findByRole('button', { name: '4 Jan 2027' })).toHaveAttribute(
        'aria-disabled',
        'true',
      );
      await user.click(screen.getByRole('button', { name: '20 Jan 2027' }));
      expect(screen.getByTestId('depart')).toHaveValue('20 Jan 2027');
    });

    it('leaves the return out of a one-way search and keeps it for the way back', async () => {
      const { user } = await open(startOf(FILLED));

      await user.click(screen.getByRole('radio', { name: 'One way' }));
      expect(screen.queryByTestId('return')).toBeNull();
      await user.click(send());
      await waitFor(() =>
        expect(submitted).toHaveBeenCalledExactlyOnceWith(
          expect.objectContaining({ return: null, from: 'BOG', to: 'MAD' }),
        ),
      );

      await user.click(screen.getByRole('radio', { name: 'Round trip' }));
      expect(screen.getByTestId('return')).toHaveValue('24 Mar 2027');
    });

    it('refuses the old day on a page left open past midnight', async () => {
      const { user } = await open(startOf({ ...FILLED, depart: '2027-01-05' }));

      now = new Date(2027, 0, 6, 0, 1);
      await user.click(send());

      expect(
        await screen.findByText('Choose a date between today and 330 days from today.'),
      ).toBeVisible();
      expect(submitted).not.toHaveBeenCalled();
    });
  });

  describe('passengers (R3)', () => {
    async function openPanel(values: Record<string, string> = {}) {
      // jsdom draws nothing, and only what is drawn can get the first focus.
      vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([{}] as unknown as DOMRectList);
      const { user } = await open(startOf({ ...FILLED, ...values }));
      await user.click(passengers());
      const panel = within(await screen.findByRole('dialog', { name: 'Passengers' }));
      return { user, panel };
    }

    it('starts on the first step that is possible, says each new count, and gives the focus back', async () => {
      const { user, panel } = await openPanel();
      const add = panel.getByRole('button', { name: 'Add adult' });
      await waitFor(() => expect(add).toHaveFocus());

      await user.click(add);
      expect(panel.getByText('2 adults')).toHaveAttribute('role', 'status');
      await user.click(panel.getByRole('button', { name: 'Add child' }));
      expect(panel.getByText('1 child')).toHaveAttribute('role', 'status');
      expect(passengers()).toHaveTextContent('2 adults, 1 child');

      pressKey('Escape');
      await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
      expect(passengers()).toHaveFocus();
    });

    it.each([
      ['Remove adult', {}, 'At least 1 adult.'],
      ['Add child', { adults: '9' }, 'Up to 9 passengers.'],
      ['Add infant', { infants: '1' }, 'Each infant needs an adult.'],
    ])('disables "%s" at its limit and shows the rule', async (name, values, rule) => {
      const { user, panel } = await openPanel(values);
      const before = passengers().textContent;
      const button = panel.getByRole('button', { name });

      expect(button).toHaveAttribute('aria-disabled', 'true');
      expect(button).toHaveAccessibleDescription(rule);
      expect(panel.getByText(rule)).toBeVisible();
      await user.click(button);
      expect(passengers().textContent).toBe(before);
    });

    it('keeps the focus on a button that becomes disabled', async () => {
      const { user, panel } = await openPanel({ adults: '2' });
      const remove = panel.getByRole('button', { name: 'Remove adult' });

      await user.click(remove);

      expect(remove).toHaveAttribute('aria-disabled', 'true');
      expect(remove).toHaveFocus();
    });

    it('opens as a bottom sheet on mobile and closes with "Done"', async () => {
      vi.stubGlobal('matchMedia', (query: string) => ({
        matches: query.includes('599.98'),
        media: query,
        addListener: () => undefined,
        removeListener: () => undefined,
        addEventListener: () => undefined,
        removeEventListener: () => undefined,
      }));
      const { user, panel } = await openPanel();

      expect(document.querySelector('mat-bottom-sheet-container')).not.toBeNull();
      await user.click(panel.getByRole('button', { name: 'Add adult' }));
      await user.click(panel.getByRole('button', { name: 'Done' }));

      await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
      expect(passengers()).toHaveTextContent('2 adults');
    });
  });

  describe('sending (WF2)', () => {
    it('gives a checked search', async () => {
      const { user } = await open(startOf({ ...FILLED, children: '1', cabin: 'FIRST' }));

      await user.click(send());

      await waitFor(() =>
        expect(submitted).toHaveBeenCalledExactlyOnceWith({
          from: 'BOG',
          to: 'MAD',
          depart: { year: 2027, month: 3, day: 10 },
          return: { year: 2027, month: 3, day: 24 },
          passengers: { adults: 1, children: 1, infants: 0 },
          cabin: 'FIRST',
          currency: 'USD',
        }),
      );
    });

    it.each([
      ['From', {}, 'airport-from'],
      ['To', { from: 'BOG' }, 'airport-to'],
      ['Depart', { from: 'BOG', to: 'MAD', depart: '2020-01-01' }, 'depart'],
      ['Return', { from: 'BOG', to: 'MAD', depart: '2027-03-10', return: '' }, 'return'],
    ])('moves the focus to %s when it is the first wrong field', async (_name, values, testId) => {
      const { user } = await open(startOf(values as Record<string, string>));

      await user.click(send());

      await waitFor(() => expect(screen.getByTestId(testId)).toHaveFocus());
      expect(submitted).not.toHaveBeenCalled();
    });

    it('waits for an airport still being settled, and a second press does nothing', async () => {
      const answer = airports.hold('mad');
      const { user } = await open(startOf({ ...FILLED, to: '' }));

      await user.type(toInput(), 'mad{Enter}');
      await user.click(send());
      expect(submitted).not.toHaveBeenCalled();
      expect(screen.queryByText(M30)).toBeNull();
      await waitFor(() => expect(airports.asked).toContain('mad'));
      answer.next({ kind: 'options', airports: [MADRID] });

      await waitFor(() => expect(submitted).toHaveBeenCalledOnce());
      expect(submitted).toHaveBeenCalledWith(expect.objectContaining({ to: 'MAD' }));
    });
  });

  describe('starting with messages (WF3)', () => {
    it('shows each at once and removes it when its value changes', async () => {
      const { user } = await open(startOf({ ...FILLED, depart: '2020-01-01', cabin: 'BED' }));

      expect(
        await screen.findByText('Choose a date between today and 330 days from today.'),
      ).toBeVisible();
      const usual = 'This was missing or not valid, so we set the usual value.';
      expect(screen.getByText(usual)).toBeVisible();

      await user.type(screen.getByTestId('depart'), '10 Mar 2027');
      await user.click(screen.getByTestId('cabin'));
      await user.click(await screen.findByRole('option', { name: 'Business' }));

      await waitFor(() => expect(screen.queryByText(usual)).toBeNull());
      expect(screen.queryByText(/between today/)).toBeNull();
    });

    it('shows at once what is wrong with an airport that is empty', async () => {
      await open(startOf({ ...FILLED, to: 'BOG' }));

      expect(await screen.findByText('Choose a different destination.')).toBeVisible();
      expect(toInput()).toHaveAttribute('aria-invalid', 'true');
    });

    it('is not sent while a refused value is unchanged, also after it got its name', async () => {
      const { user } = await open({ ...startOf(FILLED), problems: { from: 'airport' } });
      await waitFor(() => expect(fromInput()).toHaveValue('Bogota (BOG)'));
      expect(await screen.findByText(M30)).toBeVisible();

      await user.click(send());
      await waitFor(() => expect(fromInput()).toHaveFocus());
      expect(submitted).not.toHaveBeenCalled();

      await user.clear(fromInput());
      await user.type(fromInput(), 'mad');
      await user.click(await screen.findByRole('option', { name: /Barajas/ }));
      expect(screen.queryByText(M30)).toBeNull();
    });

    it('forgets the messages of the old values when it starts again', async () => {
      const { user, view } = await open();
      await user.type(fromInput(), 'zzzz');
      await screen.findByText("No airports match 'zzzz'.");
      await user.click(send());
      expect(await screen.findAllByText(M30)).toHaveLength(2);

      await view.rerender({ inputs: { start: startOf() } });

      await waitFor(() => expect(fromInput()).toHaveValue(''));
      expect(screen.queryByText(M30)).toBeNull();
      expect(screen.queryByText(/No airports match/)).toBeNull();
    });

    it('drops a press that still waits when it starts again, and takes the next one', async () => {
      const answer = airports.hold('mad');
      const { user, view } = await open(startOf({ ...FILLED, to: '' }));
      await user.type(toInput(), 'mad{Enter}');
      await waitFor(() => expect(airports.asked).toContain('mad'));

      await view.rerender({ inputs: { start: startOf(FILLED) }, on: { submitted } });
      await waitFor(() => expect(toInput()).toHaveValue('Madrid (MAD)'));
      expect(toInput()).toHaveFocus();
      answer.next({ kind: 'options', airports: [BOGOTA] });
      expect(submitted).not.toHaveBeenCalled();

      await user.click(send());
      await waitFor(() => expect(submitted).toHaveBeenCalledOnce());
      expect(submitted).toHaveBeenCalledWith(expect.objectContaining({ from: 'BOG', to: 'MAD' }));
    });

    it('keeps a code nobody knows as text with an error, and accepts it when it cannot ask', async () => {
      const { view } = await open(startOf({ ...FILLED, from: 'XXX' }));
      expect(await screen.findByText(M30)).toBeVisible();
      expect(fromInput()).toHaveValue('XXX');
      expect(toInput()).toHaveValue('Madrid (MAD)');

      airports.failing = true;
      await view.rerender({ inputs: { start: startOf({ ...FILLED, from: 'YYY' }) } });
      await waitFor(() => expect(fromInput()).toHaveValue('YYY'));
      await waitFor(() => expect(screen.queryByText(M30)).toBeNull());
    });
  });
});
