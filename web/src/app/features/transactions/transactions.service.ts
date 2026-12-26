import { HttpClient, HttpParams, HttpResourceRef, httpResource } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { BrowserNavigation } from '../../core/auth/browser-navigation';
import { Transaction, TransactionPage } from './transaction';
import { TransactionFilters } from './transaction-filters';

const URL = '/api/v1/transactions';

@Injectable({ providedIn: 'root' })
export class TransactionsService {
  private readonly http = inject(HttpClient);
  private readonly navigation = inject(BrowserNavigation);

  /** @param cursor `null` pour la première page */
  search(filters: TransactionFilters, cursor: string | null): Observable<TransactionPage> {
    return this.http.get<TransactionPage>(URL, {
      params: { ...filters, ...(cursor ? { cursor } : {}) },
    });
  }

  /** À appeler dans un contexte d'injection. Recharge la transaction quand `id` change. */
  get(id: () => string): HttpResourceRef<Transaction | undefined> {
    return httpResource<Transaction>(() => `${URL}/${encodeURIComponent(id())}`);
  }

  /**
   * Vérifie la session, puis laisse le navigateur enregistrer le fichier au fil de l'eau.
   * Sans cette vérification, une session expirée donnerait un téléchargement en échec au lieu d'une connexion.
   */
  export(filters: TransactionFilters): Observable<void> {
    return this.http
      .get('/api/v1/me')
      .pipe(map(() => this.navigation.goTo(this.exportUrl(filters))));
  }

  private exportUrl(filters: TransactionFilters): string {
    const query = new HttpParams({ fromObject: { ...filters } }).toString();
    return `${URL}/export.csv${query ? `?${query}` : ''}`;
  }
}
