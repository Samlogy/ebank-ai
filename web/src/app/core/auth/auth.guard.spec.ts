import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, RouterStateSnapshot } from '@angular/router';
import { authGuard } from './auth.guard';
import { AuthService } from './auth.service';

describe('authGuard', () => {
  const login = vi.fn();
  const isAuthenticated = signal(false);
  const unavailable = signal(false);
  const run = () =>
    TestBed.runInInjectionContext(() =>
      authGuard({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot),
    );

  beforeEach(() => {
    login.mockReset();
    unavailable.set(false);
    TestBed.configureTestingModule({
      providers: [{ provide: AuthService, useValue: { isAuthenticated, unavailable, login } }],
    });
  });

  it('should let a connected user through', () => {
    isAuthenticated.set(true);
    expect(run()).toBe(true);
    expect(login).not.toHaveBeenCalled();
  });

  it('should send an anonymous user to login', () => {
    isAuthenticated.set(false);
    expect(run()).toBe(false);
    expect(login).toHaveBeenCalledOnce();
  });

  it('should go back home without login loop during an outage', () => {
    isAuthenticated.set(false);
    unavailable.set(true);
    expect(String(run())).toBe('/');
    expect(login).not.toHaveBeenCalled();
  });
});
