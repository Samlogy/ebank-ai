import { SchemaPathTree, maxLength, pattern, required } from '@angular/forms/signals';
import { CustomerProfile, UpdateProfileRequest } from './customer-profile';

/** Valeurs à plat : un champ vide vaut `''`, comme dans un `<input>`. */
export interface ProfileFormModel {
  phone: string;
  line1: string;
  line2: string;
  postalCode: string;
  city: string;
  country: string;
}

export const PROFILE_FIELDS: readonly {
  readonly name: keyof ProfileFormModel;
  readonly label: string;
  readonly autocomplete: string;
}[] = [
  { name: 'phone', label: 'Téléphone (ex. +33612345678)', autocomplete: 'tel' },
  { name: 'line1', label: 'Adresse', autocomplete: 'address-line1' },
  { name: 'line2', label: "Complément d'adresse (facultatif)", autocomplete: 'address-line2' },
  { name: 'postalCode', label: 'Code postal', autocomplete: 'postal-code' },
  { name: 'city', label: 'Ville', autocomplete: 'address-level2' },
  { name: 'country', label: 'Pays (2 lettres, ex. FR)', autocomplete: 'country' },
];

export function toFormModel(profile: CustomerProfile): ProfileFormModel {
  return {
    phone: profile.phone ?? '',
    line1: profile.address?.line1 ?? '',
    line2: profile.address?.line2 ?? '',
    postalCode: profile.address?.postalCode ?? '',
    city: profile.address?.city ?? '',
    country: profile.address?.country ?? '',
  };
}

export function toRequest(model: ProfileFormModel): UpdateProfileRequest {
  return {
    phone: model.phone.trim() || undefined,
    address: hasAddress(model)
      ? {
          line1: model.line1.trim(),
          line2: model.line2.trim() || null,
          postalCode: model.postalCode.trim(),
          city: model.city.trim(),
          country: model.country.trim().toUpperCase(),
        }
      : undefined,
  };
}

/** Mêmes règles que le contrat API ; le serveur reste seul juge. */
export function profileRules(
  path: SchemaPathTree<ProfileFormModel>,
  saved: () => CustomerProfile | undefined,
): void {
  // L'API ne sait pas effacer une valeur : un champ déjà renseigné ne peut pas redevenir vide.
  required(path.phone, {
    when: () => !!saved()?.phone,
    message: 'Le téléphone ne peut pas être supprimé.',
  });
  pattern(path.phone, /^\s*\+[1-9]\d{7,14}\s*$/, {
    message: 'Format international attendu, par exemple +33612345678.',
  });

  // L'adresse est facultative, mais complète dès qu'un de ses champs est rempli.
  for (const field of [path.line1, path.postalCode, path.city, path.country]) {
    required(field, {
      when: ({ valueOf }) => !!saved()?.address || hasAddress(valueOf(path)),
      message: 'Ce champ est obligatoire.',
    });
  }
  maxLength(path.line1, 120, { message: '120 caractères au maximum.' });
  maxLength(path.line2, 120, { message: '120 caractères au maximum.' });
  maxLength(path.postalCode, 12, { message: '12 caractères au maximum.' });
  maxLength(path.city, 80, { message: '80 caractères au maximum.' });
  pattern(path.country, /^\s*[A-Za-z]{2}\s*$/, { message: 'Code pays à 2 lettres attendu.' });
}

function hasAddress({ line1, line2, postalCode, city, country }: ProfileFormModel): boolean {
  return [line1, line2, postalCode, city, country].some((value) => value.trim() !== '');
}
