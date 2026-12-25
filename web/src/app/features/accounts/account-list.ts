import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { problemOf } from '../../core/api/problem-detail';
import { MoneyPipe } from '../../shared/money.pipe';
import { ACCOUNT_TYPE_LABELS } from './account';
import { AccountsService, accessDenied } from './accounts.service';

@Component({
  selector: 'app-account-list',
  imports: [MoneyPipe, RouterLink],
  templateUrl: './account-list.html',
  styleUrl: './accounts.scss',
})
export class AccountList {
  private readonly service = inject(AccountsService);

  protected readonly typeLabels = ACCOUNT_TYPE_LABELS;
  protected readonly accounts = this.service.list();
  protected readonly denied = computed(() => accessDenied(this.accounts.error()));
  protected readonly opening = signal(false);
  protected readonly notice = signal('');
  protected readonly failure = signal('');

  protected async openSavings(): Promise<void> {
    this.opening.set(true);
    this.notice.set('');
    this.failure.set('');
    try {
      await firstValueFrom(this.service.openSavings());
      this.notice.set('Votre compte épargne est ouvert.');
      this.accounts.reload();
    } catch (error: unknown) {
      this.failure.set(
        problemOf(error)?.code === 'ACCOUNT_LIMIT_REACHED'
          ? 'Vous avez déjà le nombre maximal de comptes épargne.'
          : "L'ouverture a échoué. Veuillez réessayer.",
      );
    } finally {
      this.opening.set(false);
    }
  }
}
