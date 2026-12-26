import { ParamMap, Params } from '@angular/router';
import { toMoney } from '../../shared/amount-input';
import { MoneyPipe } from '../../shared/money.pipe';
import { Account, accountName } from '../accounts/account';

const KEYS = [
  'accountId',
  'from',
  'to',
  'direction',
  'minAmount',
  'maxAmount',
  'category',
  'q',
] as const;

export type FilterKey = (typeof KEYS)[number];

/** Mêmes noms et mêmes formats dans l'adresse de la page et dans l'API. Un filtre absent n'a pas de clé. */
export type TransactionFilters = Partial<Record<FilterKey, string>>;

/** Champs du formulaire : une chaîne vide pour un filtre absent, et des montants saisis en français. */
export type TransactionFiltersModel = Record<FilterKey, string>;

export function filtersFrom(params: ParamMap): TransactionFilters {
  return Object.fromEntries(
    KEYS.map((key) => [key, params.get(key)?.trim()]).filter(([, value]) => value),
  ) as TransactionFilters;
}

export function toModel(filters: TransactionFilters): TransactionFiltersModel {
  const model = Object.fromEntries(
    KEYS.map((key) => [key, filters[key] ?? '']),
  ) as TransactionFiltersModel;
  return {
    ...model,
    minAmount: model.minAmount.replace('.', ','),
    maxAmount: model.maxAmount.replace('.', ','),
  };
}

/** Paramètres de l'adresse ; un champ vide en est absent. */
export function toParams(model: TransactionFiltersModel): Params {
  const values: TransactionFiltersModel = {
    ...model,
    minAmount: toMoney(model.minAmount)?.amount ?? '',
    maxAmount: toMoney(model.maxAmount)?.amount ?? '',
  };
  return Object.fromEntries(
    KEYS.map((key) => [key, values[key].trim()]).filter(([, value]) => value),
  );
}

export interface Chip {
  readonly key: FilterKey;
  readonly label: string;
}

const DIRECTIONS: Partial<Record<string, string>> = { IN: 'Entrées', OUT: 'Sorties' };

/** Un filtre actif par étiquette. */
export function chipsOf(filters: TransactionFilters, accounts: readonly Account[]): Chip[] {
  const labels: Record<FilterKey, (value: string) => string> = {
    accountId: (id) => {
      const account = accounts.find((candidate) => candidate.id === id);
      return account ? accountName(account) : 'Un compte';
    },
    from: (day) => `Depuis le ${french(day)}`,
    to: (day) => `Jusqu’au ${french(day)}`,
    direction: (direction) => DIRECTIONS[direction] ?? direction,
    minAmount: (amount) => `Au moins ${euros(amount)}`,
    maxAmount: (amount) => `Au plus ${euros(amount)}`,
    category: (category) => `Catégorie ${category}`,
    q: (text) => `« ${text} »`,
  };
  return KEYS.flatMap((key) => {
    const value = filters[key];
    return value ? [{ key, label: labels[key](value) }] : [];
  });
}

/** `2026-03-10` devient `10/03/2026`. L'adresse peut contenir n'importe quoi : le reste est rendu tel quel. */
function french(day: string): string {
  return day.replace(/^(\d{4})-(\d{2})-(\d{2})$/, '$3/$2/$1');
}

function euros(amount: string): string {
  return /^\d+(\.\d+)?$/.test(amount)
    ? new MoneyPipe().transform({ amount, currency: 'EUR' })
    : amount;
}
