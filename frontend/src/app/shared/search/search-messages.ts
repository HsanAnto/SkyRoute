import { FieldProblem } from './search-rules';

/** The text of each problem of a field (interaction-spec.md M3 to M6; functional-spec.md M30, M31, M40, M41). */
export const PROBLEM_TEXTS: Readonly<Record<FieldProblem, string>> = {
  airport: 'Choose an airport from the list.',
  'same-airport': 'Choose a different destination.',
  'no-departure': 'Choose a departure date.',
  'no-return': 'Choose a return date.',
  'unreadable-date': 'Enter a date like 10 Mar 2027.',
  'date-out-of-range': 'Choose a date between today and 330 days from today.',
  'return-before-departure': 'Return must be on or after the departure date.',
  'no-adult': 'At least 1 adult.',
  'too-many': 'Up to 9 passengers.',
  'infant-without-adult': 'Each infant needs an adult.',
  'usual-value': 'This was missing or not valid, so we set the usual value.',
};
