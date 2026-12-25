import { HttpContextToken, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { BrowserNavigation } from './browser-navigation';

/** Pour les appels où un 401 est une réponse normale (« suis-je connecté ? »). */
export const SKIP_LOGIN_REDIRECT = new HttpContextToken<boolean>(() => false);

export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const navigation = inject(BrowserNavigation);
  return next(request).pipe(
    catchError((error: unknown) => {
      const expired = error instanceof HttpErrorResponse && error.status === 401;
      if (expired && !request.context.get(SKIP_LOGIN_REDIRECT)) {
        navigation.goTo('/oauth2/authorization/keycloak');
      }
      return throwError(() => error);
    }),
  );
};
