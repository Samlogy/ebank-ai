import {
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { FormField, FormRoot, form } from '@angular/forms/signals';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { problemOf } from '../../core/api/problem-detail';
import { STEP_UP_REQUIRED } from '../../core/auth/auth.interceptor';
import { BrowserNavigation, stepUpUrl } from '../../core/auth/browser-navigation';
import { MoneyPipe } from '../../shared/money.pipe';
import { AccountsService, accessDenied } from '../accounts/accounts.service';
import { CreateTransferRequest, IDEMPOTENCY_KEY_REUSED, endpointsOf, refusalOf } from './transfer';
import { EMPTY_TRANSFER, normalizeIban, toTransferRequest, transferRules } from './transfer-form';
import { TransfersService } from './transfers.service';

/** Le virement a peut-être été exécuté. La clé d'idempotence ne protège que sur cette page. */
const UNKNOWN_OUTCOME =
  'La réponse de la banque ne nous est pas parvenue. Réessayez sur cette page : vous ne serez pas débité deux fois. ' +
  'Si vous la quittez, vérifiez vos comptes avant de refaire ce virement.';

/** Saisie puis récapitulatif. Le résultat s'affiche sur la page du virement. */
@Component({
  selector: 'app-transfer-new',
  imports: [FormField, FormRoot, MoneyPipe, RouterLink],
  templateUrl: './transfer-new.html',
  styleUrl: './transfers.scss',
})
export class TransferNew {
  private readonly transfers = inject(TransfersService);
  private readonly navigation = inject(BrowserNavigation);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly title = viewChild<ElementRef<HTMLElement>>('title');

  /** Une par formulaire et non par clic : renvoyer la même demande ne débite pas deux fois. */
  private idempotencyKey: string = crypto.randomUUID();
  private destroyed = false;

  protected readonly accounts = inject(AccountsService).list();
  protected readonly denied = computed(() => accessDenied(this.accounts.error()));
  protected readonly endpoints = computed(() =>
    endpointsOf(this.accounts.hasValue() ? this.accounts.value() : []),
  );

  /** Demande en cours de vérification ; `null` pendant la saisie. */
  protected readonly review = signal<CreateTransferRequest | null>(null);
  protected readonly sending = signal(false);
  protected readonly failure = signal('');
  /** La première demande a pu passer : renvoyer celle-ci donnerait toujours la même erreur. */
  protected readonly keyReused = signal(false);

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

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
  }

  protected edit(): void {
    this.review.set(null);
    this.failure.set('');
    this.focusTitle();
  }

  protected async send(request: CreateTransferRequest): Promise<void> {
    this.sending.set(true);
    this.failure.set('');
    const outcome = await firstValueFrom(this.transfers.create(request, this.idempotencyKey)).catch(
      (error: unknown) => ({ error }),
    );
    this.sending.set(false);
    if (this.destroyed) {
      // Le client est passé à une autre page : ne pas l'en faire sortir.
      return;
    }
    if (!('error' in outcome)) {
      // Remplace la page : « Précédent » ne doit pas ramener à un virement déjà envoyé.
      await this.router.navigate(['/transfers', outcome.id], { replaceUrl: true });
      return;
    }
    const problem = problemOf(outcome.error);
    if (problem?.code === STEP_UP_REQUIRED && problem.transferId) {
      this.navigation.goTo(stepUpUrl(`/transfers/${problem.transferId}`));
      return;
    }
    this.keyReused.set(problem?.code === IDEMPOTENCY_KEY_REUSED);
    this.failure.set(refusalOf(outcome.error) ?? UNKNOWN_OUTCOME);
  }

  /** Autre virement, donc autre clé. */
  protected startOver(): void {
    this.idempotencyKey = crypto.randomUUID();
    this.keyReused.set(false);
    this.form().reset(EMPTY_TRANSFER);
    this.accounts.reload();
    this.edit();
  }

  private showReview(): undefined {
    this.failure.set('');
    this.review.set(toTransferRequest(this.form().value(), this.endpoints()));
    this.focusTitle();
    return undefined;
  }

  /** Le contenu change sans changer de page : sans cela, un lecteur d'écran n'annoncerait rien. */
  private focusTitle(): void {
    afterNextRender(() => this.title()?.nativeElement.focus(), { injector: this.injector });
  }

  private nameOf(id: string): string {
    return this.endpoints().find((endpoint) => endpoint.id === id)?.name ?? '';
  }
}
