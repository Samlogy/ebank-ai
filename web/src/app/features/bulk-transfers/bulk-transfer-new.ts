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
import {
  IDEMPOTENCY_KEY_REUSED,
  endpointsOf,
  refusalMessage,
  refusalOf,
} from '../transfers/transfer';
import {
  BulkTransferPreview,
  BulkTransferRequest,
  Finding,
  MAX_LINES,
  MIN_LINES,
  describe,
  locate,
} from './bulk-transfer';
import {
  bulkRules,
  centsOf,
  emptyBulk,
  emptyLine,
  invalidAmounts,
  isBlank,
  toBulkRequest,
  totalOf,
} from './bulk-transfer-form';
import { BulkTransfersService } from './bulk-transfers.service';
import { MAX_FILE_SIZE, decodeCsv, parseCsv } from './csv-import';

/** Le lot a peut-être été exécuté. La clé d'idempotence ne protège que sur cette page. */
const UNKNOWN_OUTCOME =
  'La réponse de la banque ne nous est pas parvenue. Réessayez sur cette page : vous ne serez pas débité deux fois. ' +
  'Si vous la quittez, vérifiez vos comptes avant de refaire ce virement groupé.';

/** Sans dire que rien n'a été débité : un envoi précédent a pu passer. */
const PREVIEW_FAILED = "Le virement groupé n'a pas pu être vérifié. Vous pouvez réessayer.";

/** Saisie ou import CSV, puis récapitulatif contrôlé par la banque. Le résultat a sa propre page. */
@Component({
  selector: 'app-bulk-transfer-new',
  imports: [FormField, FormRoot, MoneyPipe, RouterLink],
  templateUrl: './bulk-transfer-new.html',
  styleUrl: './bulk-transfers.scss',
})
export class BulkTransferNew {
  private readonly transfers = inject(BulkTransfersService);
  private readonly navigation = inject(BrowserNavigation);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly title = viewChild<ElementRef<HTMLElement>>('title');
  private readonly addButton = viewChild<ElementRef<HTMLElement>>('add');

  /** Une par formulaire et non par clic : renvoyer la même demande ne débite pas deux fois. */
  private idempotencyKey: string = crypto.randomUUID();
  private destroyed = false;

  protected readonly minLines = MIN_LINES;
  protected readonly maxLines = MAX_LINES;
  protected readonly describe = describe;

  protected readonly accounts = inject(AccountsService).list();
  protected readonly denied = computed(() => accessDenied(this.accounts.error()));
  /** Sans les pockets : un virement groupé part toujours d'un compte. */
  protected readonly sources = computed(() =>
    endpointsOf(this.accounts.hasValue() ? this.accounts.value() : []).filter(
      ({ pocketId }) => !pocketId,
    ),
  );

  /** Demande contrôlée par la banque ; `null` pendant la saisie. */
  protected readonly review = signal<{
    readonly request: BulkTransferRequest;
    readonly preview: BulkTransferPreview;
  } | null>(null);
  protected readonly sending = signal(false);
  /** Un envoi est resté sans réponse. Vrai jusqu'au prochain virement groupé, même si le client modifie. */
  protected readonly unknownOutcome = signal(false);
  protected readonly unknownOutcomeMessage = UNKNOWN_OUTCOME;
  protected readonly failure = signal('');
  /** Erreurs qui ne se rattachent à aucun champ du tableau. */
  protected readonly otherErrors = signal<readonly string[]>([]);
  protected readonly importReport = signal<{
    readonly summary: string;
    readonly problems: readonly string[];
  } | null>(null);
  /** La première demande a pu passer : renvoyer celle-ci donnerait toujours la même erreur. */
  protected readonly keyReused = signal(false);

  /** Par IBAN et non par numéro de ligne : l'erreur reste juste si une ligne est ajoutée ou retirée. */
  private readonly refusedIbans = signal<{
    readonly source: string;
    readonly reasons: ReadonlyMap<string, string>;
  }>({ source: '', reasons: new Map() });

  private readonly model = signal(emptyBulk());
  protected readonly form = form(
    this.model,
    bulkRules((source, iban) => {
      const refused = this.refusedIbans();
      return refused.source === source ? refused.reasons.get(iban) : undefined;
    }),
    {
      submission: {
        action: async () => this.verify(),
        onInvalid: () => this.focusFirstError(),
      },
    },
  );

  protected readonly total = computed(() => totalOf(this.model().lines));
  protected readonly invalidAmounts = computed(() => invalidAmounts(this.model().lines));
  /** Compte de la demande vérifiée, et non du formulaire : il a pu changer pendant la vérification. */
  protected readonly checkedSource = computed(() =>
    this.sources().find(({ id }) => id === this.review()?.request.sourceAccountId),
  );
  /** La banque ne contrôle le solde qu'à l'envoi : prévenir évite de ressaisir tout le tableau. */
  protected readonly overdrawn = computed(() => {
    const total = this.review()?.preview.total;
    const balance = this.checkedSource()?.balance;
    return !!total && !!balance && centsOf(balance) < centsOf(total);
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
  }

  protected addLine(): void {
    this.model.update((model) => ({ ...model, lines: [...model.lines, emptyLine()] }));
    afterNextRender(
      () => this.form.lines[this.model().lines.length - 1].iban().focusBoundControl(),
      {
        injector: this.injector,
      },
    );
  }

  protected removeLine(index: number): void {
    this.model.update((model) => ({ ...model, lines: model.lines.filter((_, i) => i !== index) }));
    // Le bouton cliqué a disparu avec sa ligne.
    this.addButton()?.nativeElement.focus();
  }

  protected async importCsv(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    if (!file) {
      return;
    }
    this.importReport.set(null);
    if (file.size > MAX_FILE_SIZE) {
      this.importReport.set({
        summary: "Rien n'a été importé : ce fichier est trop volumineux.",
        problems: [],
      });
    } else {
      try {
        this.addImported(decodeCsv(await file.arrayBuffer()));
      } catch {
        this.importReport.set({ summary: "Ce fichier n'a pas pu être lu.", problems: [] });
      }
    }
    // Sinon, choisir à nouveau le même fichier après l'avoir corrigé ne déclencherait rien.
    input.value = '';
  }

  private addImported(text: string): void {
    const { lines, problems } = parseCsv(text);
    const kept = this.model().lines.filter((line) => !isBlank(line));
    const all = [...kept, ...lines];
    if (problems.length) {
      this.importReport.set({
        summary: "Rien n'a été importé. Corrigez le fichier, puis importez-le à nouveau :",
        problems,
      });
    } else if (lines.length === 0) {
      this.importReport.set({ summary: 'Ce fichier ne contient aucune ligne.', problems: [] });
    } else if (all.length > MAX_LINES) {
      this.importReport.set({
        summary: `Rien n'a été importé : ${all.length} lignes au total, ${MAX_LINES} au maximum.`,
        problems: [],
      });
    } else {
      while (all.length < MIN_LINES) {
        all.push(emptyLine());
      }
      this.model.update((model) => ({ ...model, lines: all }));
      this.importReport.set({ summary: `Lignes importées : ${lines.length}.`, problems: [] });
    }
  }

  private async verify(): Promise<undefined> {
    this.failure.set('');
    this.otherErrors.set([]);
    const request = toBulkRequest(this.model());
    const outcome = await firstValueFrom(this.transfers.preview(request)).catch(
      (error: unknown) => ({ error }),
    );
    if ('error' in outcome) {
      this.failure.set(
        accessDenied(outcome.error) ??
          refusalMessage(problemOf(outcome.error)?.code) ??
          PREVIEW_FAILED,
      );
    } else if (outcome.errors.length) {
      this.showErrors(request, outcome.errors);
    } else {
      this.review.set({ request, preview: outcome });
      this.focusTitle();
    }
    return undefined;
  }

  protected edit(): void {
    this.review.set(null);
    this.failure.set('');
    this.focusTitle();
  }

  protected async send(request: BulkTransferRequest): Promise<void> {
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
      // Remplace la page : « Précédent » ne doit pas ramener à un lot déjà envoyé.
      await this.router.navigate(['/bulk-transfers', outcome.id], { replaceUrl: true });
      return;
    }
    const problem = problemOf(outcome.error);
    if (problem?.code === STEP_UP_REQUIRED && problem.bulkTransferId) {
      this.navigation.goTo(stepUpUrl(`/bulk-transfers/${problem.bulkTransferId}`));
      return;
    }
    if (problem?.code === 'INVALID_LINES') {
      // Un compte a été clôturé, par exemple, depuis la vérification.
      this.edit();
      this.showErrors(request, (problem.errors ?? []) as readonly Finding[]);
      return;
    }
    this.keyReused.set(problem?.code === IDEMPOTENCY_KEY_REUSED);
    const refusal = refusalOf(outcome.error);
    this.failure.set(refusal ?? '');
    if (!refusal) {
      this.unknownOutcome.set(true);
    }
  }

  /** Autre virement, donc autre clé. */
  protected startOver(): void {
    this.idempotencyKey = crypto.randomUUID();
    this.keyReused.set(false);
    this.unknownOutcome.set(false);
    this.forgetRefusals();
    this.importReport.set(null);
    this.form().reset(emptyBulk());
    this.accounts.reload();
    this.edit();
  }

  /** Avant chaque vérification : un compte refusé a pu être débloqué, seule la banque le sait. */
  protected forgetRefusals(): void {
    this.refusedIbans.set({ source: '', reasons: new Map() });
  }

  /** Les erreurs d'IBAN vont sur leur ligne ; la page contrôle déjà le reste comme la banque. */
  private showErrors(request: BulkTransferRequest, errors: readonly Finding[]): void {
    const reasons = new Map<string, string>();
    const others: string[] = [];
    for (const error of errors) {
      const place = locate(error);
      const line = place?.property === 'iban' ? request.lines[place.index] : undefined;
      if (line) {
        reasons.set(line.iban, refusalMessage(error.code) ?? error.message);
      } else {
        others.push(describe(error));
      }
    }
    this.refusedIbans.set({ source: request.sourceAccountId, reasons });
    this.otherErrors.set(others);
    this.failure.set(
      this.unknownOutcome()
        ? 'Corrigez les lignes signalées.'
        : "Rien n'a été débité : corrigez les lignes signalées.",
    );
    if (reasons.size) {
      afterNextRender(() => this.focusFirstError(), { injector: this.injector });
    }
  }

  private focusFirstError(): void {
    this.form().errorSummary()[0]?.fieldTree().focusBoundControl();
  }

  /** Le contenu change sans changer de page : sans cela, un lecteur d'écran n'annoncerait rien. */
  private focusTitle(): void {
    afterNextRender(() => this.title()?.nativeElement.focus(), { injector: this.injector });
  }
}
