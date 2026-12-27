import { HttpClient, HttpResourceRef, httpResource } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { BulkTransfer, BulkTransferPreview, BulkTransferRequest } from './bulk-transfer';

const URL = '/api/v1/bulk-transfers';

@Injectable({ providedIn: 'root' })
export class BulkTransfersService {
  private readonly http = inject(HttpClient);

  /** Contrôle les lignes sans rien créer. */
  preview(request: BulkTransferRequest): Observable<BulkTransferPreview> {
    return this.http.post<BulkTransferPreview>(`${URL}/preview`, request);
  }

  /** @param idempotencyKey la même tant que le client n'a pas commencé un autre virement groupé */
  create(request: BulkTransferRequest, idempotencyKey: string): Observable<BulkTransfer> {
    return this.http.post<BulkTransfer>(URL, request, {
      headers: { 'Idempotency-Key': idempotencyKey },
    });
  }

  /** À appeler dans un contexte d'injection. Recharge le lot quand `id` change. */
  get(id: () => string): HttpResourceRef<BulkTransfer | undefined> {
    return httpResource<BulkTransfer>(() => `${URL}/${encodeURIComponent(id())}`);
  }

  confirm(id: string, idempotencyKey: string): Observable<BulkTransfer> {
    return this.http.post<BulkTransfer>(`${URL}/${encodeURIComponent(id)}/confirm`, null, {
      headers: { 'Idempotency-Key': idempotencyKey },
    });
  }
}
