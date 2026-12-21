import { formatMoney } from './money';

describe('formatMoney', () => {
  it.each([
    ['1000.00', 'USD 1,000.00'],
    ['1150.5', 'USD 1,150.50'],
    ['7', 'USD 7.00'],
    ['1234567.89', 'USD 1,234,567.89'],
    ['-12.30', 'USD -12.30'],
  ])('formats %s from the decimal string', (amount, expected) => {
    expect(formatMoney({ amount, currency: 'USD' })).toBe(expected);
  });

  it('shows an amount that is not a decimal string as received', () => {
    expect(formatMoney({ amount: '1e3', currency: 'EUR' })).toBe('EUR 1e3');
  });
});
