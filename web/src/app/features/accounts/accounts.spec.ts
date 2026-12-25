import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Account, Pocket } from './account';
import { AccountDetail } from './account-detail';
import { AccountList } from './account-list';

const URL = '/api/v1/accounts';
const eur = (amount: string) => ({ amount, currency: 'EUR' });

const pocket: Pocket = {
  id: 'p1',
  name: 'Vacances',
  balance: eur('250.00'),
  goalAmount: eur('1000.00'),
  status: 'ACTIVE',
};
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
  pockets: [pocket],
};

let backend: HttpTestingController;
let page: HTMLElement;
let fixture: ComponentFixture<unknown>;

beforeEach(() => {
  TestBed.configureTestingModule({
    providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
  });
  backend = TestBed.inject(HttpTestingController);
});

afterEach(() => backend.verify());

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
  return (element?.textContent ?? '').replace(/\s+/g, ' ');
}

/** jsdom ne connaît pas `Blob.text()`. */
function readText(blob: Blob): Promise<string> {
  return new Promise((resolve) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result as string);
    reader.readAsText(blob);
  });
}

function button(label: string): HTMLButtonElement | undefined {
  return [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === label);
}

async function click(label: string): Promise<void> {
  button(label)!.click();
  await settle();
}

async function fill(id: string, value: string): Promise<void> {
  const input = page.querySelector<HTMLInputElement>(`#${id}`)!;
  input.value = value;
  input.dispatchEvent(new Event('input'));
  await settle();
}

describe('AccountList', () => {
  beforeEach(() => {
    fixture = TestBed.createComponent(AccountList);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  it('AC10 should list accounts with their total balance', async () => {
    expect(text('[role=status]')).toContain('Chargement');
    await answer(URL, [checking, { ...checking, id: 'a2', type: 'SAVINGS', label: 'Projet' }]);
    expect(page.querySelectorAll('li').length).toBe(2);
    expect(text('li')).toContain('Quotidien');
    expect(text('li')).toContain('Compte courant');
    expect(text('li')).toContain('1 250,50 €');
    expect(page.querySelector('li a')?.getAttribute('href')).toBe('/accounts/a1');
  });

  it('should explain that the first account is being opened', async () => {
    await answer(URL, []);
    expect(text('li')).toContain("en cours d'ouverture");
    await click('Actualiser');
    await answer(URL, [checking]);
    expect(text('li')).toContain('Quotidien');
  });

  it('AC10 should report a loading failure and let the user retry', async () => {
    await answer(URL, null, 500);
    expect(text('[role=alert]')).toContain("n'ont pas pu être chargés");
    await click('Réessayer');
    await answer(URL, [checking]);
    expect(page.querySelector('[role=alert]')).toBeNull();
  });

  it('should open a savings account then refresh the list', async () => {
    await answer(URL, [checking]);
    await click('Ouvrir un compte épargne');
    expect(button('Ouvrir un compte épargne')?.disabled).toBe(true);
    const request = backend.expectOne({ method: 'POST', url: URL });
    expect(request.request.body).toEqual({ type: 'SAVINGS' });
    request.flush({ ...checking, id: 'a2' });
    await settle();
    await answer(URL, [checking, { ...checking, id: 'a2' }]);
    expect(text('[role=status]')).toContain('est ouvert');
    expect(page.querySelectorAll('li').length).toBe(2);
  });

  it.each([
    [409, { code: 'ACCOUNT_LIMIT_REACHED' }, 'nombre maximal'],
    [500, null, 'a échoué'],
  ])('should explain why the opening failed (%i)', async (status, body, message) => {
    await answer(URL, [checking]);
    await click('Ouvrir un compte épargne');
    await answer(URL, body, status);
    expect(text('[role=alert]')).toContain(message);
    expect(button('Ouvrir un compte épargne')?.disabled).toBe(false);
  });
});

describe('AccountDetail', () => {
  const write = vi.fn();

  beforeEach(() => {
    write.mockReset().mockResolvedValue(undefined);
    Object.defineProperty(navigator, 'clipboard', { value: { write }, configurable: true });
    vi.stubGlobal(
      'ClipboardItem',
      class {
        constructor(readonly content: Record<string, Promise<Blob>>) {}
      },
    );
    fixture = TestBed.createComponent(AccountDetail);
    fixture.componentRef.setInput('id', 'a1');
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  it('AC10 should show balances, masked IBAN and pocket progress', async () => {
    await answer(`${URL}/a1`, checking);
    for (const expected of ['1 250,50 €', '1 000,50 €', '***0 189', '250,00 € sur 1 000,00 €']) {
      expect(text()).toContain(expected);
    }
    const progress = page.querySelector('progress')!;
    expect([progress.getAttribute('value'), progress.getAttribute('max')]).toEqual([
      '250.00',
      '1000.00',
    ]);
  });

  it('AC10 should copy the full RIB only on demand', async () => {
    await answer(`${URL}/a1`, checking);
    backend.expectNone(`${URL}/a1/rib`);
    await click('Copier le RIB');
    // Avant la réponse du serveur : Safari l'exige.
    expect(write).toHaveBeenCalledOnce();
    await answer(`${URL}/a1/rib`, {
      holder: 'Alice Martin',
      iban: 'FR7630006000011234567890189',
      bic: 'NOVAFRPPXXX',
      bankName: 'NovaBank',
    });
    const copied = await write.mock.calls[0][0][0].content['text/plain'];
    expect(await readText(copied)).toBe(
      'Titulaire : Alice Martin\nIBAN : FR76 3000 6000 0112 3456 7890 189\nBIC : NOVAFRPPXXX\nBanque : NovaBank',
    );
    expect(text('[role=status]')).toContain('RIB copié');
    expect(text()).not.toContain('3000 6000');
  });

  it('should say so when the browser refuses the clipboard', async () => {
    write.mockRejectedValue(new Error('denied'));
    await answer(`${URL}/a1`, checking);
    await click('Copier le RIB');
    await answer(`${URL}/a1/rib`, { holder: 'A', iban: 'FR76', bic: 'B', bankName: 'N' });
    expect(text('[role=alert]')).toContain('pas pu être copié');
  });

  it('AC10 should create a pocket and refresh the account', async () => {
    await answer(`${URL}/a1`, { ...checking, pockets: [] });
    expect(text('ul')).toContain('Aucune pocket');
    await fill('pocket-name', ' Vacances ');
    await fill('pocket-goal', '1 000,5');
    await click('Créer la pocket');
    const request = backend.expectOne(`${URL}/a1/pockets`);
    expect(request.request.body).toEqual({ name: 'Vacances', goalAmount: eur('1000.5') });
    request.flush(pocket);
    await settle();
    await answer(`${URL}/a1`, checking);
    expect(text('[role=status]')).toContain('« Vacances » créée');
    expect(text('ul')).toContain('Vacances');
    expect(page.querySelector<HTMLInputElement>('#pocket-name')?.value).toBe('');
    expect(page.querySelector('.error')).toBeNull();
  });

  it.each(['0', '0,00', '-5', '1,005', 'abc'])('should refuse the goal %s', async (goal) => {
    await answer(`${URL}/a1`, checking);
    await fill('pocket-name', 'A');
    await fill('pocket-goal', goal);
    await click('Créer la pocket');
    expect(text('#pocket-goal-error')).toContain('Montant positif');
  });

  it('should require a name', async () => {
    await answer(`${URL}/a1`, checking);
    await click('Créer la pocket');
    expect(text('#pocket-name-error')).toContain('Donnez un nom');
  });

  it.each([
    [{ code: 'POCKET_NAME_TAKEN' }, '[role=alert]', 'porte déjà ce nom'],
    [
      { code: 'VALIDATION_ERROR', errors: [{ field: 'goalAmount.amount', message: 'refusé' }] },
      '#pocket-goal-error',
      'refusé',
    ],
    [{ code: 'POCKET_LIMIT_REACHED' }, '[role=alert]', 'nombre maximal'],
    [null, '[role=alert]', 'a échoué'],
  ])('should place the server error %j', async (body, selector, message) => {
    await answer(`${URL}/a1`, checking);
    await fill('pocket-name', 'Vacances');
    await click('Créer la pocket');
    await answer(`${URL}/a1/pockets`, body, 409);
    expect(text(selector)).toContain(message);
  });

  it('should accept a name again once the pocket using it is closed', async () => {
    await answer(`${URL}/a1`, checking);
    await fill('pocket-name', 'Vacances');
    await click('Créer la pocket');
    await answer(`${URL}/a1/pockets`, { code: 'POCKET_NAME_TAKEN' }, 409);
    await click('Clôturer');
    await answer(`${URL}/a1/pockets/p1/close`, { ...pocket, status: 'CLOSED' });
    await answer(`${URL}/a1`, { ...checking, pockets: [] });
    await click('Créer la pocket');
    await answer(`${URL}/a1/pockets`, { ...pocket, id: 'p2' });
    await answer(`${URL}/a1`, checking);
    expect(text('[role=status]')).toContain('créée');
  });

  it('should remove the form when the account was frozen meanwhile', async () => {
    await answer(`${URL}/a1`, checking);
    await fill('pocket-name', 'A');
    await click('Créer la pocket');
    await answer(`${URL}/a1/pockets`, { code: 'ACCOUNT_NOT_ACTIVE' }, 422);
    await answer(`${URL}/a1`, { ...checking, status: 'FROZEN' });
    expect(page.querySelector('form')).toBeNull();
    expect(text()).toContain("n'est pas actif");
  });

  it('should report a loading failure, a retry, then a failed closing', async () => {
    await answer(`${URL}/a1`, null, 500);
    expect(text('[role=alert]')).toContain("n'a pas pu être chargé");
    await click('Réessayer');
    await answer(`${URL}/a1`, checking);
    await click('Clôturer');
    await answer(`${URL}/a1/pockets/p1/close`, null, 500);
    expect(text('[role=alert]')).toContain('clôture a échoué');
    expect(button('Clôturer')?.disabled).toBe(false);
  });

  it('AC10 should close a pocket and refresh the account', async () => {
    document.body.append(page);
    await answer(`${URL}/a1`, checking);
    await click('Clôturer');
    await answer(`${URL}/a1/pockets/p1/close`, { ...pocket, status: 'CLOSED' });
    await answer(`${URL}/a1`, { ...checking, pockets: [] });
    expect(text('[role=status]')).toContain('« Vacances » clôturée');
    expect(document.activeElement?.textContent).toBe('Pockets');
    expect(text('ul')).toContain('Aucune pocket');
  });

  it('AC10 should explain that a pocket with money cannot be closed', async () => {
    await answer(`${URL}/a1`, checking);
    await click('Clôturer');
    await answer(`${URL}/a1/pockets/p1/close`, { code: 'POCKET_NOT_EMPTY' }, 409);
    expect(text('[role=alert]')).toContain('videz-la');
    expect(text('ul')).toContain('Vacances');
  });

  it.each([404, 400])('should not offer to retry an unknown account (%i)', async (status) => {
    await answer(`${URL}/a1`, { code: 'ACCOUNT_NOT_FOUND' }, status);
    expect(text('h1')).toContain('introuvable');
    expect(button('Réessayer')).toBeUndefined();
  });

  it('should not offer new pockets on a frozen account', async () => {
    await answer(`${URL}/a1`, { ...checking, status: 'FROZEN' });
    expect(page.querySelector('form')).toBeNull();
    expect(text()).toContain("n'est pas actif");
  });
});

describe('access denied', () => {
  it.each([
    ['CUSTOMER_NOT_ACTIVE', "n'est pas actif"],
    ['ACCESS_DENIED', 'réservée aux clients'],
  ])('should explain %s without offering to retry', async (code, message) => {
    for (const type of [AccountList, AccountDetail]) {
      const created = TestBed.createComponent<AccountList | AccountDetail>(type);
      fixture = created;
      if (type === AccountDetail) {
        created.componentRef.setInput('id', 'a1');
      }
      page = created.nativeElement as HTMLElement;
      created.detectChanges();
      await answer(type === AccountDetail ? `${URL}/a1` : URL, { code }, 403);
      expect(text('[role=alert]')).toContain(message);
      expect(button('Réessayer')).toBeUndefined();
      created.destroy();
    }
  });
});
