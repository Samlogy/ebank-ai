import { HttpClient, HttpResourceRef, httpResource } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { CreateTransferRequest, Transfer } from './transfer';

const URL = '/api/v1/transfers';

@Injectable({ providedIn: 'root' })
export class TransfersService {
  private readonly http = inject(HttpClient);

  /** @param idempotencyKey la même tant que le client n'a pas commencé un autre virement */
  create(request: CreateTransferRequest, idempotencyKey: string): Observable<Transfer> {
    return this.http.post<Transfer>(URL, request, {
      headers: { 'Idempotency-Key': idempotencyKey },
    });
  }

  /** À appeler dans un contexte d'injection. Recharge le virement quand `id` change. */
  get(id: () => string): HttpResourceRef<Transfer | undefined> {
    return httpResource<Transfer>(() => `${URL}/${encodeURIComponent(id())}`);
  }

  confirm(id: string, idempotencyKey: string): Observable<Transfer> {
    return this.http.post<Transfer>(`${URL}/${encodeURIComponent(id)}/confirm`, null, {
      headers: { 'Idempotency-Key': idempotencyKey },
    });
  }
}
