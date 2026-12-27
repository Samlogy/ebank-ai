import { BulkLineModel, isBlank, lineChecks } from './bulk-transfer-form';

/** Bien plus que 50 lignes : au-delà, ce n'est pas le bon fichier. */
export const MAX_FILE_SIZE = 100_000;

export interface CsvImport {
  /**
   * Vide au moindre problème : reprendre les lignes justes les paierait deux fois quand le client
   * importerait son fichier corrigé.
   */
  readonly lines: readonly BulkLineModel[];
  /** À corriger dans le fichier, avec ses numéros de ligne. */
  readonly problems: readonly string[];
}

/** Excel en français enregistre souvent en Windows-1252 et non en UTF-8. */
export function decodeCsv(bytes: ArrayBuffer): string {
  try {
    return new TextDecoder('utf-8', { fatal: true }).decode(bytes);
  } catch {
    return new TextDecoder('windows-1252').decode(bytes);
  }
}

/** Format `iban;montant;libellé`. Le libellé est facultatif, comme la ligne d'en-tête. */
export function parseCsv(text: string): CsvImport {
  const lines: BulkLineModel[] = [];
  const problems: string[] = [];
  text
    .replace(/^\uFEFF/, '')
    .split(/\r\n|\r|\n/)
    .forEach((row, index) => {
      const cells = splitRow(row);
      if (index === 0 && cells?.[0].trim().toLowerCase() === 'iban') {
        if (!isHeader(cells)) {
          // Un libellé « 12 » dans la colonne des montants serait payé 12 €.
          problems.push('Ligne 1 : colonnes attendues dans cet ordre : iban;montant;libellé.');
        }
        return;
      }
      const [iban = '', amount = '', label = '', ...others] = cells ?? [];
      if (!cells || cells.length < 2 || others.some((cell) => cell.trim())) {
        if (row.trim()) {
          problems.push(`Ligne ${index + 1} : format attendu « iban;montant;libellé ».`);
        }
        return;
      }
      const line = {
        iban: iban.trim(),
        amount: amount.replace(/\s*€\s*$/, '').trim(),
        label: label.trim(),
      };
      if (isBlank(line)) {
        return;
      }
      lines.push(line);
      for (const field of ['iban', 'amount', 'label'] as const) {
        const message = lineChecks[field](line[field]);
        if (message) {
          problems.push(`Ligne ${index + 1} : ${message}`);
        }
      }
    });
  return { lines: problems.length ? [] : lines, problems };
}

function isHeader(cells: readonly string[]): boolean {
  const [, amount, label = '', ...others] = cells.map((cell) =>
    cell.trim().toLowerCase().normalize('NFD').replace(/\p{M}/gu, ''),
  );
  return amount === 'montant' && ['', 'libelle'].includes(label) && others.every((cell) => !cell);
}

/** `null` si un guillemet n'est pas refermé. */
function splitRow(row: string): string[] | null {
  const cells: string[] = [];
  let rest = row;
  for (;;) {
    const match = /^(?:\s*"((?:[^"]|"")*)"\s*|([^;"]*))(;|$)/.exec(rest);
    if (!match) {
      return null;
    }
    cells.push(match[1] === undefined ? match[2] : match[1].replaceAll('""', '"'));
    if (!match[3]) {
      return cells;
    }
    rest = rest.slice(match[0].length);
  }
}
