import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationInitStatus } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { appConfig } from './app.config';
import { BrowserNavigation, LOGIN_URL } from './core/auth/browser-navigation';

/** Vraie configuration de l'application : seuls le réseau et la navigation externe sont simulés. */
describe('appConfig', () => {
  const goTo = vi.fn();

  async function start(status: number, body: object | null, url = '/dashboard'): Promise<string> {
    goTo.mockReset();
    TestBed.configureTestingModule({
      providers: [
        ...appConfig.providers,
        provideHttpClientTesting(),
        { provide: BrowserNavigation, useValue: { goTo } },
      ],
    });
    const backend = TestBed.inject(HttpTestingController);
    backend.expectOne('/api/v1/me').flush(body, { status, statusText: 'x' });
    await TestBed.inject(ApplicationInitStatus).donePromise;
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url).catch(() => undefined);
    return harness.fixture.nativeElement.textContent;
  }

  it('AC3 should open the dashboard on reload when the session is alive', async () => {
    const user = { id: '1', username: 'alice', email: 'a@example.test', roles: ['CUSTOMER'] };
    expect(await start(200, user)).toContain('Bonjour alice');
    expect(goTo).not.toHaveBeenCalled();
  });

  it('AC2 should protect the dashboard from anonymous visitors', async () => {
    expect(await start(401, null)).not.toContain('Bonjour');
    expect(goTo).toHaveBeenCalledExactlyOnceWith(LOGIN_URL);
  });

  it('AC8 should open the profile page for a connected customer', async () => {
    const user = { id: '1', username: 'alice', email: 'a@example.test', roles: ['CUSTOMER'] };
    expect(await start(200, user, '/profile')).toContain('Mon profil');
  });

  it('AC8 should protect the profile page from anonymous visitors', async () => {
    expect(await start(401, null, '/profile')).not.toContain('Mon profil');
    expect(goTo).toHaveBeenCalledExactlyOnceWith(LOGIN_URL);
  });

  it.each(['/accounts', '/accounts/a1'])('AC10 should protect %s', async (url) => {
    const user = { id: '1', username: 'alice', email: 'a@example.test', roles: ['CUSTOMER'] };
    expect(await start(200, user, url)).toContain('Chargement');
    expect(TestBed.inject(Router).url).toBe(url);
    TestBed.resetTestingModule();
    expect(await start(401, null, url)).not.toContain('Chargement');
    expect(goTo).toHaveBeenCalledExactlyOnceWith(LOGIN_URL);
  });

  it.each(['/transfers/new', '/transfers/t1', '/bulk-transfers/new', '/bulk-transfers/b1'])(
    'should protect %s',
    async (url) => {
      const user = { id: '1', username: 'alice', email: 'a@example.test', roles: ['CUSTOMER'] };
      expect(await start(200, user, url)).toContain('Chargement');
      expect(TestBed.inject(Router).url).toBe(url);
      TestBed.resetTestingModule();
      expect(await start(401, null, url)).not.toContain('Chargement');
      expect(goTo).toHaveBeenCalledExactlyOnceWith(LOGIN_URL);
    },
  );

  it('AC9 should protect /transactions and keep its filters', async () => {
    const user = { id: '1', username: 'alice', email: 'a@example.test', roles: ['CUSTOMER'] };
    expect(await start(200, user, '/transactions?q=loyer')).toContain('« loyer »');
    TestBed.resetTestingModule();
    expect(await start(401, null, '/transactions')).not.toContain('Chargement');
    expect(goTo).toHaveBeenCalledExactlyOnceWith(LOGIN_URL);
  });

  it('should show the home page without login during an outage', async () => {
    expect(await start(500, null)).toContain('Bienvenue');
    expect(TestBed.inject(Router).url).toBe('/');
    expect(goTo).not.toHaveBeenCalled();
  });
});
