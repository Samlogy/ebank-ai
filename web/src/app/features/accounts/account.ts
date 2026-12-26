import { Money } from '../../shared/money.pipe';

export interface Pocket {
  readonly id: string;
  readonly name: string;
  readonly balance: Money;
  readonly goalAmount: Money | null;
  readonly status: 'ACTIVE' | 'CLOSED';
}

export interface Account {
  readonly id: string;
  readonly type: 'CHECKING' | 'SAVINGS';
  readonly label: string;
  readonly ibanMasked: string;
  readonly bic: string;
  readonly currency: string;
  readonly status: 'ACTIVE' | 'FROZEN' | 'CLOSED';
  readonly mainBalance: Money;
  /** Solde principal + pockets, calculé par le serveur. */
  readonly totalBalance: Money;
  readonly pockets: readonly Pocket[];
}

export interface Rib {
  readonly holder: string;
  readonly iban: string;
  readonly bic: string;
  readonly bankName: string;
}

export interface CreatePocketRequest {
  readonly name: string;
  readonly goalAmount?: Money;
}

/** Avec la fin de l'IBAN : plusieurs comptes peuvent porter le même libellé. */
export function accountName({ label, ibanMasked }: Account): string {
  return `${label} …${ibanMasked.replace(/\s/g, '').slice(-4)}`;
}

export const ACCOUNT_TYPE_LABELS: Record<Account['type'], string> = {
  CHECKING: 'Compte courant',
  SAVINGS: 'Compte épargne',
};
