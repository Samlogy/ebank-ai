import { HttpErrorResponse } from '@angular/common/http';

/** Erreur API (RFC 9457) ; `errors` n'existe que pour `VALIDATION_ERROR`. */
export interface ProblemDetail {
  readonly detail?: string;
  readonly code?: string;
  readonly errors?: readonly { readonly field: string; readonly message: string }[];
}

/** `null` si l'erreur ne vient pas de l'API (réseau, proxy…). */
export function problemOf(error: unknown): ProblemDetail | null {
  return error instanceof HttpErrorResponse ? (error.error as ProblemDetail | null) : null;
}
