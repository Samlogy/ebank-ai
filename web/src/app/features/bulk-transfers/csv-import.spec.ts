import { totalOf } from './bulk-transfer-form';
import { decodeCsv, parseCsv } from './csv-import';

const IBAN = 'FR7630006000011234567890189';

describe('parseCsv', () => {
  it('AC9 should read lines with or without header, label, quotes and blank rows', () => {
    const { lines, problems } = parseCsv(
      `\uFEFFIBAN;Montant;Libellé\r\n${IBAN};1 234,56;"Repas; ""chez Paul"""\r\n\r\n;;\r\n${IBAN};5\r\n`,
    );
    expect(problems).toEqual([]);
    expect(lines).toEqual([
      { iban: IBAN, amount: '1 234,56', label: 'Repas; "chez Paul"' },
      { iban: IBAN, amount: '5', label: '' },
    ]);
    expect(parseCsv(`${IBAN};5;x`).lines).toHaveLength(1);
  });

  it('AC9 should report every invalid field with its line in the file', () => {
    const { lines, problems } = parseCsv(
      `iban;montant;libellé\n${IBAN};1,005;x\nFR00;-1;${'x'.repeat(141)}`,
    );
    // Rien n'est repris, même la ligne juste : elle serait payée deux fois au prochain import.
    expect(lines).toEqual([]);
    expect(problems).toHaveLength(4);
    expect(problems[0]).toMatch(/^Ligne 2 : Montant/);
    expect(problems[1]).toMatch(/^Ligne 3 : IBAN/);
    expect(problems[3]).toMatch(/^Ligne 3 : 140/);
  });

  it.each([`${IBAN},5,x`, `${IBAN};5;x;y`, `${IBAN};5;"x`, `${IBAN};5;"x"y`])(
    'AC9 should import nothing from a file with another format: %s',
    (row) => {
      const { lines, problems } = parseCsv(`${IBAN};5;x\n${row}`);
      expect(lines).toEqual([]);
      expect(problems).toEqual(['Ligne 2 : format attendu « iban;montant;libellé ».']);
    },
  );

  it.each(['iban;libellé;montant', 'iban', 'iban;montant;libellé;date'])(
    'AC9 should refuse the columns %s: a label could be paid as an amount',
    (header) => {
      const { lines, problems } = parseCsv(`${header}\n${IBAN};12;150,00`);
      expect(lines).toEqual([]);
      expect(problems[0]).toContain('colonnes attendues');
    },
  );

  it.each(['IBAN;Montant', 'iban; MONTANT ;Libelle;'])(
    'AC9 should accept the header %s',
    (header) => {
      expect(parseCsv(`${header}\n${IBAN};1 200,00 €;x`)).toEqual({
        lines: [{ iban: IBAN, amount: '1 200,00', label: 'x' }],
        problems: [],
      });
    },
  );

  it('AC9 should decode the files saved by Excel in French', () => {
    expect(decodeCsv(new Uint8Array([0x63, 0x61, 0x66, 0xe9]).buffer)).toBe('café');
    expect(decodeCsv(new TextEncoder().encode('café').buffer as ArrayBuffer)).toBe('café');
  });
});

describe('totalOf', () => {
  it.each([
    [[], '0.00'],
    [['0,05'], '0.05'],
    // 0.1 + 0.2 en nombres flottants donnerait 0.30000000000000004.
    [['0,1', '0.2'], '0.30'],
    [['1 000,5', 'abc', '', '-3', '9999999999999,99'], '10000000001000.49'],
  ])('AC9 should add the valid amounts of %j exactly', (amounts, expected) => {
    expect(totalOf(amounts.map((amount) => ({ iban: '', amount, label: '' }))).amount).toBe(
      expected,
    );
  });
});
