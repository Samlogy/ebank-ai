import { DOCUMENT, Injectable, inject } from '@angular/core';

/** Point d'entrée du login OIDC, servi par le backend. */
export const LOGIN_URL = '/oauth2/authorization/keycloak';

/** Demande un code OTP, puis revient sur `returnTo` (chemin de l'application). */
export function stepUpUrl(returnTo: string): string {
  return `${LOGIN_URL}?step_up=true&return_to=${encodeURIComponent(returnTo)}`;
}

/** Console compte de Keycloak (mot de passe, MFA). Adresse locale : à rendre configurable au déploiement (SPEC-019). */
export const ACCOUNT_CONSOLE_URL = 'http://localhost:8180/realms/ebank/account';

/** Navigation hors du routeur Angular (backend, Keycloak). Isolée pour être remplaçable en test. */
@Injectable({ providedIn: 'root' })
export class BrowserNavigation {
  private readonly document = inject(DOCUMENT);

  goTo(url: string): void {
    this.document.location.assign(url);
  }
}
