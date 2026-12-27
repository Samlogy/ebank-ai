import { SchemaPathTree, maxLength, pattern, required, validate } from '@angular/forms/signals';
import { AMOUNT_MESSAGE, AMOUNT_PATTERN, toMoney } from '../../shared/amount-input';
import { CreateTransferRequest, Endpoint, TransferTarget } from './transfer';

export interface TransferFormModel {
  /** `Endpoint.id` du compte ou de la pocket à débiter. */
  source: string;
  targetType: 'IBAN' | 'OWN';
  iban: string;
  /** `Endpoint.id` du compte ou de la pocket à créditer. */
  own: string;
  amount: string;
  label: string;
}

export const EMPTY_TRANSFER: TransferFormModel = {
  source: '',
  targetType: 'IBAN',
  iban: '',
  own: '',
  amount: '',
  label: '',
};

export const IBAN_MESSAGE =
  'IBAN français invalide : vérifiez les 27 caractères, qui commencent par FR.';

export function transferRules(path: SchemaPathTree<TransferFormModel>): void {
  required(path.source, { message: 'Choisissez le compte à débiter.' });
  validate(path.iban, ({ value, valueOf }) =>
    valueOf(path.targetType) !== 'IBAN' || isFrenchIban(normalizeIban(value()))
      ? undefined
      : { kind: 'iban', message: IBAN_MESSAGE },
  );
  validate(path.own, ({ value, valueOf }) => {
    if (valueOf(path.targetType) !== 'OWN') {
      return undefined;
    }
    if (!value()) {
      return { kind: 'required', message: 'Choisissez le compte à créditer.' };
    }
    return value() === valueOf(path.source)
      ? { kind: 'same', message: 'Choisissez un compte différent du compte débité.' }
      : undefined;
  });
  required(path.amount, { message: AMOUNT_MESSAGE });
  pattern(path.amount, AMOUNT_PATTERN, { message: AMOUNT_MESSAGE });
  maxLength(path.label, 140, { message: '140 caractères au maximum.' });
  // Une tabulation, par exemple, collée depuis un tableur : la banque la refuse.
  pattern(path.label, /^\P{Cc}*$/u, { message: 'Retirez les tabulations du libellé.' });
}

export function normalizeIban(iban: string): string {
  return iban.replace(/\s/g, '').toUpperCase();
}

/** Contrôle aussi la clé (modulo 97), qui détecte les fautes de frappe. */
export function isFrenchIban(iban: string): boolean {
  if (!/^FR\d{2}[0-9A-Z]{23}$/.test(iban)) {
    return false;
  }
  const digits = (iban.slice(4) + iban.slice(0, 4)).replace(/[A-Z]/g, (letter) =>
    parseInt(letter, 36).toString(),
  );
  return BigInt(digits) % 97n === 1n;
}

/** À appeler avec un formulaire valide. `null` si un compte choisi n'est plus proposé. */
export function toTransferRequest(
  model: TransferFormModel,
  endpoints: readonly Endpoint[],
): CreateTransferRequest | null {
  const source = endpoints.find(({ id }) => id === model.source);
  const target = targetOf(model, endpoints);
  const amount = toMoney(model.amount);
  if (!source || !target || !amount) {
    return null;
  }
  return {
    sourceAccountId: source.accountId,
    sourcePocketId: source.pocketId,
    target,
    amount,
    label: model.label.trim() || undefined,
  };
}

function targetOf(
  model: TransferFormModel,
  endpoints: readonly Endpoint[],
): TransferTarget | undefined {
  if (model.targetType === 'IBAN') {
    return { type: 'IBAN', iban: normalizeIban(model.iban) };
  }
  const own = endpoints.find(({ id }) => id === model.own);
  if (!own) {
    return undefined;
  }
  return own.pocketId
    ? { type: 'POCKET', pocketId: own.pocketId }
    : { type: 'OWN_ACCOUNT', accountId: own.accountId };
}
