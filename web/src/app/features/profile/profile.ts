import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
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
  private readonly injector = inject(Injector);
  private readonly editButton = viewChild<ElementRef<HTMLButtonElement>>('editButton');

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
    return this.forbidden()
      ? 'Cette page est réservée aux clients.'
      : "Votre profil n'a pas pu être chargé.";
  });

  protected readonly forbidden = computed(() => {
    const error = this.profile.error();
    return error instanceof HttpErrorResponse && error.status === 403;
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
    {
      submission: {
        action: () => this.save(),
        onInvalid: () => this.form().errorSummary()[0]?.fieldTree().focusBoundControl(),
      },
    },
  );

  protected edit(profile: CustomerProfile): void {
    this.form().reset(toFormModel(profile));
    this.saved.set(false);
    this.saveError.set(null);
    this.editing.set(true);
    this.afterRender(() => this.form.phone().focusBoundControl());
  }

  protected close(): void {
    this.editing.set(false);
    this.afterRender(() => this.editButton()?.nativeElement.focus());
  }

  /** Le bouton cliqué disparaît : sans cela, l'utilisateur au clavier repartirait du haut de la page. */
  private afterRender(focus: () => void): void {
    afterNextRender(focus, { injector: this.injector });
  }

  /** `value()` lève une erreur quand le chargement a échoué. */
  private currentProfile(): CustomerProfile | undefined {
    return this.profile.hasValue() ? this.profile.value() : undefined;
  }

  private async save(): Promise<TreeValidationResult> {
    this.saveError.set(null);
    try {
      const changes = toRequest(this.model(), this.currentProfile());
      this.profile.set(await firstValueFrom(this.service.update(changes)));
      this.close();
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
      fieldErrors[0].fieldTree().focusBoundControl();
      return fieldErrors;
    }
    if (problem?.code === 'CUSTOMER_NOT_ACTIVE') {
      // Suspendu pendant la saisie : la page rechargée l'explique et retire « Modifier ».
      this.editing.set(false);
      this.profile.reload();
      return undefined;
    }
    this.saveError.set((problem?.code === 'CONCURRENT_UPDATE' && problem.detail) || SAVE_FAILED);
    return undefined;
  }
}
