import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { of, throwError } from 'rxjs';
import { App } from './app';
import { routes } from './app.routes';
import { AuthService } from './core/auth/auth.service';
import { User } from './core/auth/user';

describe('App', () => {
  const user = signal<User | null>(null);
  const auth = {
    unavailable: signal(false),
    user,
    isAuthenticated: () => user() !== null,
    login: vi.fn(),
    logout: vi.fn(),
  };

  beforeEach(() => {
    user.set(null);
    auth.login.mockReset();
    auth.logout.mockReset().mockReturnValue(of(undefined));
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes, withComponentInputBinding()),
        { provide: AuthService, useValue: auth },
      ],
    });
  });

  async function render(): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('AC3 should offer login to an anonymous visitor', async () => {
    const button = (await render()).querySelector('button');
    expect(button?.textContent).toContain('Se connecter');
    button?.click();
    expect(auth.login).toHaveBeenCalledOnce();
  });

  it('AC4 should offer logout to a connected user and report a failure', async () => {
    user.set({ id: '1', username: 'alice', email: 'a@example.test', roles: ['CUSTOMER'] });
    auth.logout.mockReturnValue(throwError(() => new Error('403')));
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('button')?.textContent).toContain('Se déconnecter');
    page.querySelector('button')?.click();
    await fixture.whenStable();
    expect(page.querySelector('[role=alert]')?.textContent).toContain('déconnexion a échoué');
  });

  it.each([
    ['CUSTOMER' as const, true],
    ['ADVISOR' as const, false],
  ])('should offer the profile page to %s: %s', async (role, visible) => {
    user.set({ id: '1', username: 'x', email: 'x@example.test', roles: [role] });
    expect((await render()).querySelector('a[href="/profile"]') !== null).toBe(visible);
  });

  it('AC3 should greet the user on the dashboard', async () => {
    user.set({ id: '1', username: 'alice', email: 'a@example.test', roles: ['CUSTOMER'] });
    const harness = await RouterTestingHarness.create('/dashboard');
    expect(harness.routeNativeElement?.textContent).toContain('Bonjour alice');
  });

  it('should explain a failed login on the home page', async () => {
    const harness = await RouterTestingHarness.create('/?error=login');
    expect(harness.routeNativeElement?.textContent).toContain('La connexion a échoué');
  });
});
