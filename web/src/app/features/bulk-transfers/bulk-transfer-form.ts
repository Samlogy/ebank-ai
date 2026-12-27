import { SchemaPathTree, applyEach, required, validate } from '@angular/forms/signals';
import { AMOUNT_MESSAGE, AMOUNT_PATTERN, toMoney } from '../../shared/amount-input';
import { Money } from '../../shared/money.pipe';
import { IBAN_MESSAGE, isFrenchIban, normalizeIban } from '../transfers/transfer-form';
import { BulkTransferRequest } from './bulk-transfer';

export interface BulkLineModel {
  iban: string;
  amount: string;
  label: string;
}

export interface BulkFormModel {
  /** Compte à débiter. */
  source: string;
  label: string;
  lines: BulkLineModel[];
}

export const emptyLine = (): BulkLineModel => ({ iban: '', amount: '', label: '' });

export const emptyBulk = (): BulkFormModel => ({
  source: '',
  label: '',
  lines: [emptyLine(), emptyLine()],
});

export const isBlank = ({ iban, amount, label }: BulkLineModel): boolean =>
  !(iban + amount + label).trim();

/** Message d'erreur de chaque champ, ou `undefined`. Sert au formulaire et au rapport d'import CSV. */
export const lineChecks: Record<keyof BulkLineModel, (value: string) => string | undefined> = {
  iban: (value) => (isFrenchIban(normalizeIban(value)) ? undefined : IBAN_MESSAGE),
  amount: (value) => (AMOUNT_PATTERN.test(value) ? undefined : AMOUNT_MESSAGE),
  label: (value) => {
    if (value.length > 140) {
      return '140 caractères au maximum.';
    }
    return /^\P{Cc}*$/u.test(value) ? undefined : 'Retirez les tabulations du libellé.';
  },
};

/** @param refused raison pour laquelle la banque a déjà refusé cet IBAN avec ce compte à débiter */
export function bulkRules(refused: (source: string, iban: string) => string | undefined) {
  return (path: SchemaPathTree<BulkFormModel>): void => {
    required(path.source, { message: 'Choisissez le compte à débiter.' });
    validate(path.label, ({ value }) => failure(lineChecks.label(value())));
    applyEach(path.lines, (line) => {
      validate(line.iban, ({ value, valueOf }) =>
        failure(lineChecks.iban(value()) ?? refused(valueOf(path.source), normalizeIban(value()))),
      );
      validate(line.amount, ({ value }) => failure(lineChecks.amount(value())));
      validate(line.label, ({ value }) => failure(lineChecks.label(value())));
    });
  };
}

function failure(message: string | undefined) {
  return message ? { kind: 'invalid', message } : undefined;
}

/** En centimes entiers : jamais de `number`, pour ne rien arrondir. */
export function centsOf({ amount }: Money): bigint {
  const [euros, decimals = ''] = amount.split('.');
  return BigInt(euros + decimals.padEnd(2, '0'));
}

/** Somme des montants valides. Les autres sont comptés par `invalidAmounts`. */
export function totalOf(lines: readonly BulkLineModel[]): Money {
  const cents = lines
    .filter(({ amount }) => AMOUNT_PATTERN.test(amount))
    .reduce((sum, { amount }) => sum + centsOf(toMoney(amount)!), 0n);
  const digits = cents.toString().padStart(3, '0');
  return { amount: `${digits.slice(0, -2)}.${digits.slice(-2)}`, currency: 'EUR' };
}

export function invalidAmounts(lines: readonly BulkLineModel[]): number {
  return lines.filter(({ amount }) => amount.trim() && !AMOUNT_PATTERN.test(amount)).length;
}

/** À appeler avec un formulaire valide. */
export function toBulkRequest({ source, label, lines }: BulkFormModel): BulkTransferRequest {
  return {
    sourceAccountId: source,
    label: label.trim() || undefined,
    lines: lines.map((line) => ({
      iban: normalizeIban(line.iban),
      amount: toMoney(line.amount)!,
      label: line.label.trim() || undefined,
    })),
  };
}
