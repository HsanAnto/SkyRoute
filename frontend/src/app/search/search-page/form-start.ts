import { AddressReading, FieldProblems, SearchField } from '../../shared/search/search-address';
import { FieldProblem, passengerProblem } from '../../shared/search/search-rules';
import { Passengers, STARTING_CABIN, STARTING_CURRENCY } from '../../shared/search/search.model';
import { FormStart } from '../search-form/search-form';

/** The start of the form after the API refused some fields: the search as it was, with the messages of R5. */
export function withRefused(
  { draft, problems }: AddressReading,
  fields: readonly SearchField[],
): FormStart {
  const refused: FieldProblems = Object.fromEntries(
    fields.map((field) => [field, problemOf(field, draft.passengers)]),
  );
  return {
    draft: {
      ...draft,
      cabin: refused.cabin ? STARTING_CABIN : draft.cabin,
      currency: refused.currency ? STARTING_CURRENCY : draft.currency,
    },
    problems: { ...refused, ...problems },
  };
}

function problemOf(field: SearchField, passengers: Passengers): FieldProblem {
  switch (field) {
    case 'from':
    case 'to':
      return 'airport';
    case 'depart':
      return 'date-out-of-range';
    case 'return':
      return 'return-before-departure';
    case 'passengers':
      return passengerProblem(passengers) ?? 'too-many';
    case 'cabin':
    case 'currency':
      return 'usual-value';
  }
}
