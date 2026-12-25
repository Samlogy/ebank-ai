export type Role = 'CUSTOMER' | 'ADVISOR' | 'ADMIN';

/** Réponse de `GET /api/v1/me`. */
export interface User {
  readonly id: string;
  readonly username: string;
  readonly email: string;
  readonly roles: readonly Role[];
}
