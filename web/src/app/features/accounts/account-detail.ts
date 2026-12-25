import { DOCUMENT } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, ElementRef, computed, inject, input, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { problemOf } from '../../core/api/problem-detail';
import { MoneyPipe } from '../../shared/money.pipe';
import { ACCOUNT_TYPE_LABELS, Pocket, Rib } from './account';
import { AccountsService } from './accounts.service';
import { PocketForm } from './pocket-form';

@Component({
  selector: 'app-account-detail',
  imports: [MoneyPipe, PocketForm, RouterLink],
  templateUrl: './account-detail.html',
  styleUrl: './accounts.scss',
})
export class AccountDetail {
  private readonly service = inject(AccountsService);
  private readonly document = inject(DOCUMENT);
  private readonly pocketsTitle = viewChild<ElementRef<HTMLElement>>('pocketsTitle');

  /** Paramètre `:id` de la route. */
  readonly id = input.required<string>();

  protected readonly typeLabels = ACCOUNT_TYPE_LABELS;
  protected readonly account = this.service.get(this.id);
  protected readonly notFound = computed(() => {
    const error = this.account.error();
    // 400 : identifiant mal formé dans l'adresse.
    return error instanceof HttpErrorResponse && [400, 404].includes(error.status);
  });
  protected readonly busy = signal(false);
  protected readonly notice = signal('');
  protected readonly failure = signal('');

  protected copyRib(): Promise<void> {
    return this.run('Le RIB n’a pas pu être copié.', async () => {
      const rib = await firstValueFrom(this.service.rib(this.id()));
      await this.document.defaultView!.navigator.clipboard.writeText(ribText(rib));
      this.notice.set('RIB copié.');
    });
  }

  protected pocketCreated(pocket: Pocket): void {
    this.failure.set('');
    this.notice.set(`Pocket « ${pocket.name} » créée.`);
    this.account.reload();
  }

  protected closePocket(pocket: Pocket): Promise<void> {
    return this.run('La clôture a échoué. Veuillez réessayer.', async () => {
      await firstValueFrom(this.service.closePocket(this.id(), pocket.id));
      this.notice.set(`Pocket « ${pocket.name} » clôturée.`);
      // Le bouton cliqué va disparaître : le focus clavier retomberait en haut de la page.
      this.pocketsTitle()?.nativeElement.focus();
      this.account.reload();
    });
  }

  private async run(failure: string, action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.notice.set('');
    this.failure.set('');
    try {
      await action();
    } catch (error: unknown) {
      this.failure.set(
        problemOf(error)?.code === 'POCKET_NOT_EMPTY'
          ? 'Cette pocket contient encore de l’argent : videz-la avant de la clôturer.'
          : failure,
      );
    } finally {
      this.busy.set(false);
    }
  }
}

function ribText({ holder, iban, bic, bankName }: Rib): string {
  const grouped = iban.replace(/.{4}(?=.)/g, '$& ');
  return `Titulaire : ${holder}\nIBAN : ${grouped}\nBIC : ${bic}\nBanque : ${bankName}`;
}
