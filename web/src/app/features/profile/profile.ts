import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormField, FormRoot, TreeValidationResult, form } from '@angular/forms/signals';
import { firstValueFrom } from 'rxjs';
import { ACCOUNT_CONSOLE_URL } from '../../core/auth/browser-navigation';
import { CustomerProfile, ProblemDetail } from './customer-profile';
import {
  PROFILE_FIELDS,
  ProfileFormModel,
  profileRules,
  toFormModel,
  toRequest,
} from './profile-form';
import { ProfileService } from './profile.service';

const SAVE_FAILED = "L'enregistrement a échoué. Veuillez réessayer.";

@Component({
  selector: 'app-profile',
  imports: [DatePipe, FormField, FormRoot],
  templateUrl: './profile.html',
  styleUrl: './profile.scss',
})
export class Profile {
  private readonly service = inject(ProfileService);

  protected readonly accountConsoleUrl = ACCOUNT_CONSOLE_URL;
  protected readonly fields = PROFILE_FIELDS;
  protected readonly profile = this.service.load();
  protected readonly editing = signal(false);
  protected readonly saved = signal(false);
  protected readonly saveError = signal<string | null>(null);

  protected readonly loadError = computed(() => {
    const error = this.profile.error();
    if (!error) {
      return null;
    }
    return error instanceof HttpErrorResponse && error.status === 403
      ? 'Cette page est réservée aux clients.'
      : "Votre profil n'a pas pu être chargé.";
  });

  private readonly model = signal<ProfileFormModel>({
    phone: '',
    line1: '',
    line2: '',
    postalCode: '',
    city: '',
    country: '',
  });

  protected readonly form = form(
    this.model,
    (path) => profileRules(path, () => this.currentProfile()),
    { submission: { action: () => this.save() } },
  );

  protected edit(profile: CustomerProfile): void {
    this.form().reset(toFormModel(profile));
    this.saved.set(false);
    this.saveError.set(null);
    this.editing.set(true);
  }

  protected cancel(): void {
    this.editing.set(false);
  }

  /** `value()` lève une erreur quand le chargement a échoué. */
  private currentProfile(): CustomerProfile | undefined {
    return this.profile.hasValue() ? this.profile.value() : undefined;
  }

  private async save(): Promise<TreeValidationResult> {
    this.saveError.set(null);
    try {
      this.profile.set(await firstValueFrom(this.service.update(toRequest(this.model()))));
      this.editing.set(false);
      this.saved.set(true);
      return undefined;
    } catch (error: unknown) {
      return this.explain(error);
    }
  }

  /** Place chaque erreur du serveur sous son champ ; sinon, un message général. */
  private explain(error: unknown): TreeValidationResult {
    const problem =
      error instanceof HttpErrorResponse ? (error.error as ProblemDetail | null) : null;
    const fieldErrors = (problem?.errors ?? []).flatMap(({ field, message }) => {
      const known = PROFILE_FIELDS.find(({ name }) => name === field.replace('address.', ''));
      return known ? [{ kind: 'server', message, fieldTree: this.form[known.name] }] : [];
    });
    if (fieldErrors.length > 0) {
      return fieldErrors;
    }
    const explained =
      problem?.code === 'CUSTOMER_NOT_ACTIVE' || problem?.code === 'CONCURRENT_UPDATE';
    this.saveError.set((explained && problem?.detail) || SAVE_FAILED);
    return undefined;
  }
}
