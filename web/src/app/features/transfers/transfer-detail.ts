import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  ElementRef,
  afterRenderEffect,
  computed,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { problemOf } from '../../core/api/problem-detail';
import { STEP_UP_REQUIRED } from '../../core/auth/auth.interceptor';
import { BrowserNavigation, stepUpUrl } from '../../core/auth/browser-navigation';
import { MoneyPipe } from '../../shared/money.pipe';
import { accessDenied } from '../accounts/accounts.service';
import { Transfer, refusalMessage, refusalOf } from './transfer';
import { TransfersService } from './transfers.service';

const TITLES: Record<Transfer['status'], string> = {
  EXECUTED: 'Virement exécuté',
  REJECTED: 'Virement refusé',
  EXPIRED: 'Virement expiré',
  PENDING_SCA: 'Confirmez votre virement',
};

const UNKNOWN_OUTCOME =
  'La réponse de la banque ne nous est pas parvenue. Vous pouvez réessayer : vous ne serez pas débité deux fois.';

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
  private readonly title = viewChild<ElementRef<HTMLElement>>('title');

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

  private readonly status = computed(() =>
    this.transfer.hasValue() ? this.transfer.value().status : undefined,
  );

  constructor() {
    // Au chargement puis à chaque résultat : le bouton cliqué disparaît, et un lecteur d'écran lit le titre.
    afterRenderEffect(() => {
      this.status();
      this.title()?.nativeElement.focus();
    });
  }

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
      const code = problemOf(error)?.code;
      if (code === STEP_UP_REQUIRED) {
        this.navigation.goTo(stepUpUrl(`/transfers/${this.id()}`));
      } else if (code === 'CONCURRENT_UPDATE') {
        // Il vient d'expirer : la page rechargée le dira.
        this.transfer.reload();
      } else {
        this.failure.set(refusalOf(error) ?? UNKNOWN_OUTCOME);
      }
    } finally {
      this.confirming.set(false);
    }
  }
}
