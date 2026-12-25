import { DOCUMENT, Injectable, inject } from '@angular/core';

/** Point d'entrée du login OIDC, servi par le backend. */
export const LOGIN_URL = '/oauth2/authorization/keycloak';

/** Navigation hors du routeur Angular (backend, Keycloak). Isolée pour être remplaçable en test. */
@Injectable({ providedIn: 'root' })
export class BrowserNavigation {
  private readonly document = inject(DOCUMENT);

  goTo(url: string): void {
    this.document.location.assign(url);
  }
}
