import { Money } from './search.model';

const DECIMAL = /^(-?)(\d+)(?:\.(\d{1,2}))?$/;

/**
 * Formats a C1 Money for display, for example `USD 1,000.00`, working on the decimal string so no floating-point
 * value is ever involved. An amount that is not a decimal string is shown as received.
 */
export function formatMoney(money: Money): string {
  const match = DECIMAL.exec(money.amount);
  if (!match) {
    return `${money.currency} ${money.amount}`;
  }
  const [, sign, whole, fraction = ''] = match;
  const grouped = whole.replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  return `${money.currency} ${sign}${grouped}.${fraction.padEnd(2, '0')}`;
}
