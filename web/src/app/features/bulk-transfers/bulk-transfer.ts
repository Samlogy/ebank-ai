import { Money } from '../../shared/money.pipe';
import { Transfer } from '../transfers/transfer';

export const MIN_LINES = 2;
export const MAX_LINES = 50;

export interface BulkTransferRequest {
  readonly sourceAccountId: string;
  readonly label?: string;
  readonly lines: readonly {
    readonly iban: string;
    readonly amount: Money;
    readonly label?: string;
  }[];
}

/** `field` compte les lignes à partir de 0, ex. `lines[3].iban`. */
export interface Finding {
  readonly field: string;
  readonly code: string;
  readonly message: string;
}

export interface BulkTransferPreview {
  readonly total: Money;
  readonly fees: Money;
  readonly warnings: readonly Finding[];
  readonly errors: readonly Finding[];
}

export interface BulkTransfer {
  readonly id: string;
  readonly status: Transfer['status'];
  readonly total: Money;
  readonly label: string | null;
  readonly rejectionCode: string | null;
  readonly createdAt: string;
  readonly executedAt: string | null;
  readonly lines: readonly BulkTransferLine[];
}

export interface BulkTransferLine {
  readonly lineNo: number;
  readonly ibanMasked: string;
  readonly amount: Money;
  readonly label: string | null;
  readonly status: Transfer['status'];
  /** Seulement sur une ligne qui a fait refuser le lot. */
  readonly errorCode: string | null;
}

/** Position de la ligne à partir de 0, et champ concerné ; `null` si l'erreur porte sur autre chose. */
export function locate({ field }: Finding): { index: number; property: string } | null {
  const match = /^lines\[(\d+)\]\.(\w+)$/.exec(field);
  return match ? { index: Number(match[1]), property: match[2] } : null;
}

/** Ex. « Ligne 4 : 2 décimales au maximum », numérotée comme dans le tableau. */
export function describe(finding: Finding): string {
  const place = locate(finding);
  return place ? `Ligne ${place.index + 1} : ${finding.message}` : finding.message;
}
