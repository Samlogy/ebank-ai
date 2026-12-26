import { Component, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { FormField, FormRoot, form } from '@angular/forms/signals';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { problemOf } from '../../core/api/problem-detail';
import { STEP_UP_REQUIRED } from '../../core/auth/auth.interceptor';
import { BrowserNavigation, stepUpUrl } from '../../core/auth/browser-navigation';
import { MoneyPipe } from '../../shared/money.pipe';
import { AccountsService, accessDenied } from '../accounts/accounts.service';
import { CreateTransferRequest, endpointsOf, refusalMessage } from './transfer';
import { EMPTY_TRANSFER, normalizeIban, toTransferRequest, transferRules } from './transfer-form';
import { TransfersService } from './transfers.service';

/** Saisie puis récapitulatif. Le résultat s'affiche sur la page du virement. */
@Component({
  selector: 'app-transfer-new',
  imports: [FormField, FormRoot, MoneyPipe],
  templateUrl: './transfer-new.html',
  styleUrl: './transfers.scss',
})
export class TransferNew {
  private readonly transfers = inject(TransfersService);
  private readonly navigation = inject(BrowserNavigation);
  private readonly router = inject(Router);
  private readonly title = viewChild<ElementRef<HTMLElement>>('title');

  /** Une par formulaire et non par clic : renvoyer la même demande ne débite pas deux fois. */
  private readonly idempotencyKey = crypto.randomUUID();

  protected readonly accounts = inject(AccountsService).list();
  protected readonly denied = computed(() => accessDenied(this.accounts.error()));
  protected readonly endpoints = computed(() =>
    endpointsOf(this.accounts.hasValue() ? this.accounts.value() : []),
  );

  /** Demande en cours de vérification ; `null` pendant la saisie. */
  protected readonly review = signal<CreateTransferRequest | null>(null);
  protected readonly sending = signal(false);
  protected readonly failure = signal('');

  protected readonly form = form(signal(EMPTY_TRANSFER), transferRules, {
    submission: {
      action: async () => this.showReview(),
      onInvalid: () => this.form().errorSummary()[0]?.fieldTree().focusBoundControl(),
    },
  });

  protected readonly sourceName = computed(() => this.nameOf(this.form.source().value()));
  protected readonly targetName = computed(() =>
    this.form.targetType().value() === 'IBAN'
      ? normalizeIban(this.form.iban().value()).replace(/.{4}(?=.)/g, '$& ')
      : this.nameOf(this.form.own().value()),
  );

  protected edit(): void {
    this.review.set(null);
    this.failure.set('');
    this.focusTitle();
  }

  protected async send(request: CreateTransferRequest): Promise<void> {
    this.sending.set(true);
    this.failure.set('');
    try {
      const { id } = await firstValueFrom(this.transfers.create(request, this.idempotencyKey));
      // Remplace la page : « Précédent » ne doit pas ramener à un virement déjà envoyé.
      await this.router.navigate(['/transfers', id], { replaceUrl: true });
    } catch (error: unknown) {
      const problem = problemOf(error);
      if (problem?.code === STEP_UP_REQUIRED && problem.transferId) {
        this.navigation.goTo(stepUpUrl(`/transfers/${problem.transferId}`));
        return;
      }
      this.failure.set(
        refusalMessage(problem?.code) ??
          'La réponse de la banque ne nous est pas parvenue. Vous pouvez réessayer : vous ne serez pas débité deux fois.',
      );
    }
    this.sending.set(false);
  }

  private showReview(): undefined {
    this.failure.set('');
    this.review.set(toTransferRequest(this.form().value(), this.endpoints()));
    this.focusTitle();
    return undefined;
  }

  /** Le contenu change sans changer de page : sans cela, un lecteur d'écran n'annoncerait rien. */
  private focusTitle(): void {
    this.title()?.nativeElement.focus();
  }

  private nameOf(id: string): string {
    return this.endpoints().find((endpoint) => endpoint.id === id)?.name ?? '';
  }
}
