import { HttpErrorResponse } from '@angular/common/http';

/** Erreur API (RFC 9457) ; `errors` n'existe que pour `VALIDATION_ERROR`. */
export interface ProblemDetail {
  readonly detail?: string;
  readonly code?: string;
  /** Virement en attente, avec `STEP_UP_REQUIRED`. */
  readonly transferId?: string;
  readonly errors?: readonly { readonly field: string; readonly message: string }[];
}

/** `null` si la réponse ne vient pas de l'API : coupure réseau, page d'erreur d'un proxy… */
export function problemOf(error: unknown): ProblemDetail | null {
  const body: unknown = error instanceof HttpErrorResponse ? error.error : null;
  return typeof body === 'object' && body !== null && 'code' in body
    ? (body as ProblemDetail)
    : null;
}
