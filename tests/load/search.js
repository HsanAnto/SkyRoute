// The steps of the load test. scripts/load-test.sh runs this file once for each step, in a container on the network of
// the stack; tests/load/README.md explains the steps and their targets.
//
// Settings, given with -e:
//   STEP       ready, new, stored, details, rounds, largest-stored or largest-load
//   LABEL      name of the step in the results
//   FIRST      first running number of the step. A number gives one destination and date, so two numbers never repeat a
//              search
//   TRIP       one-way (default) or round-trip
//   AIR        ok (default) or failing: what SkyRoute Air has to be in every search
//   TRAVELERS  how many search at the same time (default 10)
//   SEARCHES   how many searches the step counts
//   GOOD       only "ready": good searches in a row that each traveler needs
//   ROUNDS     only "rounds": rounds of 20 searches together
//
// It writes no file. Its lines begin with a word that the script looks for:
//   SEARCH,...  one for each search: times, statuses and the correlation ID, never an address or an answer
//   FAILED,...  a search that broke a rule: step, number, correlation ID, reason
//   ROW|...     the result of the step, for the table
//
// A missed target or a wrong answer ends k6 with 99, an interruption with 105.
import http from 'k6/http';
import { fail, sleep } from 'k6';
import exec from 'k6/execution';
import { Counter, Rate, Trend } from 'k6/metrics';

const GATEWAY = __ENV.GATEWAY || 'http://api-gateway:8080';
const STEP = __ENV.STEP;
const LABEL = __ENV.LABEL || STEP;
const FIRST = Number(__ENV.FIRST || 0);
const ROUND_TRIP = __ENV.TRIP === 'round-trip';
const AIR_FAILING = __ENV.AIR === 'failing';
const TRAVELERS = Number(__ENV.TRAVELERS || 10);
const SEARCHES = Number(__ENV.SEARCHES || 0);
const GOOD_IN_A_ROW = Number(__ENV.GOOD || 1);
const ROUNDS = Number(__ENV.ROUNDS || 0);

const AT_ONCE = 20;
const REQUEST_LIMIT = '15s'; // as the browser
const READY_LIMIT_S = 60;
const STORED_ROUTES = 5;
const ONE_WAY_LIMIT_MS = 5000;
const ROUND_TRIP_LIMIT_MS = 10000;
const STORED_LIMIT_MS = 300;
const OWN_WORK_LIMIT_MS = 200;
const LARGEST_STORED_WISH_MS = 1000;
// Simulated time of Ignav, one way, plus 1 s (BR9.3).
const IGNAV_LIMIT_MS = 3600 + 1000;

// Every departure from Buenos Aires gets the answers of the load test, whatever the destination. No other check leaves
// from there. The last two have large answers, which the script adds to the stand-ins; no running number uses them.
const ORIGIN = 'EZE';
const DESTINATIONS = [
  'MAD', 'BCN', 'CDG', 'LHR', 'FRA', 'AMS', 'FCO', 'LIS', 'ZRH', 'MUC', 'VIE', 'JFK', 'MIA', 'LAX', 'ORD',
  'DFW', 'ATL', 'BOS', 'YYZ', 'MEX', 'GRU', 'GIG', 'SCL', 'LIM', 'BOG', 'UIO', 'PTY', 'DXB', 'DOH', 'IST',
];
const LARGE_STORED = 'USH';
const LARGEST = 'MVD';
const FIRST_DAY = 10;
const DAYS = 300; // the last departure that search-service accepts is 330 days ahead

const searchTime = new Trend('search_time', true);
const ownWork = new Trend('own_work', true);
const roundTime = new Trend('round_time', true);
const good = new Rate('good');
const searches = new Counter('searches');

// ---- the load and the targets of each step

// A target on a measurement without values is not missed, so each step also has one for its number of searches: a run
// that is cut short, or never starts, fails.
function steps() {
  const travelers = (iterations, minutes) => ({
    executor: 'shared-iterations', vus: TRAVELERS, iterations, maxDuration: `${minutes}m`, gracefulStop: '20s',
  });
  const one = (iterations, minutes) => ({
    executor: 'per-vu-iterations', vus: 1, iterations, maxDuration: `${minutes}m`, gracefulStop: '20s',
  });
  return {
    ready: {
      scenario: { executor: 'per-vu-iterations', vus: TRAVELERS, iterations: 1, maxDuration: '90s' },
      count: TRAVELERS,
      targets: {},
    },
    new: {
      scenario: travelers(SEARCHES, 10),
      count: SEARCHES,
      targets: {
        search_time: ROUND_TRIP ? ROUND_TRIP_LIMIT_MS : ONE_WAY_LIMIT_MS,
        own_work: OWN_WORK_LIMIT_MS,
      },
    },
    stored: { scenario: travelers(SEARCHES, 3), count: SEARCHES, targets: { search_time: STORED_LIMIT_MS } },
    details: { scenario: one(SEARCHES, 3), count: SEARCHES, targets: { search_time: STORED_LIMIT_MS } },
    rounds: { scenario: one(ROUNDS, 12), count: ROUNDS * AT_ONCE, targets: {} },
    'largest-stored': { scenario: one(SEARCHES, 3), count: SEARCHES, targets: {} },
    'largest-load': { scenario: one(1, 1), count: AT_ONCE, targets: {} },
  };
}

const current = steps()[STEP];
if (!current || !(current.count > 0)) {
  throw new Error(`STEP, SEARCHES or ROUNDS is missing: ${STEP}, ${SEARCHES}, ${ROUNDS}`);
}

const thresholds = { good: ['rate==1'], searches: [`count==${current.count}`] };
for (const [measurement, limit] of Object.entries(current.targets)) {
  thresholds[measurement] = [`p(95)<${limit}`];
}

export const options = {
  scenarios: { step: current.scenario },
  thresholds,
  // By default k6 sends at most 6 requests of a batch at once to one address, and 20 at once would not be 20.
  batch: AT_ONCE,
  batchPerHost: AT_ONCE,
  setupTimeout: '60s',
  summaryTrendStats: ['med', 'p(95)', 'max'],
};

// ---- requests

function date(daysAhead) {
  return new Date(Date.now() + daysAhead * 86400000).toISOString().slice(0, 10);
}

function searchOf(destination, daysAhead, roundTrip) {
  const search = {
    origin: ORIGIN,
    destination,
    departureDate: date(daysAhead),
    passengers: { adults: 1 },
    cabin: 'ECONOMY',
    currency: 'USD',
  };
  if (roundTrip) {
    search.returnDate = date(daysAhead + 7);
  }
  return search;
}

function numbered(number, roundTrip) {
  const index = number % (DESTINATIONS.length * DAYS);
  const day = FIRST_DAY + Math.floor(index / DESTINATIONS.length);
  return searchOf(DESTINATIONS[index % DESTINATIONS.length], day, roundTrip);
}

function parameters(correlationId) {
  return {
    headers: { 'Content-Type': 'application/json', 'X-Correlation-Id': correlationId },
    timeout: REQUEST_LIMIT,
  };
}

/** Sends searches together and gives, for each, its number, its correlation ID and its response. */
function send(requests, readAnswers = true) {
  const ids = requests.map(() => crypto.randomUUID());
  const responses = http.batch(
    requests.map(({ search }, i) => [
      'POST',
      `${GATEWAY}/api/v1/searches`,
      JSON.stringify(search),
      { ...parameters(ids[i]), responseType: readAnswers ? 'text' : 'none' },
    ]),
  );
  return requests.map(({ number }, i) => ({ number, correlationId: ids[i], response: responses[i] }));
}

// ---- checks (BR9.2)

function sellers(offer) {
  return [offer.provider, ...(offer.alsoAvailableAt || []).map((site) => site.provider)];
}

/** What is wrong with a search, one text for each rule it breaks; and the times of its sites. */
function examine(response, { stored = false, airFailing = false, ignavLimit = 0 } = {}) {
  if (response.status !== 200) {
    return { wrong: [`status ${response.status}`], sites: {} };
  }
  let answer;
  try {
    answer = response.json();
  } catch {
    answer = null;
  }
  if (!answer || !Array.isArray(answer.providers) || !Array.isArray(answer.offers)) {
    return { wrong: ['the answer cannot be read'], sites: {} };
  }
  const wrong = [];
  const sites = Object.fromEntries(answer.providers.map((site) => [site.provider, site]));
  for (const provider of ['IGNAV', 'SERPAPI']) {
    const site = sites[provider];
    if (!site || site.status !== 'OK') {
      wrong.push(`${provider} is ${site ? site.status : 'missing'}`);
    } else if (site.fromCache !== stored) {
      wrong.push(`${provider} is ${site.fromCache ? '' : 'not '}from store`);
    }
  }
  const air = sites.SKYROUTE_AIR;
  const wanted = airFailing ? ['ERROR', 'CIRCUIT_OPEN'] : ['OK'];
  if (!air || !wanted.includes(air.status)) {
    wrong.push(`SKYROUTE_AIR is ${air ? air.status : 'missing'}`);
  } else if (air.fromCache) {
    wrong.push('SKYROUTE_AIR is from store');
  }
  if (answer.offers.length === 0) {
    wrong.push('no offers');
  } else if (!answer.offers.some((offer) => ['IGNAV', 'SERPAPI'].every((site) => sellers(offer).includes(site)))) {
    wrong.push('no flight sold by both IGNAV and SERPAPI');
  }
  if (ignavLimit > 0 && sites.IGNAV && sites.IGNAV.latencyMs > ignavLimit) {
    wrong.push(`IGNAV took ${sites.IGNAV.latencyMs} ms, over ${ignavLimit}`);
  }
  return { wrong, sites, answer };
}

function siteText(site) {
  return site ? `${site.status}/${site.latencyMs}/${site.fromCache ? 'stored' : 'new'}` : '-';
}

function report({ number, correlationId, response }, { wrong, sites }, round = '') {
  const latencies = Object.values(sites).map((site) => site.latencyMs);
  const largest = latencies.length ? Math.max(...latencies) : '';
  console.log(
    [
      'SEARCH', LABEL, round, number, response.status, Math.round(response.timings.duration), largest,
      siteText(sites.IGNAV), siteText(sites.SERPAPI), siteText(sites.SKYROUTE_AIR), correlationId,
      wrong.length ? 'wrong' : 'good',
    ].join(','),
  );
  if (wrong.length) {
    const where = round === '' ? '' : `round ${round}: `;
    console.error(['FAILED', LABEL, number, correlationId, where + wrong.join('; ')].join(','));
  }
  return largest;
}

/** Counts a search: its time, the part of it that no site explains (NFR1.7) and whether it kept every rule. */
function count(sent, examined, round) {
  const largest = report(sent, examined, round);
  const time = sent.response.timings.duration;
  searches.add(1);
  good.add(examined.wrong.length === 0);
  searchTime.add(time);
  if (largest !== '') {
    ownWork.add(Math.max(0, time - largest));
  }
}

/** Searches that the step needs before it starts and that are not counted. */
function prepare(requests) {
  const sent = send(requests);
  const results = sent.map((one) => ({ ...one, ...examine(one.response) }));
  results.forEach((one) => report(one, one));
  if (results.some((one) => one.wrong.length)) {
    fail('a search before the step was not good, so the step cannot start');
  }
  return results;
}

// ---- the steps

export function setup() {
  if (STEP === 'stored') {
    const requests = Array.from({ length: STORED_ROUTES }, (_, i) => {
      const number = FIRST + i;
      return { number, search: numbered(number, i % 2 === 1) };
    });
    prepare(requests);
    return { requests };
  }
  if (STEP === 'details') {
    const [first] = prepare([{ number: FIRST, search: numbered(FIRST, false) }]);
    const offer = first.answer.offers.find((one) => one.provider === 'SKYROUTE_AIR');
    if (!offer) {
      fail('the answer has no card of SkyRoute Air, so its details cannot be asked');
    }
    return { offerId: offer.offerId };
  }
  if (STEP === 'largest-stored') {
    const requests = [{ number: FIRST, search: searchOf(LARGE_STORED, FIRST_DAY, false) }];
    prepare(requests);
    return { requests };
  }
  return {};
}

/** Searches until each traveler had enough good answers in a row, for at most a minute. */
function untilReady() {
  const end = Date.now() + READY_LIMIT_S * 1000;
  let inARow = 0;
  let last = [];
  for (let i = 0; inARow < GOOD_IN_A_ROW && Date.now() < end; i += 1) {
    const number = FIRST + (exec.vu.idInTest - 1) * 100 + i;
    const [sent] = send([{ number, search: numbered(number, ROUND_TRIP) }]);
    const examined = examine(sent.response);
    const largest = report(sent, { ...examined, wrong: [] });
    last = examined.wrong;
    inARow = last.length ? 0 : inARow + 1;
    searchTime.add(sent.response.timings.duration);
    if (largest !== '') {
      ownWork.add(Math.max(0, sent.response.timings.duration - largest));
    }
    if (last.length) {
      sleep(1);
    }
  }
  const ready = inARow >= GOOD_IN_A_ROW;
  searches.add(1);
  good.add(ready);
  if (!ready) {
    console.error(`FAILED,${LABEL},,,not every site is OK after ${READY_LIMIT_S} s: ${last.join('; ')}`);
  }
}

function details(offerId) {
  const correlationId = crypto.randomUUID();
  const response = http.get(`${GATEWAY}/api/v1/offers/${offerId}?currency=USD&adults=1`, parameters(correlationId));
  let wrong = [];
  if (response.status !== 200) {
    wrong = [`status ${response.status}`];
  } else if (response.json('offerId') !== offerId) {
    wrong = ['the details are of another offer'];
  }
  count({ number: exec.scenario.iterationInTest, correlationId, response }, { wrong, sites: {} });
}

/** The next round starts when every search of this one has ended (BR9.3). */
function round() {
  const index = exec.scenario.iterationInTest;
  const requests = Array.from({ length: AT_ONCE }, (_, i) => {
    const number = FIRST + index * AT_ONCE + i;
    return { number, search: numbered(number, false) };
  });
  const start = Date.now();
  const sent = send(requests);
  const took = Date.now() - start;
  roundTime.add(took);
  sent.forEach((one) => count(one, examine(one.response, { ignavLimit: IGNAV_LIMIT_MS }), index + 1));
  const slowest = Math.max(...sent.map((one) => one.response.timings.duration));
  if (took > slowest + 1000) {
    good.add(false);
    console.error(`FAILED,${LABEL},,,round ${index + 1}: took ${took} ms, so its searches were not sent together`);
  }
}

/** The answers are too large for the memory of k6, so only the status is read; the script reads the rest in the log. */
function largestLoad() {
  const requests = Array.from({ length: AT_ONCE }, (_, i) => ({
    number: FIRST + i,
    search: searchOf(LARGEST, FIRST_DAY + i, true),
  }));
  send(requests, false).forEach((one) => {
    const wrong = one.response.status === 200 ? [] : [`status ${one.response.status}`];
    count(one, { wrong, sites: {} });
  });
}

export default function run(data) {
  switch (STEP) {
    case 'ready':
      return untilReady();
    case 'new': {
      const number = FIRST + exec.scenario.iterationInTest;
      const [sent] = send([{ number, search: numbered(number, ROUND_TRIP) }]);
      return count(sent, examine(sent.response, { airFailing: AIR_FAILING }));
    }
    case 'stored':
    case 'largest-stored': {
      const [sent] = send([data.requests[exec.scenario.iterationInTest % data.requests.length]]);
      return count(sent, examine(sent.response, { stored: true }));
    }
    case 'details':
      return details(data.offerId);
    case 'rounds':
      return round();
    default:
      return largestLoad();
  }
}

// ---- the result

function milliseconds(metric, figure) {
  return metric && metric.values[figure] !== undefined ? `${Math.round(metric.values[figure])} ms` : '-';
}

/** One line for the table of the script. */
export function handleSummary({ metrics }) {
  const missed = Object.values(metrics).flatMap((metric) =>
    Object.values(metric.thresholds || {}).filter((target) => !target.ok),
  );
  const done = metrics.searches ? metrics.searches.values.count : 0;
  const share = metrics.good ? metrics.good.values.rate * 100 : 0;
  const targets = [];
  if (current.targets.search_time) {
    targets.push(`p95 < ${current.targets.search_time} ms`);
  }
  if (current.targets.own_work) {
    targets.push(`own work < ${current.targets.own_work} ms`);
  }
  if (STEP === 'rounds') {
    targets.push(`Ignav at most ${IGNAV_LIMIT_MS} ms; longest round ${milliseconds(metrics.round_time, 'max')}`);
  }
  if (STEP === 'largest-stored') {
    const p95 = metrics.search_time ? metrics.search_time.values['p(95)'] : NaN;
    targets.push(`informative: ${p95 < LARGEST_STORED_WISH_MS ? 'under' : 'NOT under'} ${LARGEST_STORED_WISH_MS} ms`);
  }
  if (STEP === 'ready') {
    targets.push(`every site OK within ${READY_LIMIT_S} s, not counted`);
  }
  if (STEP === 'largest-load') {
    targets.push('see the memory below');
  }
  const cells = [
    LABEL,
    STEP === 'ready' ? '-' : `${done} of ${current.count}`,
    `${Math.floor(share * 10) / 10}%`,
    milliseconds(metrics.search_time, 'med'),
    milliseconds(metrics.search_time, 'p(95)'),
    milliseconds(metrics.search_time, 'max'),
    milliseconds(metrics.own_work, 'p(95)'),
    targets.join('; '),
    missed.length === 0 && done === current.count ? 'passed' : 'MISSED',
  ];
  return { stdout: `ROW| ${cells.join(' | ')} |\n` };
}
