import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

/** L'utilisateur est chargé avant le premier routage (voir `app.config.ts`). */
export const authGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  if (auth.isAuthenticated()) {
    return true;
  }
  if (auth.unavailable()) {
    return inject(Router).parseUrl('/');
  }
  auth.login();
  return false;
};
