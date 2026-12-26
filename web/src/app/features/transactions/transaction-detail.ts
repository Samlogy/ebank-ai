import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  ElementRef,
  afterRenderEffect,
  computed,
  inject,
  input,
  output,
  viewChild,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { MoneyPipe } from '../../shared/money.pipe';
import { Account } from '../accounts/account';
import { accessDenied } from '../accounts/accounts.service';
import { TYPES, placeOf } from './transaction';
import { TransactionsService } from './transactions.service';

/** Panneau latéral. Charge la transaction lui-même : un lien direct marche sans que la liste la contienne. */
@Component({
  selector: 'app-transaction-detail',
  imports: [MoneyPipe, RouterLink],
  templateUrl: './transaction-detail.html',
  styleUrl: './transaction-detail.scss',
  host: { '(keydown.escape)': 'closed.emit()' },
})
export class TransactionDetail {
  private readonly title = viewChild<ElementRef<HTMLElement>>('title');

  readonly id = input.required<string>();
  readonly accounts = input.required<readonly Account[]>();
  readonly closed = output();

  protected readonly types = TYPES;
  protected readonly transaction = inject(TransactionsService).get(this.id);
  protected readonly notFound = computed(() => {
    const error = this.transaction.error();
    // 400 : identifiant mal formé dans l'adresse.
    return error instanceof HttpErrorResponse && [400, 404].includes(error.status);
  });
  /** Refus que réessayer ne changerait pas. */
  protected readonly refusal = computed(() => accessDenied(this.transaction.error()));
  protected readonly place = computed(() =>
    this.transaction.hasValue() ? placeOf(this.transaction.value(), this.accounts()) : undefined,
  );
  protected readonly bookedAt = computed(() =>
    this.transaction.hasValue()
      ? DATE_TIME.format(new Date(this.transaction.value().bookedAt))
      : '',
  );

  constructor() {
    // À l'ouverture, puis si une autre ligne est choisie : un lecteur d'écran lit le panneau.
    afterRenderEffect(() => {
      this.id();
      this.title()?.nativeElement.focus();
    });
  }
}

const DATE_TIME = new Intl.DateTimeFormat('fr-FR', {
  dateStyle: 'long',
  timeStyle: 'short',
  timeZone: 'Europe/Paris',
});
