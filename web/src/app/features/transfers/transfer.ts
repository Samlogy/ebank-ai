import { HttpErrorResponse } from '@angular/common/http';
import { problemOf } from '../../core/api/problem-detail';
import { Money } from '../../shared/money.pipe';
import { Account } from '../accounts/account';
import { accessDenied } from '../accounts/accounts.service';

export interface Transfer {
  readonly id: string;
  readonly status: 'PENDING_SCA' | 'EXECUTED' | 'REJECTED' | 'EXPIRED';
  /** Libellé du compte ou de la pocket du client, ou IBAN masqué. */
  readonly targetName: string;
  readonly amount: Money;
  readonly label: string | null;
  readonly rejectionCode: string | null;
  readonly createdAt: string;
  readonly executedAt: string | null;
}

export type TransferTarget =
  | { readonly type: 'IBAN'; readonly iban: string }
  | { readonly type: 'POCKET'; readonly pocketId: string }
  | { readonly type: 'OWN_ACCOUNT'; readonly accountId: string };

export interface CreateTransferRequest {
  readonly sourceAccountId: string;
  readonly sourcePocketId?: string;
  readonly target: TransferTarget;
  readonly amount: Money;
  readonly label?: string;
}

/** Compte ou pocket du client, proposé dans les listes. `id` est unique entre les deux. */
export interface Endpoint {
  readonly id: string;
  readonly accountId: string;
  readonly pocketId?: string;
  /** Avec la fin de l'IBAN : plusieurs comptes peuvent porter le même libellé. */
  readonly name: string;
  readonly balance: Money;
}

/** Comptes actifs, chacun suivi de ses pockets. */
export function endpointsOf(accounts: readonly Account[]): Endpoint[] {
  return accounts
    .filter(({ status }) => status === 'ACTIVE')
    .map((account) => ({
      ...account,
      name: `${account.label} …${account.ibanMasked.replace(/\s/g, '').slice(-4)}`,
    }))
    .flatMap((account) => [
      {
        id: account.id,
        accountId: account.id,
        name: account.name,
        balance: account.mainBalance,
      },
      ...account.pockets.map((pocket) => ({
        id: pocket.id,
        accountId: account.id,
        pocketId: pocket.id,
        name: `${account.name} › ${pocket.name}`,
        balance: pocket.balance,
      })),
    ]);
}

export const IDEMPOTENCY_KEY_REUSED = 'IDEMPOTENCY_KEY_REUSED';

const REFUSALS: Partial<Record<string, string>> = {
  INSUFFICIENT_FUNDS: 'Le solde est insuffisant.',
  DAILY_LIMIT_EXCEEDED: 'Ce virement dépasse votre plafond sur 24 heures.',
  ACCOUNT_NOT_ACTIVE: "Un des comptes n'est plus actif.",
  ACCOUNT_NOT_FOUND: "Un des comptes n'existe plus.",
  POCKET_NOT_FOUND: "Une des pockets n'existe plus.",
  BENEFICIARY_NOT_FOUND: 'Aucun compte NovaBank ne correspond à cet IBAN.',
  SAME_ACCOUNT: 'Le compte débité et le compte crédité sont identiques.',
  [IDEMPOTENCY_KEY_REUSED]:
    'Une première demande a peut-être été exécutée. Vérifiez vos comptes avant de recommencer.',
};

/** Message d'un refus de la banque ; `undefined` si la raison est inconnue. */
export function refusalMessage(code: string | null | undefined): string | undefined {
  return code ? REFUSALS[code] : undefined;
}

/** Message d'une demande refusée ; `null` si l'on ne sait pas si la banque l'a exécutée. */
export function refusalOf(error: unknown): string | null {
  const problem = problemOf(error);
  if (!problem || (error as HttpErrorResponse).status >= 500) {
    return null;
  }
  return (
    accessDenied(error) ??
    refusalMessage(problem.code) ??
    "La banque a refusé cette demande. Rien n'a été débité."
  );
}
