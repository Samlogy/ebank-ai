import { Component, inject, input, output, signal } from '@angular/core';
import {
  FormField,
  FormRoot,
  TreeValidationResult,
  form,
  maxLength,
  pattern,
  validate,
} from '@angular/forms/signals';
import { firstValueFrom } from 'rxjs';
import { problemOf } from '../../core/api/problem-detail';
import { CreatePocketRequest, Pocket } from './account';
import { AccountsService } from './accounts.service';

const EMPTY = { name: '', goal: '' };

/** Champ du formulaire correspondant à chaque erreur de l'API. */
const FIELD_BY_API_NAME: Partial<Record<string, keyof typeof EMPTY>> = {
  name: 'name',
  'goalAmount.amount': 'goal',
};

/** L'objectif reste une chaîne : seule la virgule française devient un point. */
export function toRequest(model: typeof EMPTY): CreatePocketRequest {
  const amount = model.goal.replace(/\s/g, '').replace(',', '.');
  return {
    name: model.name.trim(),
    goalAmount: amount ? { amount, currency: 'EUR' } : undefined,
  };
}

@Component({
  selector: 'app-pocket-form',
  imports: [FormField, FormRoot],
  templateUrl: './pocket-form.html',
  styleUrl: './accounts.scss',
})
export class PocketForm {
  private readonly service = inject(AccountsService);

  readonly accountId = input.required<string>();
  readonly created = output<Pocket>();

  protected readonly failure = signal('');

  protected readonly form = form(
    signal(EMPTY),
    (path) => {
      validate(path.name, ({ value }) =>
        value().trim() ? undefined : { kind: 'required', message: 'Donnez un nom à la pocket.' },
      );
      maxLength(path.name, 40, { message: '40 caractères au maximum.' });
      pattern(path.goal, /^\s*(?![0\s]+([.,]0+)?\s*$)(\d\s*){1,13}([.,]\d{1,2})?\s*$/, {
        message: 'Montant positif attendu, avec 2 décimales au maximum.',
      });
    },
    {
      submission: {
        action: () => this.create(),
        onInvalid: () => this.form().errorSummary()[0]?.fieldTree().focusBoundControl(),
      },
    },
  );

  private async create(): Promise<TreeValidationResult> {
    this.failure.set('');
    try {
      const request = toRequest(this.form().value());
      const pocket = await firstValueFrom(this.service.createPocket(this.accountId(), request));
      this.form().reset(EMPTY);
      this.created.emit(pocket);
      return undefined;
    } catch (error: unknown) {
      return this.explain(error);
    }
  }

  private explain(error: unknown): TreeValidationResult {
    const problem = problemOf(error);
    if (problem?.code === 'POCKET_NAME_TAKEN') {
      return [
        {
          kind: 'server',
          message: 'Une pocket porte déjà ce nom.',
          fieldTree: this.form.name,
        },
      ];
    }
    const fieldErrors = (problem?.errors ?? []).flatMap(({ field, message }) => {
      const name = FIELD_BY_API_NAME[field];
      return name ? [{ kind: 'server', message, fieldTree: this.form[name] }] : [];
    });
    if (fieldErrors.length > 0) {
      return fieldErrors;
    }
    this.failure.set(
      problem?.code === 'POCKET_LIMIT_REACHED'
        ? 'Vous avez atteint le nombre maximal de pockets pour ce compte.'
        : 'La création a échoué. Veuillez réessayer.',
    );
    return undefined;
  }
}
