import { Component, input } from '@angular/core';

@Component({
  selector: 'app-home',
  template: `
    <h1>Bienvenue chez NovaBank</h1>
    @if (error()) {
      <p role="alert">La connexion a échoué. Veuillez réessayer.</p>
    }
    <p>Connectez-vous pour accéder à votre espace.</p>
  `,
})
export class Home {
  /** Paramètre `?error=login` ajouté par le backend après un échec de connexion. */
  readonly error = input<string>();
}
