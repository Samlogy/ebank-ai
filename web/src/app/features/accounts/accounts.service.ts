import { HttpClient, HttpResourceRef, httpResource } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Account, CreatePocketRequest, Pocket, Rib } from './account';

const URL = '/api/v1/accounts';

@Injectable({ providedIn: 'root' })
export class AccountsService {
  private readonly http = inject(HttpClient);

  /** À appeler dans un contexte d'injection : la requête vit aussi longtemps que l'appelant. */
  list(): HttpResourceRef<readonly Account[] | undefined> {
    return httpResource<readonly Account[]>(() => URL);
  }

  /** Recharge le compte quand `id` change. */
  get(id: () => string): HttpResourceRef<Account | undefined> {
    return httpResource<Account>(() => `${URL}/${encodeURIComponent(id())}`);
  }

  openSavings(): Observable<Account> {
    return this.http.post<Account>(URL, { type: 'SAVINGS' });
  }

  /** Chaque appel est enregistré dans l'audit : à ne faire qu'à la demande du client. */
  rib(accountId: string): Observable<Rib> {
    return this.http.get<Rib>(`${URL}/${accountId}/rib`);
  }

  createPocket(accountId: string, pocket: CreatePocketRequest): Observable<Pocket> {
    return this.http.post<Pocket>(`${URL}/${accountId}/pockets`, pocket);
  }

  closePocket(accountId: string, pocketId: string): Observable<Pocket> {
    return this.http.post<Pocket>(`${URL}/${accountId}/pockets/${pocketId}/close`, null);
  }
}
