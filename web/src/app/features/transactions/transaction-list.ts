import { DOCUMENT } from '@angular/common';
import {
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  afterRenderEffect,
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

const UUID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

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
  private readonly injector = inject(Injector);
  private readonly document = inject(DOCUMENT);
  private readonly page = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly title = viewChild.required<ElementRef<HTMLElement>>('title');
  private readonly state = viewChild.required<ElementRef<HTMLElement>>('state');
  private readonly more = viewChild<ElementRef<HTMLElement>>('more');
  private readonly params = toSignal(inject(ActivatedRoute).queryParamMap, { requireSync: true });

  protected readonly types = TYPES;
  protected readonly accountName = accountName;

  /** Compare le contenu : ouvrir une transaction change l'adresse, mais ne doit pas recharger la liste. */
  protected readonly filters = computed(() => filtersFrom(this.params()), {
    equal: (a, b) => JSON.stringify(a) === JSON.stringify(b),
  });
  /** Un identifiant et rien d'autre : `?transaction=export.csv` lancerait un export depuis un lien piégé. */
  protected readonly selected = computed(() => {
    const id = this.params().get('transaction');
    return id && UUID.test(id) ? id : null;
  });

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
  protected readonly exportFailed = signal(false);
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
    let opened: string | null = null;
    afterRenderEffect(() => {
      const id = this.selected();
      // Panneau fermé, par n'importe quel moyen : le focus revient sur la ligne qui l'avait ouvert.
      if (opened && !id && this.focusLost()) {
        const row = this.page.nativeElement.querySelector<HTMLElement>(`#transaction-${opened}`);
        (row ?? this.title().nativeElement).focus();
      }
      opened = id;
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

  protected remove(key: FilterKey): Promise<void> {
    return this.removeChips({ ...toModel(this.filters()), [key]: '' });
  }

  protected clear(): Promise<void> {
    return this.removeChips(toModel({}));
  }

  protected close(): void {
    void this.router.navigate([], {
      queryParams: { transaction: null },
      queryParamsHandling: 'merge',
    });
  }

  protected export(): void {
    this.exportFailed.set(false);
    this.transactions.export(this.filters()).subscribe({
      error: () => this.exportFailed.set(true),
    });
  }

  private async removeChips(model: ReturnType<typeof toModel>): Promise<void> {
    await this.show(model);
    // L'étiquette cliquée disparaît : le focus clavier serait perdu.
    this.title().nativeElement.focus();
  }

  private focusLost(): boolean {
    return this.document.activeElement === this.document.body;
  }

  /** « Afficher la suite » et « Réessayer » disparaissent selon la réponse : leur focus passe à l'état de la liste. */
  private keepFocus(): void {
    if (!this.focusLost()) {
      afterNextRender(
        () => {
          if (this.focusLost()) {
            this.state().nativeElement.focus();
          }
        },
        { injector: this.injector },
      );
    }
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
    this.keepFocus();
    this.loading.set(true);
    this.error.set(null);
    this.request = this.transactions.search(filters, this.nextCursor()).subscribe({
      next: ({ items, nextCursor }) => {
        this.keepFocus();
        this.items.update((shown) => [...shown, ...items]);
        this.nextCursor.set(nextCursor);
        this.loading.set(false);
      },
      error: (error: unknown) => {
        this.keepFocus();
        this.error.set(error);
        this.loading.set(false);
      },
    });
  }
}
