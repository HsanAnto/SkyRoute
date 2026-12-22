import { Component } from '@angular/core';
import { Router } from '@angular/router';
import { screen, waitFor } from '@testing-library/angular';
import { CORRELATION_ID } from '../../../testing/answers';
import { GOOD_SEARCH, openPage } from '../../../testing/pages';
import {
  FakeAirports,
  fromInput,
  GOOD_PARAMS,
  provideFormFakes,
  toInput,
} from '../../../testing/search-form';
import { Refusal } from '../../shared/search/refusal';
import { SearchField } from '../../shared/search/search-address';
import { SearchPage } from './search-page';

const M30 = 'Choose an airport from the list.';
const M31 = 'This was missing or not valid, so we set the usual value.';
const M32 = 'Some details of this search need another look. Check the marked fields.';
const M33 = 'The search was not accepted. Check the form and try again.';

@Component({ template: '<h1>Results</h1>' })
class ResultsStandIn {}

const ROUTES = [
  { path: '', component: SearchPage },
  { path: 'results', component: ResultsStandIn },
];

describe('SearchPage', () => {
  let airports: FakeAirports;

  beforeEach(() => (airports = new FakeAirports()));

  const open = (url: string) => openPage(url, ROUTES, provideFormFakes(airports));
  const notice = () => screen.queryByTestId('search-notice');
  const heading = () => screen.getByRole('heading', { level: 1 });

  /** The move the results page makes after a `400`. */
  async function refuse(router: Router, fields: SearchField[]): Promise<void> {
    await router.navigate(['/'], {
      queryParams: GOOD_PARAMS,
      replaceUrl: true,
      info: new Refusal(fields, CORRELATION_ID),
    });
  }

  it('opens an empty form with no message, and leaves the focus to the browser', async () => {
    await open('/');

    expect(heading()).toHaveTextContent(
      'Find the best flight price across airlines and travel sites',
    );
    expect(notice()).toBeNull();
    expect(fromInput()).toHaveValue('');
    expect(document.body).toHaveFocus();
  });

  it('puts the focus on the h1 when it is opened from another page', async () => {
    const { router } = await open('/results');

    await router.navigateByUrl('/');

    await waitFor(() => expect(heading()).toHaveFocus());
  });

  it('fills the form from its address and finds the names of the airports', async () => {
    await open(`/${GOOD_SEARCH}`);

    await waitFor(() => expect(fromInput()).toHaveValue('Bogota (BOG)'));
    await waitFor(() => expect(toInput()).toHaveValue('Madrid (MAD)'));
    expect(airports.asked.sort()).toEqual(['BOG', 'MAD']);
    expect(screen.getByTestId('depart')).toHaveValue('10 Mar 2027');
    expect(notice()).toBeNull();
  });

  it('marks what is wrong in its address, keeps the rest and puts the focus on the notice', async () => {
    await open('/?from=BOG&to=MAD&depart=2027-03-10&adults=12&cabin=FIRST&currency=USD');

    expect(notice()).toHaveTextContent(M32);
    await waitFor(() => expect(notice()).toHaveFocus());
    expect(screen.getByText(M31)).toBeVisible();
    expect(screen.getByRole('radio', { name: 'One way' })).toBeChecked();
    expect(screen.getByTestId('cabin')).toHaveTextContent('First');
    await waitFor(() => expect(fromInput()).toHaveValue('Bogota (BOG)'));
  });

  it('opens the results with the search in the address', async () => {
    const { user, location } = await open(`/${GOOD_SEARCH}`);

    await user.click(screen.getByRole('button', { name: 'Search flights' }));

    await waitFor(() => expect(heading()).toHaveTextContent('Results'));
    expect(location.path()).toBe(`/results${GOOD_SEARCH}`);
  });

  it.each<[SearchField, string]>([
    ['from', 'Choose an airport from the list.'],
    ['to', 'Choose an airport from the list.'],
    ['depart', 'Choose a date between today and 330 days from today.'],
    ['return', 'Return must be on or after the departure date.'],
    ['passengers', 'Up to 9 passengers.'],
    ['cabin', M31],
    ['currency', M31],
  ])('shows its own message when the API refuses "%s"', async (field, message) => {
    const { router } = await open('/results');

    await refuse(router, [field]);

    expect(await screen.findByText(message)).toBeVisible();
    expect(notice()).toHaveTextContent(M32);
    expect(screen.queryByText(/Reference:/)).toBeNull();
  });

  it('shows M33 with the reference when no field is named, until the next press', async () => {
    const { router, user } = await open('/results');

    await refuse(router, []);
    expect(await screen.findByText(M33)).toBeVisible();
    expect(notice()).toHaveTextContent(`Reference: ${CORRELATION_ID}`);
    await waitFor(() => expect(notice()).toHaveFocus());

    await user.clear(fromInput());
    await user.click(screen.getByRole('button', { name: 'Search flights' }));
    await waitFor(() => expect(notice()).toBeNull());
  });

  it('shows no message on the empty form that Back opens after a refused search', async () => {
    const { router } = await open('/');
    await refuse(router, ['to']);
    expect(await screen.findByText(M30)).toBeVisible();
    await waitFor(() => expect(fromInput()).toHaveValue('Bogota (BOG)'));

    await router.navigateByUrl('/');

    await waitFor(() => expect(fromInput()).toHaveValue(''));
    expect(toInput()).toHaveValue('');
    expect(screen.queryByText(M30)).toBeNull();
    expect(notice()).toBeNull();
  });

  it('uses the refused fields once: nothing of them is kept for a reload', async () => {
    const { router, location } = await open('/results');
    await refuse(router, ['from']);
    expect(await screen.findByText(M32)).toBeVisible();
    expect(JSON.stringify(location.getState())).not.toContain('from');
    expect(location.path()).not.toContain(CORRELATION_ID);

    await router.navigateByUrl('/results');
    await router.navigateByUrl(`/${GOOD_SEARCH}`);

    await waitFor(() => expect(fromInput()).toHaveValue('Bogota (BOG)'));
    expect(notice()).toBeNull();
  });
});
