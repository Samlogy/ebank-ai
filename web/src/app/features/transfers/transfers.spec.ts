import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { authInterceptor } from '../../core/auth/auth.interceptor';
import { BrowserNavigation } from '../../core/auth/browser-navigation';
import { Account } from '../accounts/account';
import { Transfer } from './transfer';
import { TransferDetail } from './transfer-detail';
import { TransferNew } from './transfer-new';

const URL = '/api/v1/transfers';
const IBAN = 'FR7630006000011234567890189';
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
const savings: Account = {
  ...checking,
  id: 'a2',
  type: 'SAVINGS',
  label: 'Projet',
  ibanMasked: 'FR76 **** **** **** **** ***0 286',
  pockets: [],
};
const executed: Transfer = {
  id: 't1',
  status: 'EXECUTED',
  targetName: 'FR76 **** **** **** **** ***0 189',
  amount: eur('30.00'),
  label: 'Loyer',
  rejectionCode: null,
  createdAt: '2026-12-26T10:00:00Z',
  executedAt: '2026-12-26T10:00:00Z',
};
const stepUp = { code: 'STEP_UP_REQUIRED', transferId: 't1' };
const STEP_UP_URL = '/oauth2/authorization/keycloak?step_up=true&return_to=%2Ftransfers%2Ft1';

const goTo = vi.fn();
let backend: HttpTestingController;
let page: HTMLElement;
let fixture: ComponentFixture<unknown>;

beforeEach(() => {
  goTo.mockReset();
  TestBed.configureTestingModule({
    providers: [
      // Le vrai intercepteur : un code OTP manquant ne doit pas relancer une connexion simple.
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
  return [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === label);
}

async function click(label: string): Promise<void> {
  button(label)!.click();
  await settle();
}

async function fill(id: string, value: string): Promise<void> {
  const field = page.querySelector<HTMLInputElement | HTMLSelectElement>(`#${id}`)!;
  field.value = value;
  field.dispatchEvent(new Event(field instanceof HTMLSelectElement ? 'change' : 'input'));
  field.dispatchEvent(new Event('input'));
  await settle();
}

async function chooseOwn(id: string): Promise<void> {
  page.querySelector<HTMLInputElement>('input[value=OWN]')!.click();
  await settle();
  await fill('transfer-own', id);
}

describe('TransferNew', () => {
  let navigate: ReturnType<typeof vi.spyOn>;

  beforeEach(async () => {
    navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    show(TestBed.createComponent(TransferNew));
    await answer('/api/v1/accounts', [
      checking,
      savings,
      { ...savings, id: 'a3', label: 'Bloqué', status: 'FROZEN' },
    ]);
  });

  async function reviewIbanTransfer(): Promise<void> {
    await fill('transfer-source', 'a1');
    await fill('transfer-iban', 'fr76 3000 6000 0112 3456 7890 189');
    await fill('transfer-amount', '1 030,5');
    await fill('transfer-label', ' Loyer ');
    await click('Continuer');
  }

  it('AC14 should offer active accounts and pockets with their balance', () => {
    const options = [...page.querySelectorAll('#transfer-source option')].map((option) =>
      option.textContent?.replace(/\s/g, ' '),
    );
    expect(options).toEqual([
      'Choisir…',
      'Quotidien …0189 (1 000,50 €)',
      'Quotidien …0189 › Vacances (250,00 €)',
      'Projet …0286 (1 000,50 €)',
    ]);
  });

  it('AC14 should show a summary before sending anything', async () => {
    await reviewIbanTransfer();
    backend.expectNone(URL);
    expect(text('h1')).toBe('Vérifiez votre virement');
    expect(document.activeElement).toBe(page.querySelector('h1'));
    for (const expected of [
      'Quotidien',
      'FR76 3000 6000 0112 3456 7890 189',
      '1 030,50 €',
      'Loyer',
    ]) {
      expect(text('dl')).toContain(expected);
    }
    await click('Modifier');
    expect(page.querySelector<HTMLInputElement>('#transfer-amount')?.value).toBe('1 030,5');
  });

  it('AC14 should send the transfer then show its page', async () => {
    await reviewIbanTransfer();
    await click('Confirmer le virement');
    expect(button('Confirmer le virement')?.disabled).toBe(true);
    const sent = backend.expectOne(URL);
    const { request } = sent;
    expect(request.body).toEqual({
      sourceAccountId: 'a1',
      sourcePocketId: undefined,
      target: { type: 'IBAN', iban: IBAN },
      amount: eur('1030.5'),
      label: 'Loyer',
    });
    expect(request.headers.get('Idempotency-Key')).toMatch(/^[0-9a-f-]{36}$/);
    sent.flush(executed, { status: 201, statusText: 'x' });
    await settle();
    expect(navigate).toHaveBeenCalledExactlyOnceWith(['/transfers', 't1'], { replaceUrl: true });
  });

  it('AC14 should keep the same idempotency key for the whole form', async () => {
    await reviewIbanTransfer();
    const keys: (string | null)[] = [];
    for (let attempt = 0; attempt < 2; attempt++) {
      await click('Confirmer le virement');
      const sent = backend.expectOne(URL);
      keys.push(sent.request.headers.get('Idempotency-Key'));
      sent.flush(null, { status: 503, statusText: 'x' });
      await settle();
      expect(text('[role=alert]')).toContain('vous ne serez pas débité deux fois');
    }
    await click('Modifier');
    await fill('transfer-amount', '20');
    await click('Continuer');
    expect(text('dl')).toContain('20,00 €');
    await click('Confirmer le virement');
    const last = backend.expectOne(URL);
    expect(last.request.body).toMatchObject({ amount: eur('20') });
    keys.push(last.request.headers.get('Idempotency-Key'));
    last.flush(executed);
    await settle();
    expect(new Set(keys).size).toBe(1);

    show(TestBed.createComponent(TransferNew));
    await answer('/api/v1/accounts', [checking]);
    await reviewIbanTransfer();
    await click('Confirmer le virement');
    const other = backend.expectOne(URL);
    expect(other.request.headers.get('Idempotency-Key')).not.toBe(keys[0]);
    other.flush(executed);
    await settle();
  });

  it('AC14 should ask for an OTP when the bank requires it', async () => {
    await reviewIbanTransfer();
    await click('Confirmer le virement');
    await answer(URL, stepUp, 401);
    expect(goTo).toHaveBeenCalledExactlyOnceWith(STEP_UP_URL);
    expect(navigate).not.toHaveBeenCalled();
  });

  it.each([
    ['DAILY_LIMIT_EXCEEDED', 'plafond'],
    ['BENEFICIARY_NOT_FOUND', 'Aucun compte NovaBank'],
    ['ACCOUNT_NOT_ACTIVE', "n'est plus actif"],
    ['VALIDATION_ERROR', "Rien n'a été débité", 400],
    ['CUSTOMER_NOT_ACTIVE', "n'est pas actif", 403],
  ])('AC14 should explain the refusal %s', async (code, message, status = 422) => {
    await reviewIbanTransfer();
    await click('Confirmer le virement');
    await answer(URL, { code }, status);
    expect(text('[role=alert]')).toContain(message);
    expect(text('[role=alert]')).not.toContain('Réessayez');
    expect(button('Modifier')?.disabled).toBe(false);
  });

  it('AC14 should start over with a new key when the first request may have passed', async () => {
    await reviewIbanTransfer();
    await click('Confirmer le virement');
    const first = backend.expectOne(URL);
    first.flush({ code: 'IDEMPOTENCY_KEY_REUSED' }, { status: 422, statusText: 'x' });
    await settle();
    expect(text('[role=alert]')).toContain('Vérifiez vos comptes');
    expect(button('Confirmer le virement')).toBeUndefined();

    await click('Nouveau virement');
    await answer('/api/v1/accounts', [checking]);
    expect(text('h1')).toBe('Faire un virement');
    expect(page.querySelector<HTMLInputElement>('#transfer-amount')?.value).toBe('');
    await reviewIbanTransfer();
    await click('Confirmer le virement');
    const second = backend.expectOne(URL);
    expect(second.request.headers.get('Idempotency-Key')).not.toBe(
      first.request.headers.get('Idempotency-Key'),
    );
    second.flush(executed);
    await settle();
  });

  it('should not pull the customer back after leaving the page', async () => {
    await reviewIbanTransfer();
    await click('Confirmer le virement');
    fixture.destroy();
    backend.expectOne(URL).flush(executed);
    await new Promise((resolve) => setTimeout(resolve));
    expect(navigate).not.toHaveBeenCalled();
  });

  it.each([
    ['a1', 'p1', { sourceAccountId: 'a1', target: { type: 'POCKET', pocketId: 'p1' } }],
    [
      'p1',
      'a1',
      {
        sourceAccountId: 'a1',
        sourcePocketId: 'p1',
        target: { type: 'OWN_ACCOUNT', accountId: 'a1' },
      },
    ],
  ])('AC14 should move money from %s to %s', async (source, target, expected) => {
    await fill('transfer-source', source);
    await chooseOwn(target);
    await fill('transfer-amount', '10');
    await click('Continuer');
    await click('Confirmer le virement');
    const sent = backend.expectOne(URL);
    expect(sent.request.body).toMatchObject(expected);
    sent.flush(executed);
    await settle();
  });

  it('should explain every invalid field without leaving the form', async () => {
    await fill('transfer-iban', IBAN.replace('0189', '0198'));
    await fill('transfer-amount', '1,005');
    await fill('transfer-label', 'Loyer\tjanvier');
    await click('Continuer');
    expect(text('#transfer-source-error')).toContain('Choisissez');
    expect(text('#transfer-iban-error')).toContain('IBAN français');
    expect(text('#transfer-amount-error')).toContain('2 décimales');
    expect(text('#transfer-label-error')).toContain('tabulations');
    expect(document.activeElement?.id).toBe('transfer-source');
    expect(text('h1')).toBe('Faire un virement');
  });

  it('should refuse the same account on both sides', async () => {
    await fill('transfer-source', 'a1');
    await chooseOwn('a1');
    await fill('transfer-amount', '10');
    await click('Continuer');
    expect(text('#transfer-own-error')).toContain('différent');
  });
});

describe('TransferNew without accounts', () => {
  it('should report a loading failure, then the absence of active account', async () => {
    show(TestBed.createComponent(TransferNew));
    expect(text('[role=status]')).toContain('Chargement');
    await answer('/api/v1/accounts', null, 500);
    expect(text('[role=alert]')).toContain("n'ont pas pu être chargés");
    await click('Réessayer');
    await answer('/api/v1/accounts', []);
    expect(text()).toContain('Aucun compte actif');
  });
});

describe('TransferDetail', () => {
  const pending: Transfer = { ...executed, status: 'PENDING_SCA', executedAt: null };

  beforeEach(() => {
    const created = TestBed.createComponent(TransferDetail);
    created.componentRef.setInput('id', 't1');
    show(created);
  });

  it.each([
    [executed, 'Virement exécuté', '30,00 €'],
    [
      { ...executed, status: 'REJECTED', rejectionCode: 'INSUFFICIENT_FUNDS' },
      'Virement refusé',
      'Le solde est insuffisant',
    ],
    [{ ...executed, status: 'REJECTED', rejectionCode: 'NEW' }, 'Virement refusé', 'a refusé'],
    [{ ...executed, status: 'EXPIRED' }, 'Virement expiré', "n'a été débité"],
  ])('AC14 should show the result', async (transfer, title, detail) => {
    await answer(`${URL}/t1`, transfer);
    expect(text('h1')).toBe(title);
    expect(text()).toContain(detail);
    expect(button('Confirmer le virement')).toBeUndefined();
  });

  it('AC14 should execute the transfer only when the customer confirms it', async () => {
    await answer(`${URL}/t1`, pending);
    expect(text('h1')).toBe('Confirmez votre virement');
    expect(text('dl')).toContain('FR76 **** **** **** **** ***0 189');
    backend.expectNone(`${URL}/t1/confirm`);
    await click('Confirmer le virement');
    expect(button('Confirmer le virement')?.disabled).toBe(true);
    await answer(`${URL}/t1/confirm`, executed);
    expect(text('h1')).toBe('Virement exécuté');
    expect(document.activeElement).toBe(page.querySelector('h1'));
  });

  it('AC14 should ask for the OTP again when it is still missing', async () => {
    await answer(`${URL}/t1`, pending);
    await click('Confirmer le virement');
    await answer(`${URL}/t1/confirm`, stepUp, 401);
    expect(goTo).toHaveBeenCalledExactlyOnceWith(STEP_UP_URL);
    // Utilisable si le client revient de Keycloak avec « Précédent ».
    expect(button('Confirmer le virement')?.disabled).toBe(false);
  });

  it('should show the new status when the transfer expires during the confirmation', async () => {
    await answer(`${URL}/t1`, pending);
    await click('Confirmer le virement');
    await answer(`${URL}/t1/confirm`, { code: 'CONCURRENT_UPDATE' }, 409);
    await answer(`${URL}/t1`, { ...pending, status: 'EXPIRED' });
    expect(text('h1')).toBe('Virement expiré');
  });

  it('AC14 should retry a failed confirmation with the same idempotency key', async () => {
    const confirmWithKey = async (id: string, status: number) => {
      await click('Confirmer le virement');
      const sent = backend.expectOne(`${URL}/${id}/confirm`);
      sent.flush(status === 200 ? { ...executed, id } : null, { status, statusText: 'x' });
      await settle();
      return sent.request.headers.get('Idempotency-Key');
    };
    await answer(`${URL}/t1`, pending);
    const first = await confirmWithKey('t1', 503);
    expect(first).toMatch(/^[0-9a-f-]{36}$/);
    expect(text('[role=alert]')).toContain('Vous pouvez réessayer');
    expect(await confirmWithKey('t1', 200)).toBe(first);

    fixture.componentRef.setInput('id', 't2');
    fixture.detectChanges();
    await answer(`${URL}/t2`, { ...pending, id: 't2' });
    expect(await confirmWithKey('t2', 200)).not.toBe(first);
  });

  it.each([404, 400])('should not offer to retry an unknown transfer (%i)', async (status) => {
    await answer(`${URL}/t1`, { code: 'TRANSFER_NOT_FOUND' }, status);
    expect(text('h1')).toContain('introuvable');
    expect(button('Réessayer')).toBeUndefined();
  });
});
