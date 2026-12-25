import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { authInterceptor } from '../../core/auth/auth.interceptor';
import { CustomerProfile } from './customer-profile';
import { Profile } from './profile';

const URL = '/api/v1/customers/me';

const alice: CustomerProfile = {
  id: '1',
  username: 'alice',
  email: 'alice@example.test',
  firstName: 'Alice',
  lastName: 'Martin',
  phone: null,
  address: null,
  status: 'ACTIVE',
  kycStatus: 'NOT_STARTED',
  createdAt: '2026-12-25T10:00:00Z',
};
const address = { line1: '1 rue de la Paix', postalCode: '75002', city: 'Paris', country: 'FR' };

describe('Profile', () => {
  let fixture: ComponentFixture<Profile>;
  let backend: HttpTestingController;
  let page: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Profile);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => backend.verify());

  async function load(profile: CustomerProfile): Promise<void> {
    backend.expectOne(URL).flush(profile);
    await fixture.whenStable();
  }

  function button(label: string): HTMLButtonElement | undefined {
    return [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === label);
  }

  async function click(label: string): Promise<void> {
    button(label)?.click();
    await settle();
  }

  /** `whenStable` ne suit pas la promesse de soumission du formulaire. */
  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
  }

  async function fill(values: Record<string, string>): Promise<void> {
    for (const [name, value] of Object.entries(values)) {
      const input = page.querySelector<HTMLInputElement>(`#${name}`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    }
    await settle();
  }

  it('AC8 should show a loading state then the profile', async () => {
    expect(page.textContent).toContain('Chargement');
    await load({ ...alice, phone: '+33612345678', address });
    expect(page.textContent).not.toContain('Chargement');
    for (const text of ['Alice Martin', 'alice@example.test', '+33612345678', '75002 Paris (FR)']) {
      expect(page.textContent).toContain(text);
    }
  });

  it('AC8 should link to the Keycloak account console', () => {
    backend.expectOne(URL);
    expect(page.querySelector('a')?.getAttribute('href')).toMatch(/\/realms\/ebank\/account$/);
  });

  it('AC8 should report a loading failure and let the user retry', async () => {
    backend.expectOne(URL).flush(null, { status: 500, statusText: 'x' });
    await fixture.whenStable();
    expect(page.querySelector('[role=alert]')?.textContent).toContain("n'a pas pu être chargé");
    await click('Réessayer');
    await load(alice);
    expect(page.textContent).toContain('Alice Martin');
    expect(page.querySelector('[role=alert]')).toBeNull();
  });

  it('should tell an advisor that the page is for customers', async () => {
    backend.expectOne(URL).flush({ code: 'ACCESS_DENIED' }, { status: 403, statusText: 'x' });
    await fixture.whenStable();
    expect(page.querySelector('[role=alert]')?.textContent).toContain('réservée aux clients');
    expect(button('Réessayer')).toBeUndefined();
  });

  it('AC8 should save the profile and confirm it', async () => {
    await load(alice);
    await click('Modifier');
    await fill({ phone: ' +33612345678 ', ...address, country: 'fr' });
    await click('Enregistrer');

    const request = backend.expectOne({ method: 'PATCH', url: URL });
    expect(request.request.body).toEqual({
      phone: '+33612345678',
      address: { ...address, line2: null },
    });
    expect(button('Enregistrer')?.disabled).toBe(true);
    request.flush({ ...alice, phone: '+33612345678', address });
    await settle();

    expect(page.querySelector('[role=status]')?.textContent).toContain('mis à jour');
    expect(page.querySelector('form')).toBeNull();
    expect(page.textContent).toContain('+33612345678');
  });

  it('should accept a phone alone, without any address', async () => {
    await load(alice);
    await click('Modifier');
    await fill({ phone: '+33612345678' });
    await click('Enregistrer');
    const request = backend.expectOne({ method: 'PATCH', url: URL });
    expect(request.request.body).toEqual({ phone: '+33612345678', address: undefined });
    request.flush(alice);
  });

  it('should send only what changed, not to undo an update made in another tab', async () => {
    await load({ ...alice, phone: '+33611111111', address });
    await click('Modifier');
    await fill({ city: 'Lyon' });
    await click('Enregistrer');
    const request = backend.expectOne({ method: 'PATCH', url: URL });
    expect(JSON.parse(JSON.stringify(request.request.body))).toEqual({
      address: { ...address, city: 'Lyon', line2: null },
    });
    request.flush(alice);
  });

  it('should keep keyboard focus when switching between card and form', async () => {
    document.body.append(page);
    await load(alice);
    await click('Modifier');
    expect(document.activeElement?.id).toBe('phone');
    await fill({ city: 'Paris' });
    await click('Enregistrer');
    expect(document.activeElement?.id).toBe('line1');
    await click('Annuler');
    expect(document.activeElement).toBe(button('Modifier'));
  });

  it('should show the suspension when it happens during editing', async () => {
    await load(alice);
    await click('Modifier');
    await fill({ phone: '+33612345678' });
    await click('Enregistrer');
    backend
      .expectOne({ method: 'PATCH', url: URL })
      .flush({ code: 'CUSTOMER_NOT_ACTIVE' }, { status: 403, statusText: 'x' });
    await settle();
    await load({ ...alice, status: 'SUSPENDED' });
    expect(page.querySelector('[role=alert]')?.textContent).toContain('suspendu');
    expect(button('Modifier')).toBeUndefined();
  });

  it('AC8 should block an invalid form before calling the server', async () => {
    await load(alice);
    await click('Modifier');
    await fill({ phone: '06abc', line1: '1 rue de la Paix', city: '  ', country: 'France' });
    await click('Enregistrer');
    const errors = ['phone', 'line1', 'postalCode', 'city', 'country'].map(
      (name) => page.querySelector(`#${name}-error`)?.textContent,
    );
    expect(errors).toEqual([
      expect.stringContaining('Format international'),
      undefined,
      expect.stringContaining('obligatoire'),
      expect.stringContaining('obligatoire'),
      expect.stringContaining('2 lettres'),
    ]);
    expect(page.querySelector('#phone')?.getAttribute('aria-invalid')).toBe('true');
  });

  it('should not let the user erase values the API cannot erase', async () => {
    await load({ ...alice, phone: '+33612345678', address });
    await click('Modifier');
    await fill({ phone: '', line1: '', postalCode: '', city: '', country: '' });
    await click('Enregistrer');
    expect(page.querySelector('#phone-error')?.textContent).toContain('ne peut pas être supprimé');
    expect(page.querySelector('#city-error')?.textContent).toContain('obligatoire');
  });

  it('AC8 should show server validation errors under their field', async () => {
    await load(alice);
    await click('Modifier');
    await fill({ ...address });
    await click('Enregistrer');
    backend.expectOne({ method: 'PATCH', url: URL }).flush(
      {
        code: 'VALIDATION_ERROR',
        errors: [{ field: 'address.city', message: 'ville refusée' }],
      },
      { status: 400, statusText: 'x' },
    );
    await settle();
    expect(page.querySelector('#city-error')?.textContent).toContain('ville refusée');
  });

  it.each([
    [409, { code: 'CONCURRENT_UPDATE', detail: 'Donnée modifiée entre-temps' }, 'entre-temps'],
    [500, null, "L'enregistrement a échoué"],
  ])('AC8 should keep the form open when saving fails with %i', async (status, body, message) => {
    await load(alice);
    await click('Modifier');
    await fill({ phone: '+33612345678' });
    await click('Enregistrer');
    backend.expectOne({ method: 'PATCH', url: URL }).flush(body, { status, statusText: 'x' });
    await settle();
    expect(page.querySelector('[role=alert]')?.textContent).toContain(message);
    expect(page.querySelector<HTMLInputElement>('#phone')?.value).toBe('+33612345678');
  });

  it('should forget unsaved changes on cancel', async () => {
    await load(alice);
    await click('Modifier');
    await fill({ phone: '+33612345678' });
    await click('Annuler');
    await click('Modifier');
    expect(page.querySelector<HTMLInputElement>('#phone')?.value).toBe('');
  });

  it('should explain to an inactive customer why the profile is read-only', async () => {
    await load({ ...alice, status: 'SUSPENDED' });
    expect(page.querySelector('[role=alert]')?.textContent).toContain('suspendu');
    expect(button('Modifier')).toBeUndefined();
  });
});
