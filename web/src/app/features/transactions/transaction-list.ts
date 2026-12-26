import {
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  linkedSignal,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormField, FormRoot, form, maxLength, pattern } from '@angular/forms/signals';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { AMOUNT_MESSAGE, AMOUNT_PATTERN } from '../../shared/amount-input';
import { MoneyPipe } from '../../shared/money.pipe';
import { accountName } from '../accounts/account';
import { AccountsService, accessDenied } from '../accounts/accounts.service';
import { TYPES, Transaction, byDay, filterRefusal, placeOf } from './transaction';
import { TransactionDetail } from './transaction-detail';
import {
  FilterKey,
  TransactionFilters,
  chipsOf,
  filtersFrom,
  toModel,
  toParams,
} from './transaction-filters';
import { TransactionsService } from './transactions.service';

/** Les filtres et la transaction ouverte sont dans l'adresse : « Précédent », le rechargement et un lien fonctionnent. */
@Component({
  selector: 'app-transaction-list',
  imports: [FormField, FormRoot, MoneyPipe, RouterLink, TransactionDetail],
  templateUrl: './transaction-list.html',
  styleUrl: './transactions.scss',
})
export class TransactionList {
  private readonly transactions = inject(TransactionsService);
  private readonly router = inject(Router);
  private readonly page = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly more = viewChild<ElementRef<HTMLElement>>('more');
  private readonly params = toSignal(inject(ActivatedRoute).queryParamMap, { requireSync: true });

  protected readonly types = TYPES;
  protected readonly accountName = accountName;

  /** Compare le contenu : ouvrir une transaction change l'adresse, mais ne doit pas recharger la liste. */
  protected readonly filters = computed(() => filtersFrom(this.params()), {
    equal: (a, b) => JSON.stringify(a) === JSON.stringify(b),
  });
  protected readonly selected = computed(() => this.params().get('transaction'));

  private readonly accountsResource = inject(AccountsService).list();
  /** Vide si les comptes n'ont pas pu être chargés : la liste reste utilisable sans leurs noms. */
  protected readonly accounts = computed(() =>
    this.accountsResource.hasValue() ? this.accountsResource.value() : [],
  );

  private readonly items = signal<readonly Transaction[]>([]);
  private readonly error = signal<unknown>(null);
  private request?: Subscription;
  protected readonly nextCursor = signal<string | null>(null);
  protected readonly loading = signal(false);

  protected readonly days = computed(() => byDay(this.items()));
  protected readonly count = computed(() => this.items().length);
  protected readonly chips = computed(() => chipsOf(this.filters(), this.accounts()));
  protected readonly exportUrl = computed(() => this.transactions.exportUrl(this.filters()));
  protected readonly failed = computed(() => this.error() !== null);
  /** Refus que réessayer ne changerait pas. */
  protected readonly refusal = computed(
    () => accessDenied(this.error()) ?? filterRefusal(this.error()),
  );

  /** Suit l'adresse : retirer une étiquette ou revenir en arrière remet aussi les champs à jour. */
  private readonly model = linkedSignal(() => toModel(this.filters()));
  protected readonly form = form(
    this.model,
    (path) => {
      pattern(path.minAmount, AMOUNT_PATTERN, { message: AMOUNT_MESSAGE });
      pattern(path.maxAmount, AMOUNT_PATTERN, { message: AMOUNT_MESSAGE });
      maxLength(path.q, 100, { message: '100 caractères au maximum.' });
    },
    {
      submission: {
        action: async () => this.show(this.model()),
        onInvalid: () => this.form().errorSummary()[0]?.fieldTree().focusBoundControl(),
      },
    },
  );

  constructor() {
    effect(() => {
      const filters = this.filters();
      untracked(() => this.restart(filters));
    });
    effect((onCleanup) => {
      const more = this.more()?.nativeElement;
      // À chaque page reçue : si le bouton est encore visible sur un grand écran, il faut continuer.
      this.items();
      if (!more) {
        return;
      }
      const observer = new IntersectionObserver((entries) => {
        if (entries.some(({ isIntersecting }) => isIntersecting)) {
          this.loadMore();
        }
      });
      observer.observe(more);
      onCleanup(() => observer.disconnect());
    });
    inject(DestroyRef).onDestroy(() => this.request?.unsubscribe());
  }

  protected placeOf(transaction: Transaction): string | undefined {
    return placeOf(transaction, this.accounts());
  }

  protected loadMore(): void {
    if (!this.loading()) {
      this.load(this.filters());
    }
  }

  protected remove(key: FilterKey): void {
    void this.show({ ...toModel(this.filters()), [key]: '' });
  }

  protected clear(): void {
    void this.show(toModel({}));
  }

  protected async close(id: string): Promise<void> {
    await this.router.navigate([], {
      queryParams: { transaction: null },
      queryParamsHandling: 'merge',
    });
    // Le panneau disparaît avec le focus : on le rend à la ligne ouverte.
    this.page.nativeElement.querySelector<HTMLElement>(`#transaction-${CSS.escape(id)}`)?.focus();
  }

  private async show(model: ReturnType<typeof toModel>): Promise<undefined> {
    await this.router.navigate([], { queryParams: toParams(model) });
    return undefined;
  }

  private restart(filters: TransactionFilters): void {
    // Une réponse tardive aux anciens filtres se mélangerait à la nouvelle liste.
    this.request?.unsubscribe();
    this.items.set([]);
    this.nextCursor.set(null);
    this.load(filters);
  }

  private load(filters: TransactionFilters): void {
    this.loading.set(true);
    this.error.set(null);
    this.request = this.transactions.search(filters, this.nextCursor()).subscribe({
      next: ({ items, nextCursor }) => {
        this.items.update((shown) => [...shown, ...items]);
        this.nextCursor.set(nextCursor);
        this.loading.set(false);
      },
      error: (error: unknown) => {
        this.error.set(error);
        this.loading.set(false);
      },
    });
  }
}
