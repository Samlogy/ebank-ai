export interface Address {
  readonly line1: string;
  readonly line2?: string | null;
  readonly postalCode: string;
  readonly city: string;
  /** ISO 3166-1 alpha-2. */
  readonly country: string;
}

/** Réponse de `/api/v1/customers/me`. */
export interface CustomerProfile {
  readonly id: string;
  readonly username: string | null;
  readonly email: string | null;
  readonly firstName: string | null;
  readonly lastName: string | null;
  readonly phone: string | null;
  readonly address: Address | null;
  readonly status: 'ACTIVE' | 'SUSPENDED' | 'CLOSED';
  readonly kycStatus: 'NOT_STARTED' | 'PENDING' | 'VERIFIED' | 'REJECTED';
  readonly createdAt: string;
}

/** Un champ absent reste inchangé. */
export interface UpdateProfileRequest {
  readonly phone?: string;
  readonly address?: Address;
}

/** Erreur API (RFC 9457) ; `errors` n'existe que pour `VALIDATION_ERROR`. */
export interface ProblemDetail {
  readonly detail?: string;
  readonly code?: string;
  readonly errors?: readonly { readonly field: string; readonly message: string }[];
}
