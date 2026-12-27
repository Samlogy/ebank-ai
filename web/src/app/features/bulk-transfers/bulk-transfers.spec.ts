import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { authInterceptor } from '../../core/auth/auth.interceptor';
import { BrowserNavigation } from '../../core/auth/browser-navigation';
import { Account } from '../accounts/account';
import { BulkTransfer, BulkTransferPreview } from './bulk-transfer';
import { BulkTransferDetail } from './bulk-transfer-detail';
import { BulkTransferNew } from './bulk-transfer-new';

const URL = '/api/v1/bulk-transfers';
const BOB = 'FR7630006000011234567890189';
const CAROL = 'FR1420041010050500013M02606';
const eur = (amount: string) => ({ amount, currency: 'EUR' });

const checking: Account = {
  id: 'a1',
  type: 'CHECKING',
  label: 'Quotidien',
  ibanMasked: 'FR76 **** **** **** **** ***0 189',
  bic: 'NOVAFRPPXXX',
  currency: 'EUR',
  status: 'ACTIVE',
  mainBalance: eur('1000.50'),
  totalBalance: eur('1250.50'),
  pockets: [
    { id: 'p1', name: 'Vacances', balance: eur('250.00'), goalAmount: null, status: 'ACTIVE' },
  ],
};
const savings: Account = { ...checking, id: 'a2', type: 'SAVINGS', label: 'Projet', pockets: [] };
const preview: BulkTransferPreview = {
  total: eur('30.50'),
  fees: eur('0.00'),
  warnings: [],
  errors: [],
};
const line = {
  lineNo: 1,
  ibanMasked: 'FR76 **** **** **** **** ***0 189',
  amount: eur('10.50'),
  label: 'Repas',
  status: 'EXECUTED',
  errorCode: null,
} as const;
const executed: BulkTransfer = {
  id: 'b1',
  status: 'EXECUTED',
  total: eur('30.50'),
  label: 'Voyage',
  rejectionCode: null,
  createdAt: '2026-12-27T10:00:00Z',
  executedAt: '2026-12-27T10:00:00Z',
  lines: [line, { ...line, lineNo: 2, amount: eur('20.00'), label: null }],
};
const stepUp = { code: 'STEP_UP_REQUIRED', bulkTransferId: 'b1' };
const STEP_UP_URL = '/oauth2/authorization/keycloak?step_up=true&return_to=%2Fbulk-transfers%2Fb1';

const goTo = vi.fn();
let backend: HttpTestingController;
let page: HTMLElement;
let fixture: ComponentFixture<unknown>;

beforeEach(() => {
  goTo.mockReset();
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(withInterceptors([authInterceptor])),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: BrowserNavigation, useValue: { goTo } },
    ],
  });
  backend = TestBed.inject(HttpTestingController);
});

afterEach(() => backend.verify());

function show(created: ComponentFixture<unknown>): void {
  fixture = created;
  page = created.nativeElement as HTMLElement;
  document.body.append(page);
  created.detectChanges();
}

/** Laisse passer les promesses et le rendu ; `whenStable` attendrait les réponses HTTP. */
async function settle(): Promise<void> {
  await new Promise((resolve) => setTimeout(resolve));
  fixture.detectChanges();
}

async function answer(url: string, body: object | null, status = 200): Promise<void> {
  backend.expectOne(url).flush(body, { status, statusText: 'x' });
  await settle();
}

function text(selector = ''): string {
  const element = selector ? page.querySelector(selector) : page;
  return (element?.textContent ?? '').replace(/\s+/g, ' ').trim();
}

function button(label: string): HTMLButtonElement | undefined {
  return [...page.querySelectorAll('button')].find(
    (b) => (b.getAttribute('aria-label') ?? b.textContent?.trim()) === label,
  );
}

async function click(label: string): Promise<void> {
  button(label)!.click();
  await settle();
}

function value(id: string): string | undefined {
  return page.querySelector<HTMLInputElement>(`#${id}`)?.value;
}

async function fill(id: string, content: string): Promise<void> {
  const field = page.querySelector<HTMLInputElement | HTMLSelectElement>(`#${id}`)!;
  field.value = content;
  field.dispatchEvent(new Event(field instanceof HTMLSelectElement ? 'change' : 'input'));
  field.dispatchEvent(new Event('input'));
  await settle();
}

async function fillLine(no: number, iban: string, amount: string, label = ''): Promise<void> {
  await fill(`bulk-iban-${no}`, iban);
  await fill(`bulk-amount-${no}`, amount);
  await fill(`bulk-line-label-${no}`, label);
}

async function importFile(content: string): Promise<void> {
  const input = page.querySelector<HTMLInputElement>('#bulk-csv')!;
  Object.defineProperty(input, 'files', { configurable: true, value: [new File([content], 'a')] });
  input.dispatchEvent(new Event('change'));
  await settle();
  await settle();
}

describe('BulkTransferNew', () => {
  let navigate: ReturnType<typeof vi.spyOn>;

  beforeEach(async () => {
    navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    show(TestBed.createComponent(BulkTransferNew));
    await answer('/api/v1/accounts', [
      checking,
      savings,
      { ...savings, id: 'a3', status: 'FROZEN' },
    ]);
  });

  async function enter(): Promise<void> {
    await fill('bulk-source', 'a1');
    await fill('bulk-label', ' Voyage ');
    await fillLine(1, 'fr76 3000 6000 0112 3456 7890 189', '10,5', ' Repas ');
    await fillLine(2, CAROL, '20');
  }

  async function review(result: BulkTransferPreview = preview): Promise<void> {
    await enter();
    await click('Vérifier');
    await answer(`${URL}/preview`, result);
  }

  it('AC9 should say when the total leaves out an invalid amount', async () => {
    await enter();
    await fill('bulk-amount-2', '1.234,56');
    expect(text('.total')).toContain('10,50 € pour 2 lignes (sans 1 montant à corriger)');
  });

  it('AC9 should warn when the balance is lower than the total', async () => {
    await review({ ...preview, total: eur('1000.50') });
    expect(page.querySelector('.warning')).toBeNull();
    await click('Modifier');
    await click('Vérifier');
    await answer(`${URL}/preview`, { ...preview, total: eur('1000.51') });
    expect(text('.warning')).toContain('solde');
  });

  it('AC9 should offer active accounts, but not their pockets', () => {
    const options = [...page.querySelectorAll('#bulk-source option')].map((o) => o.textContent);
    expect(options).toHaveLength(3);
    expect(options.join()).not.toContain('Vacances');
  });

  it('AC9 should add and remove lines, and always show the total', async () => {
    await enter();
    expect(text('.total')).toContain('30,50 € pour 2 lignes');
    expect(button('Supprimer la ligne 1')?.disabled).toBe(true);

    await click('Ajouter une ligne');
    expect(document.activeElement?.id).toBe('bulk-iban-3');
    await fillLine(3, BOB, '1');
    expect(text('.total')).toContain('31,50 € pour 3 lignes');

    await click('Supprimer la ligne 1');
    expect(text('.total')).toContain('21,00 € pour 2 lignes');
    expect(value('bulk-iban-1')).toBe(CAROL);
    expect(value('bulk-amount-2')).toBe('1');
    expect(document.activeElement).toBe(button('Ajouter une ligne'));
  });

  it('AC9 should preview, confirm, then show the page of the bulk transfer', async () => {
    await enter();
    await click('Vérifier');
    expect(button('Vérifier')?.disabled).toBe(true);
    const body = {
      sourceAccountId: 'a1',
      label: 'Voyage',
      lines: [
        { iban: BOB, amount: eur('10.5'), label: 'Repas' },
        { iban: CAROL, amount: eur('20'), label: undefined },
      ],
    };
    const checked = backend.expectOne(`${URL}/preview`);
    expect(checked.request.body).toEqual(body);
    checked.flush({
      ...preview,
      // Différent du total de la page : c'est celui de la banque qui doit s'afficher.
      total: eur('30.51'),
      warnings: [
        { field: 'lines[1].iban', code: 'DUPLICATE_BENEFICIARY', message: 'Même bénéficiaire' },
      ],
    });
    await settle();
    backend.expectNone(URL);
    expect(text('h1')).toBe('Vérifiez votre virement groupé');
    expect(document.activeElement).toBe(page.querySelector('h1'));
    expect(text('dl')).toContain('30,51 € pour 2 lignes, frais : 0,00 €');
    expect(text('.warning')).toContain('Ligne 2 : Même bénéficiaire');
    expect(page.querySelectorAll('tbody tr')).toHaveLength(2);

    await click('Confirmer le virement groupé');
    expect(button('Confirmer le virement groupé')?.disabled).toBe(true);
    const sent = backend.expectOne(URL);
    expect(sent.request.body).toEqual(body);
    expect(sent.request.headers.get('Idempotency-Key')).toMatch(/^[0-9a-f-]{36}$/);
    sent.flush(executed, { status: 201, statusText: 'x' });
    await settle();
    expect(navigate).toHaveBeenCalledExactlyOnceWith(['/bulk-transfers', 'b1'], {
      replaceUrl: true,
    });
  });

  it('AC9 should show and send what the bank checked, even if the form changed meanwhile', async () => {
    await enter();
    await click('Vérifier');
    await fill('bulk-source', 'a2');
    await fill('bulk-amount-1', '999');
    await answer(`${URL}/preview`, preview);
    expect(text('dl')).toContain('Quotidien');
    expect(text('tbody')).toContain('10,50 €');
    await click('Confirmer le virement groupé');
    const sent = backend.expectOne(URL);
    expect(sent.request.body).toMatchObject({
      sourceAccountId: 'a1',
      lines: [{ amount: eur('10.5') }, { amount: eur('20') }],
    });
    sent.flush(executed);
    await settle();
  });

  it('AC9 should show the errors of the bank on their line, even once lines have moved', async () => {
    await enter();
    await click('Ajouter une ligne');
    await fillLine(3, BOB, '1');
    await click('Vérifier');
    await answer(`${URL}/preview`, {
      ...preview,
      errors: [
        { field: 'lines[1].iban', code: 'BENEFICIARY_NOT_FOUND', message: 'x' },
        { field: 'lines[2].amount', code: 'NEW', message: 'Montant refusé' },
      ],
    });
    expect(text('h1')).toBe('Faire un virement groupé');
    expect(text('[role=alert]')).toContain('Ligne 3 : Montant refusé');
    expect(text('#bulk-iban-error-2')).toContain('Aucun compte NovaBank');
    expect(document.activeElement?.id).toBe('bulk-iban-2');

    await click('Supprimer la ligne 1');
    expect(text('#bulk-iban-error-1')).toContain('Aucun compte NovaBank');
    expect(page.querySelector('#bulk-iban-error-2')).toBeNull();
    await fill('bulk-iban-1', BOB);
    expect(page.querySelector('.error')).toBeNull();
  });

  it('AC9 should forget the refusal of an IBAN when the source account changes', async () => {
    await enter();
    await click('Vérifier');
    await answer(`${URL}/preview`, {
      ...preview,
      errors: [{ field: 'lines[0].iban', code: 'SAME_ACCOUNT', message: 'x' }],
    });
    expect(text('#bulk-iban-error-1')).toContain('identiques');
    await fill('bulk-source', 'a2');
    expect(page.querySelector('.error')).toBeNull();
    await click('Vérifier');
    await answer(`${URL}/preview`, preview);
    expect(text('h1')).toBe('Vérifiez votre virement groupé');
  });

  it('AC9 should ask the bank again about an IBAN it refused', async () => {
    await enter();
    await click('Vérifier');
    const errors = [{ field: 'lines[0].iban', code: 'ACCOUNT_NOT_ACTIVE', message: 'x' }];
    await answer(`${URL}/preview`, { ...preview, errors });
    expect(text('#bulk-iban-error-1')).toContain("n'est plus actif");
    await click('Vérifier');
    await answer(`${URL}/preview`, preview);
    expect(text('h1')).toBe('Vérifiez votre virement groupé');
  });

  it('AC9 should come back to the table when a line is refused at the last moment', async () => {
    await review();
    await click('Confirmer le virement groupé');
    const errors = [{ field: 'lines[1].iban', code: 'BENEFICIARY_NOT_FOUND', message: 'x' }];
    await answer(URL, { code: 'INVALID_LINES', errors }, 422);
    expect(text('h1')).toBe('Faire un virement groupé');
    expect(text('[role=alert]')).toContain("Rien n'a été débité");
    expect(text('#bulk-iban-error-2')).toContain('Aucun compte NovaBank');
  });

  it('should explain every invalid field without asking the bank', async () => {
    await fillLine(1, 'FR00', '1,005', 'a\tb');
    await click('Vérifier');
    backend.expectNone(`${URL}/preview`);
    expect(text('#bulk-source-error')).toContain('Choisissez');
    expect(text('#bulk-iban-error-1')).toContain('IBAN français');
    expect(text('#bulk-amount-error-1')).toContain('2 décimales');
    expect(text('#bulk-line-label-error-1')).toContain('tabulations');
    expect(text('#bulk-iban-error-2')).toContain('IBAN français');
    expect(document.activeElement?.id).toBe('bulk-source');
  });

  it('should let the customer retry a failed check', async () => {
    await enter();
    await click('Vérifier');
    await answer(`${URL}/preview`, null, 503);
    expect(text('[role=alert]')).toContain('Vous pouvez réessayer');
    expect(button('Vérifier')?.disabled).toBe(false);
  });

  // ---------- import CSV ----------

  it('AC9 should import a CSV file after the lines already entered', async () => {
    await fillLine(1, BOB, '1');
    await importFile(`iban;montant;libellé\n${CAROL};2,50;Hôtel`);
    expect(text('[role=status]')).toBe('Lignes importées : 1.');
    expect(value('bulk-iban-1')).toBe(BOB);
    expect(value('bulk-amount-2')).toBe('2,50');
    expect(value('bulk-line-label-2')).toBe('Hôtel');
    expect(text('.total')).toContain('3,50 € pour 2 lignes');
  });

  it('AC9 should report the errors of the file, then import it once corrected', async () => {
    await fillLine(1, BOB, '1');
    for (const wrong of ['1,005;', '1;x;y']) {
      await importFile(`${CAROL};7;\n${BOB};${wrong}`);
      expect(text('[role=status]')).toContain("Rien n'a été importé");
      expect(text('[role=status]')).toContain('Ligne 2 :');
      expect(value('bulk-iban-1')).toBe(BOB);
      expect(value('bulk-iban-2')).toBe('');
    }
    // Chaque bénéficiaire du fichier n'apparaît qu'une fois.
    await importFile(`${CAROL};7;\n${BOB};1;`);
    expect(text('.total')).toContain('9,00 € pour 3 lignes');
  });

  it('AC9 should report a file that cannot be read', async () => {
    const read = vi.spyOn(File.prototype, 'arrayBuffer').mockRejectedValue(new Error('x'));
    await importFile('x');
    read.mockRestore();
    expect(text('[role=status]')).toContain("n'a pas pu être lu");
  });

  it('AC9 should refuse more than fifty lines, an empty file and a huge one', async () => {
    await importFile(`${BOB};1\n`.repeat(51));
    expect(text('[role=status]')).toContain('51 lignes au total, 50 au maximum');
    expect(text('.total')).toContain('2 lignes');
    await importFile('');
    expect(text('[role=status]')).toContain('aucune ligne');
    await importFile('x'.repeat(100_001));
    expect(text('[role=status]')).toContain('trop volumineux');

    await importFile(`${BOB};1\n`.repeat(50));
    expect(text('.total')).toContain('50,00 € pour 50 lignes (maximum atteint)');
    await click('Ajouter une ligne');
    expect(text('.total')).toContain('50 lignes');
  });

  // ---------- envoi ----------

  it('AC9 should ask for an OTP when the bank requires it', async () => {
    await review();
    await click('Confirmer le virement groupé');
    await answer(URL, stepUp, 401);
    expect(goTo).toHaveBeenCalledExactlyOnceWith(STEP_UP_URL);
    expect(navigate).not.toHaveBeenCalled();
  });

  it('AC9 should keep the same idempotency key until another bulk transfer', async () => {
    const send = async (body: object | null, status: number) => {
      await click('Confirmer le virement groupé');
      const sent = backend.expectOne(URL);
      sent.flush(body, { status, statusText: 'x' });
      await settle();
      return sent.request.headers.get('Idempotency-Key');
    };
    await review();
    const first = await send(null, 503);
    expect(text('[role=alert]')).toContain('vous ne serez pas débité deux fois');
    // Modifier ne change pas la clé, et la page ne doit pas affirmer que rien n'a été débité.
    await click('Modifier');
    expect(text('[role=alert]')).toContain('vous ne serez pas débité deux fois');
    await click('Vérifier');
    const errors = [{ field: 'lines[1].iban', code: 'BENEFICIARY_NOT_FOUND', message: 'x' }];
    await answer(`${URL}/preview`, { ...preview, errors });
    expect(text()).not.toContain("Rien n'a été débité");
    await click('Vérifier');
    await answer(`${URL}/preview`, null, 503);
    expect(text()).not.toContain("Rien n'a été débité");
    expect(text()).toContain('vous ne serez pas débité deux fois');
    await click('Vérifier');
    await answer(`${URL}/preview`, preview);
    expect(await send({ code: 'IDEMPOTENCY_KEY_REUSED' }, 422)).toBe(first);
    expect(text('[role=alert]')).toContain('Vérifiez vos comptes');
    expect(button('Confirmer le virement groupé')).toBeUndefined();

    await click('Nouveau virement groupé');
    await answer('/api/v1/accounts', [checking]);
    expect(value('bulk-iban-1')).toBe('');
    await review();
    expect(await send(executed, 201)).not.toBe(first);
  });

  it('should explain a refusal of the whole bulk transfer', async () => {
    await review();
    await click('Confirmer le virement groupé');
    await answer(URL, { code: 'DAILY_LIMIT_EXCEEDED' }, 422);
    expect(text('[role=alert]')).toContain('plafond');
    await click('Modifier');
    expect(value('bulk-amount-1')).toBe('10,5');
  });

  it('should not pull the customer back after leaving the page', async () => {
    await review();
    await click('Confirmer le virement groupé');
    fixture.destroy();
    backend.expectOne(URL).flush(executed);
    await new Promise((resolve) => setTimeout(resolve));
    expect(navigate).not.toHaveBeenCalled();
  });
});

describe('BulkTransferDetail', () => {
  const as = (status: BulkTransfer['status'], rejectionCode: string | null = null) => ({
    ...executed,
    status,
    rejectionCode,
    lines: executed.lines.map((l) => ({ ...l, status })),
  });

  beforeEach(() => {
    const created = TestBed.createComponent(BulkTransferDetail);
    created.componentRef.setInput('id', 'b1');
    show(created);
  });

  it.each([
    [as('EXECUTED'), 'Virement groupé exécuté', 'Exécuté'],
    [as('REJECTED', 'INSUFFICIENT_FUNDS'), 'Virement groupé refusé', 'Le solde est insuffisant'],
    [as('EXPIRED'), 'Virement groupé expiré', 'Non exécuté'],
  ])('AC9 should show the result line by line', async (transfer, title, detail) => {
    await answer(`${URL}/b1`, transfer);
    expect(text('h1')).toBe(title);
    expect(text()).toContain(detail);
    expect(page.querySelectorAll('tbody tr')).toHaveLength(2);
    const cells = [...page.querySelectorAll('tbody tr:first-child :is(th, td)')].map((td) =>
      td.textContent?.replace(/\s/g, ' '),
    );
    expect(cells.slice(0, 4)).toEqual(['1', line.ibanMasked, '10,50 €', 'Repas']);
    expect(button('Confirmer le virement groupé')).toBeUndefined();
  });

  it('AC9 should name the line that made the bank refuse the bulk transfer', async () => {
    const refused = as('REJECTED', 'BENEFICIARY_NOT_FOUND');
    refused.lines[1] = { ...refused.lines[1], errorCode: 'BENEFICIARY_NOT_FOUND' } as never;
    await answer(`${URL}/b1`, refused);
    const results = [...page.querySelectorAll('tbody td:last-child')].map((td) => td.textContent);
    expect(results[0]).toBe('Non exécuté');
    expect(results[1]).toContain('Aucun compte NovaBank');
  });

  it('AC9 should execute only when the customer confirms, with the same key on retry', async () => {
    await answer(`${URL}/b1`, as('PENDING_SCA'));
    expect(text('h1')).toBe('Confirmez votre virement groupé');
    const confirm = async (body: object | null, status: number) => {
      await click('Confirmer le virement groupé');
      const sent = backend.expectOne(`${URL}/b1/confirm`);
      sent.flush(body, { status, statusText: 'x' });
      await settle();
      return sent.request.headers.get('Idempotency-Key');
    };
    const first = await confirm(stepUp, 401);
    expect(goTo).toHaveBeenCalledExactlyOnceWith(STEP_UP_URL);
    expect(await confirm(null, 503)).toBe(first);
    expect(text('[role=alert]')).toContain('Vous pouvez réessayer');
    expect(await confirm(executed, 200)).toBe(first);
    expect(text('h1')).toBe('Virement groupé exécuté');
  });

  it('should show the new status when it expires during the confirmation', async () => {
    await answer(`${URL}/b1`, as('PENDING_SCA'));
    await click('Confirmer le virement groupé');
    await answer(`${URL}/b1/confirm`, { code: 'CONCURRENT_UPDATE' }, 409);
    await answer(`${URL}/b1`, as('EXPIRED'));
    expect(text('h1')).toBe('Virement groupé expiré');
  });

  it('should not offer to retry an unknown bulk transfer', async () => {
    await answer(`${URL}/b1`, { code: 'BULK_TRANSFER_NOT_FOUND' }, 404);
    expect(text('h1')).toContain('introuvable');
    expect(button('Réessayer')).toBeUndefined();
  });
});
