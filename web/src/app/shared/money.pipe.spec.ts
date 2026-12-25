import { MoneyPipe } from './money.pipe';

describe('MoneyPipe', () => {
  const format = (amount: string) =>
    new MoneyPipe().transform({ amount, currency: 'EUR' }).replace(/\s/g, ' ');

  it('AC10 should format amounts in French', () => {
    expect(format('1250.50')).toBe('1 250,50 €');
    expect(format('-0.10')).toBe('-0,10 €');
  });

  it('should not lose cents on amounts a JavaScript number cannot hold', () => {
    expect(format('99999999999999999.99')).toBe('99 999 999 999 999 999,99 €');
  });
});
