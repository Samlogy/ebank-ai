import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, catchError, map, of, tap } from 'rxjs';
import { SKIP_LOGIN_REDIRECT } from './auth.interceptor';
import { BrowserNavigation } from './browser-navigation';
import { User } from './user';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly navigation = inject(BrowserNavigation);
  private readonly currentUser = signal<User | null>(null);

  readonly user = this.currentUser.asReadonly();
  readonly isAuthenticated = computed(() => this.currentUser() !== null);

  /** Une erreur équivaut à « non connecté » : l'accueil public doit s'afficher même sans session. */
  me(): Observable<User | null> {
    const context = new HttpContext().set(SKIP_LOGIN_REDIRECT, true);
    return this.http.get<User>('/api/v1/me', { context }).pipe(
      catchError(() => of(null)),
      tap((user) => this.currentUser.set(user)),
    );
  }

  login(): void {
    this.navigation.goTo('/oauth2/authorization/keycloak');
  }

  /** Le backend ferme sa session puis indique, dans `Location`, où fermer celle de Keycloak. */
  logout(): Observable<void> {
    return this.http.post('/logout', null, { observe: 'response', responseType: 'text' }).pipe(
      map((response) => {
        this.currentUser.set(null);
        this.navigation.goTo(response.headers.get('Location') ?? '/');
      }),
    );
  }
}
