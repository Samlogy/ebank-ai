import { HttpClient, HttpResourceRef, httpResource } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { CustomerProfile, UpdateProfileRequest } from './customer-profile';

const URL = '/api/v1/customers/me';

@Injectable({ providedIn: 'root' })
export class ProfileService {
  private readonly http = inject(HttpClient);

  /** À appeler dans un contexte d'injection : la requête vit aussi longtemps que l'appelant. */
  load(): HttpResourceRef<CustomerProfile | undefined> {
    return httpResource<CustomerProfile>(() => URL);
  }

  update(changes: UpdateProfileRequest): Observable<CustomerProfile> {
    return this.http.patch<CustomerProfile>(URL, changes);
  }
}
