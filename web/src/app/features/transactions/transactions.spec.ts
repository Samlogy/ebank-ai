import { Location } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  TestRequest,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { BrowserNavigation } from '../../core/auth/browser-navigation';
import { Account } from '../accounts/account';
import { Transaction, byDay } from './transaction';
import { TransactionList } from './transaction-list';

const URL = '/api/v1/transactions';
const T1 = '00000000-0000-4000-8000-000000000001';
const T2 = '00000000-0000-4000-8000-000000000002';
const T9 = '00000000-0000-4000-8000-000000000009';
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
const rent: Transaction = {
  id: T1,
  accountId: 'a1',
  pocketId: null,
  direction: 'OUT',
  amount: eur('750.00'),
  label: 'Loyer mars',
  counterpartyName: 'Bob Durand',
  counterpartyIbanMasked: 'FR76 **** **** **** **** ***0 286',
  type: 'TRANSFER',
  category: null,
  merchant: null,
  bookedAt: '2026-03-10T12:00:00Z',
};
const salary: Transaction = {
  ...rent,
  id: T2,
  direction: 'IN',
  amount: eur('2500.00'),
  label: 'Salaire',
  counterpartyName: 'Ateliers Durand',
  counterpartyIbanMasked: null,
  type: 'SALARY',
  category: 'INCOME',
  bookedAt: '2026-03-09T12:00:00Z',
};

/** jsdom n'a pas d'IntersectionObserver : `scroll()` simule l'arrivée en bas de la liste. */
class FakeObserver {
  static active = new Set<FakeObserver>();
  /** Grand écran : le bas de la liste est déjà visible, sans défiler. */
  static visible = false;
  constructor(
    private readonly callback: (entries: readonly { isIntersecting: boolean }[]) => void,
  ) {}
  observe(): void {
    FakeObserver.active.add(this);
    if (FakeObserver.visible) {
      // Comme un navigateur : la réponse arrive après l'affichage, si l'élément est encore observé.
      queueMicrotask(() => {
        if (FakeObserver.active.has(this)) {
          this.callback([{ isIntersecting: true }]);
        }
      });
    }
  }
  disconnect(): void {
    FakeObserver.active.delete(this);
  }
  static scroll(): void {
    [...FakeObserver.active].forEach((observer) => observer.callback([{ isIntersecting: true }]));
  }
}

let backend: HttpTestingController;
let harness: RouterTestingHarness;
let page: HTMLElement;
const goTo = vi.fn();

beforeEach(async () => {
  FakeObserver.active.clear();
  FakeObserver.visible = false;
  goTo.mockReset();
  vi.stubGlobal('IntersectionObserver', FakeObserver);
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: BrowserNavigation, useValue: { goTo } },
      provideRouter([{ path: 'transactions', component: TransactionList }]),
    ],
  });
  backend = TestBed.inject(HttpTestingController);
  harness = await RouterTestingHarness.create();
  page = harness.fixture.nativeElement as HTMLElement;
  document.body.append(page);
});

afterEach(() => {
  backend.verify();
  page.remove();
  vi.unstubAllGlobals();
});

async function settle(): Promise<void> {
  for (let i = 0; i < 2; i++) {
    await new Promise((resolve) => setTimeout(resolve));
    harness.fixture.detectChanges();
  }
}

async function open(query = '', accounts: readonly Account[] = [checking]): Promise<void> {
  await harness.navigateByUrl(`/transactions${query}`);
  backend.expectOne('/api/v1/accounts').flush(accounts);
  await settle();
}

/** La recherche en cours, avec ses paramètres. */
function search(): { request: TestRequest; params: Record<string, string | null> } {
  const request = backend.expectOne(({ url }) => url === URL);
  const { params } = request.request;
  return {
    request,
    params: Object.fromEntries(params.keys().map((key) => [key, params.get(key)])),
  };
}

async function answer(
  items: readonly Transaction[],
  nextCursor: string | null = null,
): Promise<Record<string, string | null>> {
  const { request, params } = search();
  request.flush({ items, nextCursor });
  await settle();
  return params;
}

async function refuse(status: number, code: string | null): Promise<void> {
  search().request.flush(code && { code }, { status, statusText: 'x' });
  await settle();
}

function text(selector = ''): string {
  const element = selector ? page.querySelector(selector) : page;
  return (element?.textContent ?? '').replace(/\s+/g, ' ').trim();
}

function texts(selector: string): string[] {
  return [...page.querySelectorAll(selector)].map((element) =>
    (element.textContent ?? '').replace(/\s+/g, ' ').trim(),
  );
}

function button(label: string): HTMLButtonElement | undefined {
  return [...page.querySelectorAll('button')].find(
    (b) => b.textContent?.trim() === label || b.getAttribute('aria-label') === label,
  );
}

async function click(label: string): Promise<void> {
  button(label)!.click();
  await settle();
}

async function fill(id: string, value: string): Promise<void> {
  const field = page.querySelector<HTMLInputElement | HTMLSelectElement>(`#${id}`)!;
  field.value = value;
  field.dispatchEvent(new Event('input'));
  field.dispatchEvent(new Event('change'));
  await settle();
}

const value = (id: string) => page.querySelector<HTMLInputElement>(`#${id}`)!.value;
const url = () => TestBed.inject(Router).url;

describe('TransactionList', () => {
  it('AC9 should group the transactions by day with a signed amount', async () => {
    await open();
    expect(text('[role=status]')).toContain('Chargement');
    expect(await answer([rent, { ...rent, id: 't3', label: 'Autre' }, salary])).toEqual({});
    expect(texts('section h2')).toEqual(['mardi 10 mars 2026', 'lundi 9 mars 2026']);
    expect(texts('.rows')[0]).toContain('Bob Durand');
    expect(page.querySelectorAll('.rows')[0].children).toHaveLength(2);
    expect(texts('.amount')).toEqual(['−750,00 €', '−750,00 €', '+2 500,00 €']);
    expect([...page.querySelectorAll('.amount')].map((e) => e.classList.contains('in'))).toEqual([
      false,
      false,
      true,
    ]);
    expect(text('[role=status]')).toContain('Toutes vos opérations sont affichées (3)');
    const icons = [...page.querySelectorAll('.rows [role=img]')];
    expect(icons.map((icon) => icon.getAttribute('aria-label'))).toEqual([
      'Virement',
      'Virement',
      'Salaire',
    ]);
  });

  it('AC9 should read the filters from the URL', async () => {
    const query = {
      accountId: 'a1',
      from: '2026-03-01',
      to: '2026-03-31',
      direction: 'OUT',
      minAmount: '10.5',
      maxAmount: '900',
      category: 'HOUSING',
      q: 'loyer & co',
    };
    await open(`?${new URLSearchParams(query)}&inconnu=1`);
    expect(await answer([rent])).toEqual(query);
    expect(value('filter-q')).toBe('loyer & co');
    expect(value('filter-account')).toBe('a1');
    expect(value('filter-from')).toBe('2026-03-01');
    expect(value('filter-direction')).toBe('OUT');
    expect(value('filter-min')).toBe('10,5');
    expect(texts('.chips li').slice(0, -1)).toEqual([
      'Quotidien …0189 ✕',
      'Depuis le 01/03/2026 ✕',
      'Jusqu’au 31/03/2026 ✕',
      'Sorties ✕',
      'Au moins 10,50 € ✕',
      'Au plus 900,00 € ✕',
      'Catégorie HOUSING ✕',
      '« loyer & co » ✕',
    ]);
  });

  it('AC9 should write the filters to the URL, and follow it back', async () => {
    await open('?category=FOOD');
    await answer([rent], 'c1');
    await fill('filter-q', ' loyer ');
    await fill('filter-min', '1 000,5');
    await fill('filter-direction', 'OUT');
    // Rien ne part avant l'envoi du formulaire.
    await click('Filtrer');
    expect(url()).toBe('/transactions?direction=OUT&minAmount=1000.5&category=FOOD&q=loyer');
    // La nouvelle recherche repart de la première page.
    expect(await answer([])).toEqual({
      direction: 'OUT',
      minAmount: '1000.5',
      category: 'FOOD',
      q: 'loyer',
    });
    expect(text('[role=status]')).toContain('Aucune opération ne correspond');

    button('Retirer le filtre Sorties')!.focus();
    await click('Retirer le filtre Sorties');
    expect(document.activeElement?.tagName).toBe('H1');
    expect(url()).toBe('/transactions?minAmount=1000.5&category=FOOD&q=loyer');
    await answer([rent]);
    expect(value('filter-direction')).toBe('');

    await click('Tout effacer');
    expect(url()).toBe('/transactions');
    expect(await answer([rent])).toEqual({});
    expect(value('filter-q')).toBe('');
    expect(page.querySelector('.chips')).toBeNull();

    // Le routeur n'écoute l'historique qu'après sa navigation initiale, que le harnais ne fait pas.
    TestBed.inject(Router).setUpLocationChangeListener();
    TestBed.inject(Location).back();
    await settle();
    expect(url()).toBe('/transactions?minAmount=1000.5&category=FOOD&q=loyer');
    expect(await answer([rent])).toEqual({ minAmount: '1000.5', category: 'FOOD', q: 'loyer' });
    expect(value('filter-q')).toBe('loyer');
    expect(text('[role=status]')).toContain('Toutes les opérations trouvées');
  });

  it('AC9 should explain an invalid amount without searching', async () => {
    await open();
    await answer([rent]);
    await fill('filter-max', '1,005');
    await click('Filtrer');
    expect(text('#filter-error')).toContain('2 décimales');
    expect(document.activeElement?.id).toBe('filter-max');
    expect(url()).toBe('/transactions');
  });

  it('AC9 should explain a half typed date', async () => {
    await open();
    await answer([rent]);
    // jsdom ne sait pas saisir une date à moitié : seul son état est simulé.
    const from = page.querySelector<HTMLInputElement>('#filter-from')!;
    Object.defineProperty(from, 'validity', { value: { badInput: true } });
    from.dispatchEvent(new Event('input'));
    await click('Filtrer');
    expect(text('#filter-error')).toBe('Date incomplète ou invalide.');
    expect(from.getAttribute('aria-invalid')).toBe('true');
    expect(document.activeElement).toBe(from);
  });

  it('should show an unknown value of the URL as it is', async () => {
    await open('?direction=FOO');
    await refuse(400, 'VALIDATION_ERROR');
    expect(texts('.chips li')[0]).toBe('FOO ✕');
  });

  it.each([
    ['INVALID_PERIOD', 'Période invalide'],
    ['INVALID_AMOUNT_RANGE', 'dépasse le montant maximum'],
    ['VALIDATION_ERROR', 'Un des filtres'],
    ['CUSTOMER_NOT_ACTIVE', "n'est pas actif", 403],
  ])('AC9 should explain the refusal %s', async (code, message, status = 400) => {
    await open('?from=2026-03-02&to=2026-03-01');
    await refuse(status, code);
    expect(text('[role=alert]')).toContain(message);
    expect(button('Réessayer')).toBeUndefined();
    expect(text('[role=status]')).toBe('');
  });

  it('AC9 should load the next pages while scrolling', async () => {
    await open('?q=loyer');
    await answer([rent], 'c1');
    FakeObserver.scroll();
    FakeObserver.scroll();
    await settle();
    // Une seule demande à la fois, et les mêmes filtres.
    expect(await answer([salary], 'c2')).toEqual({ q: 'loyer', cursor: 'c1' });
    expect(texts('.amount')).toHaveLength(2);

    // Même suite au clavier, sans perdre le focus quand le bouton disparaît.
    button('Afficher la suite')!.focus();
    await click('Afficher la suite');
    expect(await answer([{ ...salary, id: 't4' }])).toEqual({ q: 'loyer', cursor: 'c2' });
    expect(texts('.amount')).toHaveLength(3);
    expect(button('Afficher la suite')).toBeUndefined();
    expect(FakeObserver.active.size).toBe(0);
    expect(document.activeElement?.getAttribute('role')).toBe('status');
  });

  it('AC9 should fill a tall screen without scrolling', async () => {
    FakeObserver.visible = true;
    await open();
    await answer([rent], 'c1');
    expect(await answer([salary], 'c2')).toEqual({ cursor: 'c1' });
    expect(await answer([{ ...salary, id: 't4' }])).toEqual({ cursor: 'c2' });
  });

  it('AC9 should keep the list and stop scrolling after a failure', async () => {
    await open();
    await answer([rent], 'c1');
    FakeObserver.scroll();
    await refuse(503, null);
    expect(texts('.amount')).toHaveLength(1);
    expect(text('[role=alert]')).toContain("n'ont pas pu être chargées");
    expect(FakeObserver.active.size).toBe(0);
    button('Réessayer')!.focus();
    await click('Réessayer');
    expect(document.activeElement?.getAttribute('role')).toBe('status');
    expect(await answer([salary])).toEqual({ cursor: 'c1' });
    expect(texts('.amount')).toHaveLength(2);
    expect(page.querySelector('[role=alert]')).toBeNull();
  });

  it('should ignore a late answer to former filters', async () => {
    await open('?q=ancien');
    const late = search().request;
    await harness.navigateByUrl('/transactions?q=nouveau');
    await settle();
    expect(late.cancelled).toBe(true);
    expect(await answer([rent])).toEqual({ q: 'nouveau' });
    expect(texts('.amount')).toHaveLength(1);
  });

  it('AC9 should export with the same filters', async () => {
    await open(`?q=loyer %26 co&transaction=${T1}`);
    await answer([rent]);
    backend.expectOne(`${URL}/${T1}`).flush(rent);
    await settle();
    expect(text('section')).toContain('10 000 plus récentes');
    await click('Exporter en CSV');
    // Rien tant que la session n'est pas vérifiée : expirée, elle doit mener à la connexion.
    expect(goTo).not.toHaveBeenCalled();
    backend.expectOne('/api/v1/me').flush({});
    expect(goTo).toHaveBeenCalledExactlyOnceWith(`${URL}/export.csv?q=loyer%20%26%20co`);
  });

  it('AC9 should tell when the export cannot start', async () => {
    await open();
    await answer([rent]);
    await click('Exporter en CSV');
    backend.expectOne('/api/v1/me').flush(null, { status: 503, statusText: 'x' });
    await settle();
    expect(goTo).not.toHaveBeenCalled();
    expect(text('[role=alert]')).toContain("L'export a échoué");
  });

  it('AC9 should show an empty history', async () => {
    await open();
    await answer([]);
    expect(text('[role=status]')).toContain("Aucune opération pour l'instant");
    expect(text()).not.toContain('Exporter');
  });

  it('AC9 should open the details in a side panel, then give the focus back', async () => {
    await open('?q=salaire');
    await answer([rent, salary]);
    page.querySelector<HTMLElement>(`#transaction-${T2}`)!.click();
    await settle();
    // La liste n'est pas rechargée.
    expect(url()).toBe(`/transactions?q=salaire&transaction=${T2}`);
    backend.expectOne(`${URL}/${T2}`).flush(salary);
    await settle();
    expect(document.activeElement?.id).toBe('transaction-title');
    for (const expected of ['+2 500,00 €', 'Ateliers Durand', 'Salaire', '9 mars 2026', '13:00']) {
      expect(text('aside')).toContain(expected);
    }
    expect(text('aside')).toContain('Quotidien …0189');
    expect(page.querySelector('aside a')?.getAttribute('href')).toBe(
      '/transactions?category=INCOME',
    );
    expect(page.querySelector(`#transaction-${T2}`)?.getAttribute('aria-current')).toBe('true');

    page
      .querySelector('aside')!
      .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    await settle();
    expect(page.querySelector('aside')).toBeNull();
    expect(url()).toBe('/transactions?q=salaire');
    expect(document.activeElement?.id).toBe(`transaction-${T2}`);
  });

  it('AC9 should open a shared link even if the list does not contain the transaction', async () => {
    await open(`?transaction=${T9}`);
    await answer([rent]);
    backend.expectOne(`${URL}/${T9}`).flush({ ...salary, id: T9 });
    await settle();
    expect(text('aside')).toContain('Ateliers Durand');
    button('Fermer')!.focus();
    await click('Fermer');
    expect(page.querySelector('aside')).toBeNull();
    // Pas de ligne à qui rendre le focus.
    expect(document.activeElement?.tagName).toBe('H1');
  });

  it.each([
    [404, null, 'introuvable', false],
    [403, 'CUSTOMER_NOT_ACTIVE', "n'est pas actif", false],
    [503, null, "n'a pas pu être chargé", true],
  ])('should explain why the details are missing: %i', async (status, code, message, retry) => {
    await open(`?transaction=${T9}`);
    await answer([rent]);
    backend.expectOne(`${URL}/${T9}`).flush({ code }, { status, statusText: 'x' });
    await settle();
    expect(text('aside [role=alert]')).toContain(message);
    expect(button('Réessayer') !== undefined).toBe(retry);
  });

  it('should not call another address from a forged link', async () => {
    await open('?transaction=export.csv');
    await answer([rent]);
    expect(page.querySelector('aside')).toBeNull();
  });

  it('should name pockets and accounts, even without the list of accounts', async () => {
    const savings = { ...checking, id: 'a2', label: 'Projet', pockets: [] };
    await open('', [checking, savings]);
    await answer([
      { ...rent, pocketId: 'p1' },
      { ...rent, id: 't5', pocketId: 'closed' },
      { ...rent, id: 't6', accountId: 'a2' },
    ]);
    expect(texts('.what small:last-child')).toEqual([
      'Quotidien …0189 › Vacances',
      'Quotidien …0189 › Pocket clôturée',
      'Projet …0189',
    ]);

    await harness.navigateByUrl('/transactions?accountId=a3');
    await answer([rent]);
    expect(texts('.chips li')[0]).toBe('Un compte ✕');
  });
});

describe('byDay', () => {
  it('should use French days whatever the time zone of the computer', () => {
    // 23 h 30 UTC le 9 : déjà le 10 à Paris.
    const days = byDay([rent, { ...rent, bookedAt: '2026-03-09T23:30:00Z' }, salary]);
    expect(days.map(({ label, items }) => [label, items.length])).toEqual([
      ['mardi 10 mars 2026', 2],
      ['lundi 9 mars 2026', 1],
    ]);
  });
});
