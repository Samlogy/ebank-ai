import { HttpContextToken, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { problemOf } from '../api/problem-detail';
import { BrowserNavigation, LOGIN_URL } from './browser-navigation';

/** Pour les appels où un 401 est une réponse normale (« suis-je connecté ? »). */
export const SKIP_LOGIN_REDIRECT = new HttpContextToken<boolean>(() => false);

/** Code d'erreur d'une opération qui exige un code OTP. */
export const STEP_UP_REQUIRED = 'STEP_UP_REQUIRED';

export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const navigation = inject(BrowserNavigation);
  return next(request).pipe(
    catchError((error: unknown) => {
      // Pour un code OTP manquant, la session est valide : c'est à la page de demander le code.
      const expired =
        error instanceof HttpErrorResponse &&
        error.status === 401 &&
        problemOf(error)?.code !== STEP_UP_REQUIRED;
      if (expired && !request.context.get(SKIP_LOGIN_REDIRECT)) {
        navigation.goTo(LOGIN_URL);
      }
      return throwError(() => error);
    }),
  );
};
