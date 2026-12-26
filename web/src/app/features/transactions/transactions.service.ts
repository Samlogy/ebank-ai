import { HttpClient, HttpParams, HttpResourceRef, httpResource } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Transaction, TransactionPage } from './transaction';
import { TransactionFilters } from './transaction-filters';

const URL = '/api/v1/transactions';

@Injectable({ providedIn: 'root' })
export class TransactionsService {
  private readonly http = inject(HttpClient);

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

  /** Un lien et non un appel : le navigateur enregistre le fichier au fil de l'eau. */
  exportUrl(filters: TransactionFilters): string {
    const query = new HttpParams({ fromObject: { ...filters } }).toString();
    return `${URL}/export.csv${query ? `?${query}` : ''}`;
  }
}
