import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { problemOf } from '../../core/api/problem-detail';
import { STEP_UP_REQUIRED } from '../../core/auth/auth.interceptor';
import { BrowserNavigation, stepUpUrl } from '../../core/auth/browser-navigation';
import { MoneyPipe } from '../../shared/money.pipe';
import { accessDenied } from '../accounts/accounts.service';
import { Transfer, refusalMessage } from './transfer';
import { TransfersService } from './transfers.service';

const TITLES: Record<Transfer['status'], string> = {
  EXECUTED: 'Virement exécuté',
  REJECTED: 'Virement refusé',
  EXPIRED: 'Virement expiré',
  PENDING_SCA: 'Confirmez votre virement',
};

/** Résultat d'un virement. C'est aussi la page de retour après la saisie d'un code OTP. */
@Component({
  selector: 'app-transfer-detail',
  imports: [MoneyPipe, RouterLink],
  templateUrl: './transfer-detail.html',
  styleUrl: './transfers.scss',
})
export class TransferDetail {
  private readonly transfers = inject(TransfersService);
  private readonly navigation = inject(BrowserNavigation);

  /** Paramètre `:id` de la route. */
  readonly id = input.required<string>();

  /** Une par virement et non par clic, comme à la création. */
  private readonly idempotencyKey = computed(() => ({ id: this.id(), key: crypto.randomUUID() }));

  protected readonly titles = TITLES;
  protected readonly transfer = this.transfers.get(this.id);
  protected readonly denied = computed(() => accessDenied(this.transfer.error()));
  protected readonly notFound = computed(() => {
    const error = this.transfer.error();
    // 400 : identifiant mal formé dans l'adresse.
    return error instanceof HttpErrorResponse && [400, 404].includes(error.status);
  });
  protected readonly confirming = signal(false);
  protected readonly failure = signal('');

  protected reason(code: string | null): string {
    return refusalMessage(code) ?? 'La banque a refusé ce virement.';
  }

  protected async confirm(): Promise<void> {
    this.confirming.set(true);
    this.failure.set('');
    try {
      const { id, key } = this.idempotencyKey();
      this.transfer.set(await firstValueFrom(this.transfers.confirm(id, key)));
    } catch (error: unknown) {
      if (problemOf(error)?.code === STEP_UP_REQUIRED) {
        this.navigation.goTo(stepUpUrl(`/transfers/${this.id()}`));
        return;
      }
      this.failure.set(
        'La confirmation a échoué. Vous pouvez réessayer : vous ne serez pas débité deux fois.',
      );
    }
    this.confirming.set(false);
  }
}
