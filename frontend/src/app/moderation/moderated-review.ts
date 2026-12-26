import {
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  OnInit,
  afterNextRender,
  computed,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { FormField, TreeValidationResult, form, submit, validate } from '@angular/forms/signals';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { fieldErrors } from '../account/api-errors';
import { ErrorSummary } from '../reviews/error-summary';
import { LoadStatus } from '../reviews/load-status';
import { ReportReason } from '../reviews/review-api';
import {
  REASON_ORDER,
  criterionLabel,
  dayText,
  euros,
  instantText,
  ratingText,
  reasonLabel,
  remainingText,
  transportLabel,
} from '../reviews/review-labels';
import { ReviewPhotos } from '../reviews/review-photos';
import { StepError, visibleError } from '../reviews/review-steps';
import { ShellNotice } from '../shell/shell-notice';
import { DecisionEntry } from './decision-entry';
import { DecisionOutcome, ModerationApi, ReviewFile } from './moderation-api';
import { reasonsText } from './moderation-labels';

const LONGEST_STATEMENT = 1000;

const CONFIRMATIONS: Record<DecisionOutcome, string> = {
  KEPT: "L'avis reste en ligne. Les personnes qui l'ont signalé sont prévenues.",
  HIDDEN: "L'avis est masqué. Son auteur et les personnes qui l'ont signalé sont prévenus.",
  RESTORED: "L'avis est de nouveau en ligne. Son auteur est prévenu.",
};

/** Why a decision was not taken, when it may be sent again. */
type Refusal = 'outdated' | 'signed-out' | 'unavailable';

const REFUSALS: Record<Refusal, string> = {
  outdated:
    'La situation a changé pendant votre lecture. Relisez les signalements et les décisions ci-dessous avant de décider.',
  'signed-out':
    'Votre session a expiré. Votre motivation est conservée : connectez-vous dans un nouvel onglet, puis réessayez.',
  unavailable:
    "Votre décision n'a pas pu être enregistrée. Votre motivation est conservée : réessayez dans quelques instants.",
};

const MESSAGES: Record<string, string> = {
  'ground:required': 'Choisissez un motif.',
  'statement:required': 'Expliquez votre décision.',
  'statement:too-long': 'La motivation ne peut pas dépasser 1 000 caractères.',
};

function fieldError(name: string, code: string): { kind: string; message: string } {
  return {
    kind: code,
    message: MESSAGES[`${name}:${code}`] ?? 'Cette valeur a été refusée, vérifiez-la et réessayez.',
  };
}

/**
 * Page where a moderator reads a reported review and decides. The number of reports and the latest decision shown go
 * with the new one, so that the server refuses it if something has changed: the page is then read again, and the statement stays. The
 * session is not read again after a refusal, because the space around this page would close and lose the statement.
 */
@Component({
  selector: 'app-moderated-review',
  imports: [DecisionEntry, ErrorSummary, FormField, LoadStatus, ReviewPhotos, RouterLink],
  templateUrl: './moderated-review.html',
})
export class ModeratedReview implements OnInit {
  readonly reviewId = input.required<string>();

  private readonly api = inject(ModerationApi);
  private readonly notice = inject(ShellNotice);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly titleElement = viewChild<ElementRef<HTMLElement>>('reviewTitle');
  private readonly goneElement = viewChild<ElementRef<HTMLElement>>('goneText');
  private readonly refusedElement = viewChild<ElementRef<HTMLElement>>('refused');
  private readonly errorSummary = viewChild(ErrorSummary);
  private left = false;

  protected readonly grounds = REASON_ORDER;
  protected readonly refusals = REFUSALS;
  protected readonly reasonLabel = reasonLabel;
  protected readonly reasonsText = reasonsText;
  protected readonly criterionLabel = criterionLabel;
  protected readonly transportLabel = transportLabel;
  protected readonly ratingText = ratingText;
  protected readonly dayText = dayText;
  protected readonly instantText = instantText;
  protected readonly euros = euros;

  protected readonly file = signal<ReviewFile | null>(null);
  protected readonly loading = signal(true);
  protected readonly failed = signal(false);
  protected readonly retryable = signal(false);
  protected readonly gone = signal(false);
  protected readonly refusal = signal<Refusal | null>(null);
  protected readonly errors = signal<StepError[]>([]);

  /** Decision being attempted: it tells what is mandatory. */
  private readonly attempt = signal<DecisionOutcome | null>(null);
  private readonly model = signal<{ ground: ReportReason | ''; statement: string }>({
    ground: '',
    statement: '',
  });
  protected readonly fields = form(this.model, (path) => {
    validate(path.ground, ({ value }) =>
      this.attempt() === 'HIDDEN' && value() === '' ? fieldError('ground', 'required') : null,
    );
    validate(path.statement, ({ value }) => {
      const length = value().trim().length;
      if (length > LONGEST_STATEMENT) {
        return fieldError('statement', 'too-long');
      }
      return length === 0 && (this.attempt() === 'HIDDEN' || this.attempt() === 'RESTORED')
        ? fieldError('statement', 'required')
        : null;
    });
  });
  protected readonly groundError = computed(() =>
    visibleError(this.fields.ground, this.attempt() !== null),
  );
  protected readonly statementError = computed(() =>
    visibleError(this.fields.statement, this.attempt() !== null),
  );
  protected readonly statementCount = computed(() =>
    remainingText(this.model().statement, LONGEST_STATEMENT),
  );
  protected readonly hiddenSince = computed(() => {
    const file = this.file();
    const decision = file?.decisions.find(({ outcome }) => outcome === 'HIDDEN');
    return file?.review.hidden && decision ? instantText(decision.decidedAt) : null;
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.left = true));
  }

  ngOnInit(): void {
    void this.load();
  }

  /** Reads the review; after a failure, the button that had the focus is gone and the title takes it. */
  protected async load(): Promise<void> {
    this.loading.set(true);
    this.failed.set(false);
    if ((await this.read()) && this.retryable()) {
      this.retryable.set(false);
      this.focusAfterRender(() => this.titleElement()?.nativeElement);
    }
    this.loading.set(false);
  }

  /**
   * Sends a decision, then returns to the queue. A moderator who has left meanwhile stays where they went.
   */
  protected async decide(outcome: DecisionOutcome): Promise<void> {
    const file = this.file();
    if (!file || this.fields().submitting()) {
      return;
    }
    this.attempt.set(outcome);
    this.refusal.set(null);
    let decided = false;
    await submit(this.fields, {
      action: async () => {
        const { ground, statement } = this.model();
        try {
          await firstValueFrom(
            this.api.decide(file.review.id, {
              outcome,
              ...(outcome === 'HIDDEN' && ground && { ground }),
              ...(statement.trim() && { statement: statement.trim() }),
              pendingReports: file.pendingReports,
              lastDecision: file.decisions[0]?.id ?? null,
            }),
          );
          decided = true;
          return undefined;
        } catch (error) {
          return this.refused(error);
        }
      },
    });
    if (decided) {
      if (!this.left) {
        await this.router.navigate(['/moderation'], { replaceUrl: true });
      }
      this.notice.announce(CONFIRMATIONS[outcome]);
      return;
    }
    if (this.left) {
      return;
    }
    this.errors.set(this.currentErrors());
    this.focusAfterRender(() =>
      this.errors().length > 0
        ? this.errorSummary()
        : (this.goneElement() ?? this.refusedElement())?.nativeElement,
    );
  }

  private async read(): Promise<boolean> {
    try {
      const file = await firstValueFrom(this.api.review(this.reviewId()));
      this.file.set(file);
      if (this.model().ground === '' && file.reasons.length > 0) {
        this.fields.ground().value.set(file.reasons[0].reason);
      }
      return true;
    } catch (error) {
      if (error instanceof HttpErrorResponse && [400, 404].includes(error.status)) {
        this.gone.set(true);
      } else {
        this.failed.set(true);
        this.retryable.set(true);
      }
      return false;
    }
  }

  private currentErrors(): StepError[] {
    return [
      { label: 'Motif', target: 'ground', message: this.groundError() },
      { label: 'Motivation', target: 'statement', message: this.statementError() },
    ].filter((error): error is StepError => error.message !== null);
  }

  private async refused(error: unknown): Promise<TreeValidationResult> {
    const errors = fieldErrors(error).flatMap(({ field, code }) =>
      field === 'ground' || field === 'statement'
        ? [{ ...fieldError(field, code), fieldTree: this.fields[field] }]
        : [],
    );
    if (errors.length > 0) {
      return errors;
    }
    const status = error instanceof HttpErrorResponse ? error.status : 0;
    if (status === 404) {
      this.gone.set(true);
    } else if (status === 409) {
      this.attempt.set(null);
      this.refusal.set((await this.read()) ? 'outdated' : 'unavailable');
    } else {
      this.refusal.set(status === 401 || status === 403 ? 'signed-out' : 'unavailable');
    }
    return undefined;
  }

  private focusAfterRender(target: () => { focus(): void } | undefined): void {
    afterNextRender(() => target()?.focus(), { injector: this.injector });
  }
}
