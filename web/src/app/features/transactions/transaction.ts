import { problemOf } from '../../core/api/problem-detail';
import { Money } from '../../shared/money.pipe';
import { Account, accountName } from '../accounts/account';

export interface Transaction {
  readonly id: string;
  readonly accountId: string;
  readonly pocketId: string | null;
  readonly direction: 'IN' | 'OUT';
  /** Toujours positif, le sens est dans `direction`. */
  readonly amount: Money;
  readonly label: string;
  readonly counterpartyName: string;
  readonly counterpartyIbanMasked: string | null;
  readonly type: 'TRANSFER' | 'POCKET_MOVE' | 'CARD_PAYMENT' | 'SALARY' | 'FEE' | 'OTHER';
  readonly category: string | null;
  readonly merchant: string | null;
  readonly bookedAt: string;
}

export interface TransactionPage {
  readonly items: readonly Transaction[];
  readonly nextCursor: string | null;
}

export const TYPES: Record<Transaction['type'], { readonly icon: string; readonly label: string }> =
  {
    TRANSFER: { icon: '⇄', label: 'Virement' },
    POCKET_MOVE: { icon: '🪙', label: 'Mouvement de pocket' },
    CARD_PAYMENT: { icon: '💳', label: 'Paiement par carte' },
    SALARY: { icon: '💼', label: 'Salaire' },
    FEE: { icon: '🧾', label: 'Frais' },
    OTHER: { icon: '•', label: 'Autre opération' },
  };

export interface Day {
  readonly label: string;
  readonly items: readonly Transaction[];
}

/** Heure de Paris, comme les filtres de l'API : le jour affiché ne dépend pas du poste du client. */
const DAY = new Intl.DateTimeFormat('fr-FR', { dateStyle: 'full', timeZone: 'Europe/Paris' });

/** Regroupe une liste déjà triée par date. */
export function byDay(transactions: readonly Transaction[]): Day[] {
  const days: { label: string; items: Transaction[] }[] = [];
  for (const transaction of transactions) {
    const label = DAY.format(new Date(transaction.bookedAt));
    if (days.at(-1)?.label !== label) {
      days.push({ label, items: [] });
    }
    days.at(-1)!.items.push(transaction);
  }
  return days;
}

/** Compte ou pocket d'une transaction. Une pocket clôturée n'est plus dans la liste des comptes. */
export function placeOf(
  { accountId, pocketId }: Transaction,
  accounts: readonly Account[],
): string | undefined {
  const account = accounts.find(({ id }) => id === accountId);
  if (!account) {
    return undefined;
  }
  const pocket = account.pockets.find(({ id }) => id === pocketId)?.name ?? 'Pocket clôturée';
  return pocketId ? `${accountName(account)} › ${pocket}` : accountName(account);
}

const REFUSALS: Partial<Record<string, string>> = {
  INVALID_PERIOD:
    'Période invalide : le début doit précéder la fin, avec 24 mois d’écart au maximum.',
  INVALID_AMOUNT_RANGE: 'Le montant minimum dépasse le montant maximum.',
  VALIDATION_ERROR: 'Un des filtres n’est pas valide.',
};

/** Filtres refusés par la banque, que réessayer ne changerait pas ; `undefined` pour une autre erreur. */
export function filterRefusal(error: unknown): string | undefined {
  return REFUSALS[problemOf(error)?.code ?? ''];
}
