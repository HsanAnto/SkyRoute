import { SearchField } from './search-address';

/**
 * What the results page hands to the search page after a `400`: the refused fields, or none when the answer names no
 * field the page knows. It goes with the move as its `info`, which the browser's history does not keep, so it is used
 * once and a reload does not show it again (WF4).
 */
export class Refusal {
  constructor(
    readonly fields: readonly SearchField[],
    readonly correlationId: string,
  ) {}
}
