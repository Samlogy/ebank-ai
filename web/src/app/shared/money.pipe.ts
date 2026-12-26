import { Pipe, PipeTransform } from '@angular/core';

/** Montant de l'API : une chaîne décimale, jamais convertie en `number` pour ne rien arrondir. */
export interface Money {
  readonly amount: string;
  readonly currency: string;
}

@Pipe({ name: 'money' })
export class MoneyPipe implements PipeTransform {
  transform({ amount, currency }: Money): string {
    // `format` accepte une chaîne décimale, mais les types ES2022 ne le savent pas encore.
    const exact = amount as unknown as number;
    return new Intl.NumberFormat('fr-FR', { style: 'currency', currency }).format(exact);
  }
}
