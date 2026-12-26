import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { authInterceptor } from './auth.interceptor';
import { AuthService } from './auth.service';
import { BrowserNavigation } from './browser-navigation';
import { User } from './user';

const alice: User = {
  id: '1',
  username: 'alice',
  email: 'alice@example.test',
  roles: ['CUSTOMER'],
};

describe('AuthService', () => {
  const goTo = vi.fn();
  let auth: AuthService;
  let backend: HttpTestingController;

  beforeEach(() => {
    goTo.mockReset();
    document.cookie = 'XSRF-TOKEN=csrf-value; path=/';
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: BrowserNavigation, useValue: { goTo } },
      ],
    });
    auth = TestBed.inject(AuthService);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    backend.verify();
    document.cookie = 'XSRF-TOKEN=; path=/; max-age=0';
  });

  it('AC3 should expose the connected user', () => {
    auth.me().subscribe();
    backend.expectOne('/api/v1/me').flush(alice);
    expect(auth.user()).toEqual(alice);
    expect(auth.isAuthenticated()).toBe(true);
  });

  it('AC2 should stay anonymous without redirecting when /me answers 401', () => {
    auth.me().subscribe();
    backend.expectOne('/api/v1/me').flush(null, { status: 401, statusText: 'Unauthorized' });
    expect(auth.isAuthenticated()).toBe(false);
    expect(goTo).not.toHaveBeenCalled();
  });

  it.each([500, 504])(
    'should report an outage instead of a login when /me answers %i',
    (status) => {
      auth.me().subscribe();
      backend.expectOne('/api/v1/me').flush(null, { status, statusText: 'Error' });
      expect(auth.unavailable()).toBe(true);
      expect(auth.isAuthenticated()).toBe(false);
      expect(goTo).not.toHaveBeenCalled();
    },
  );

  it('should not wait forever for /me', () => {
    vi.useFakeTimers();
    try {
      auth.me().subscribe();
      const request = backend.expectOne('/api/v1/me');
      vi.advanceTimersByTime(5_000);
      expect(request.cancelled).toBe(true);
      expect(auth.unavailable()).toBe(true);
    } finally {
      vi.useRealTimers();
    }
  });

  it('AC3 should start login on the backend', () => {
    auth.login();
    expect(goTo).toHaveBeenCalledWith('/oauth2/authorization/keycloak');
  });

  it('AC4 should post logout with the CSRF header then leave for Keycloak', () => {
    auth.me().subscribe();
    backend.expectOne('/api/v1/me').flush(alice);
    auth.logout().subscribe();
    const request = backend.expectOne({ method: 'POST', url: '/logout' });
    expect(request.request.headers.get('X-XSRF-TOKEN')).toBe('csrf-value');
    request.flush('', {
      status: 202,
      statusText: 'Accepted',
      headers: { Location: 'http://idp/logout' },
    });
    expect(auth.user()).toBeNull();
    expect(goTo).toHaveBeenCalledWith('http://idp/logout');
  });

  it('AC4 should keep the user when logout fails', () => {
    auth.me().subscribe();
    backend.expectOne('/api/v1/me').flush(alice);
    auth.logout().subscribe({ error: () => undefined });
    backend.expectOne('/logout').flush('', { status: 403, statusText: 'Forbidden' });
    expect(auth.isAuthenticated()).toBe(true);
    expect(goTo).not.toHaveBeenCalled();
  });

  it.each([null, { code: 'UNAUTHENTICATED' }])('should redirect to login on 401 %o', (body) => {
    TestBed.inject(HttpClient)
      .get('/api/v1/accounts')
      .subscribe({ error: () => undefined });
    backend.expectOne('/api/v1/accounts').flush(body, { status: 401, statusText: 'Unauthorized' });
    expect(goTo).toHaveBeenCalledWith('/oauth2/authorization/keycloak');
  });
});
