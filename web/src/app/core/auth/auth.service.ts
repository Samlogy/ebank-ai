import { HttpClient, HttpContext, HttpErrorResponse } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, catchError, map, of, tap, timeout } from 'rxjs';
import { SKIP_LOGIN_REDIRECT } from './auth.interceptor';
import { BrowserNavigation, LOGIN_URL } from './browser-navigation';
import { User } from './user';

/** L'affichage attend la réponse de `/me` : au-delà, on considère le service indisponible. */
const ME_TIMEOUT_MS = 5_000;

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly navigation = inject(BrowserNavigation);
  private readonly currentUser = signal<User | null>(null);

  private readonly serviceDown = signal(false);

  readonly user = this.currentUser.asReadonly();
  readonly isAuthenticated = computed(() => this.currentUser() !== null);
  readonly unavailable = this.serviceDown.asReadonly();

  /**
   * 401 = visiteur anonyme. Toute autre erreur = service indisponible : relancer un login
   * provoquerait une boucle. N'échoue jamais, sinon l'application ne démarrerait pas.
   */
  me(): Observable<User | null> {
    const context = new HttpContext().set(SKIP_LOGIN_REDIRECT, true);
    return this.http.get<User>('/api/v1/me', { context }).pipe(
      timeout(ME_TIMEOUT_MS),
      tap(() => this.serviceDown.set(false)),
      catchError((error: unknown) => {
        this.serviceDown.set(!(error instanceof HttpErrorResponse && error.status === 401));
        return of(null);
      }),
      tap((user) => this.currentUser.set(user)),
    );
  }

  login(): void {
    this.navigation.goTo(LOGIN_URL);
  }

  /** Le backend ferme sa session puis indique, dans `Location`, où fermer celle de Keycloak. */
  logout(): Observable<void> {
    return this.http.post('/logout', null, { observe: 'response', responseType: 'text' }).pipe(
      tap((response) => {
        this.currentUser.set(null);
        this.navigation.goTo(response.headers.get('Location') ?? '/');
      }),
      map(() => undefined),
    );
  }
}
