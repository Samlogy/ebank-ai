import { Money } from './money.pipe';

/** Montant strictement positif tel que saisi en français : espaces permis, virgule ou point, 2 décimales. */
export const AMOUNT_PATTERN = /^\s*(?![0\s]+([.,]0+)?\s*$)(\d\s*){1,13}([.,]\d{1,2})?\s*$/;

export const AMOUNT_MESSAGE = 'Montant positif attendu, avec 2 décimales au maximum.';

/** Le montant reste une chaîne : seule la virgule française devient un point. `null` si le champ est vide. */
export function toMoney(input: string): Money | null {
  const amount = input.replace(/\s/g, '').replace(',', '.');
  return amount ? { amount, currency: 'EUR' } : null;
}
