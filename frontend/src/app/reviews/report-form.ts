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
import {
  FormField,
  TreeValidationResult,
  form,
  required,
  submit,
  validate,
} from '@angular/forms/signals';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { fieldErrors } from '../account/api-errors';
import { Session } from '../account/session';
import { ShellNotice } from '../shell/shell-notice';
import { StadiumLookup, stadiumHeading } from '../stadiums/stadium-resolver';
import { ErrorSummary } from './error-summary';
import { LoadStatus } from './load-status';
import { ReportReason, Review, ReviewApi } from './review-api';
import {
  REASON_ORDER,
  dayText,
  isOwnReview,
  ratingText,
  reasonLabel,
  remainingText,
} from './review-labels';
import { StepError, visibleError } from './review-steps';

const LONGEST_DETAILS = 1000;

/** Why the review cannot be reported, whatever is typed. */
type Outcome = 'gone' | 'own-review' | 'already-reported';

const OUTCOMES: Record<Outcome, string> = {
  gone: "Cet avis n'est plus publié.",
  'own-review': "C'est votre avis : vous ne pouvez pas le signaler.",
  'already-reported': "Vous avez déjà signalé cet avis. La modération va l'examiner.",
};

/** Why the report was not sent, when it may be sent again. */
type Refusal = 'signed-out' | 'throttled' | 'unavailable';

const REFUSALS: Record<Refusal, string> = {
  'signed-out':
    'Votre session a expiré. Votre saisie est conservée : connectez-vous dans un nouvel onglet, puis réessayez.',
  throttled: 'Vous avez envoyé beaucoup de signalements en peu de temps. Réessayez dans une heure.',
  unavailable:
    "Votre signalement n'a pas pu être envoyé. Votre saisie est conservée : réessayez dans quelques instants.",
};

const MESSAGES: Record<string, string> = {
  'reason:required': 'Choisissez un motif.',
  'details:required': 'Précisez votre motif.',
  'details:too-long': 'Les précisions ne peuvent pas dépasser 1 000 caractères.',
};

function fieldError(name: string, code: string): { kind: string; message: string } {
  return {
    kind: code,
    message: MESSAGES[`${name}:${code}`] ?? 'Cette valeur a été refusée, vérifiez-la et réessayez.',
  };
}

/**
 * Page where a signed-in member reports a review, recalled above the form. A review that can no longer be reported
 * is explained instead of the form; any other refusal keeps the entry.
 */
@Component({
  selector: 'app-report-form',
  imports: [ErrorSummary, FormField, LoadStatus, RouterLink],
  templateUrl: './report-form.html',
})
export class ReportForm implements OnInit {
  readonly lookup = input.required<StadiumLookup>();
  readonly reviewId = input.required<string>();

  private readonly api = inject(ReviewApi);
  private readonly session = inject(Session);
  private readonly notice = inject(ShellNotice);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly headingElement = viewChild<ElementRef<HTMLElement>>('heading');
  private readonly outcomeElement = viewChild<ElementRef<HTMLElement>>('outcomeText');
  private readonly refusedElement = viewChild<ElementRef<HTMLElement>>('refused');
  private readonly errorSummary = viewChild(ErrorSummary);

  protected readonly reasons = REASON_ORDER;
  protected readonly outcomes = OUTCOMES;
  protected readonly refusals = REFUSALS;
  protected readonly reasonLabel = reasonLabel;
  protected readonly ratingText = ratingText;
  protected readonly dayText = dayText;
  protected readonly stadiumHeading = stadiumHeading;

  protected readonly review = signal<Review | null>(null);
  protected readonly loading = signal(true);
  protected readonly failed = signal(false);
  protected readonly retryable = signal(false);
  protected readonly outcome = signal<Outcome | null>(null);
  protected readonly refusal = signal<Refusal | null>(null);
  protected readonly errors = signal<StepError[]>([]);
  private readonly attempted = signal(false);
  private left = false;

  private readonly model = signal<{ reason: ReportReason | ''; details: string }>({
    reason: '',
    details: '',
  });
  protected readonly detailsRequired = computed(() => this.model().reason === 'OTHER');
  protected readonly fields = form(this.model, (path) => {
    required(path.reason, fieldError('reason', 'required'));
    validate(path.details, ({ value }) => {
      const length = value().trim().length;
      if (length > LONGEST_DETAILS) {
        return fieldError('details', 'too-long');
      }
      return length === 0 && this.detailsRequired() ? fieldError('details', 'required') : null;
    });
  });
  protected readonly reasonError = computed(() =>
    visibleError(this.fields.reason, this.attempted()),
  );
  protected readonly detailsError = computed(() =>
    visibleError(this.fields.details, this.attempted()),
  );
  protected readonly detailsCount = computed(() =>
    remainingText(this.model().details, LONGEST_DETAILS),
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.left = true));
  }

  ngOnInit(): void {
    void this.load();
  }

  /** Reads the review; after a failure, the button that had the focus is gone and the heading takes it. */
  protected async load(): Promise<void> {
    const stadium = this.lookup().stadium;
    if (!stadium) {
      return;
    }
    this.loading.set(true);
    this.failed.set(false);
    try {
      const review = await firstValueFrom(this.api.review(stadium.id, this.reviewId()));
      this.review.set(review);
      if (isOwnReview(review, this.session.user())) {
        this.outcome.set('own-review');
      }
    } catch (error) {
      if (!(error instanceof HttpErrorResponse) || ![400, 404].includes(error.status)) {
        this.failed.set(true);
        this.retryable.set(true);
        return;
      }
      this.outcome.set('gone');
    } finally {
      this.loading.set(false);
    }
    if (this.retryable()) {
      this.focusAfterRender(() => this.headingElement()?.nativeElement);
    }
  }

  /**
   * Sends the report, then returns to the stadium. The session is read again first, so that the rest of the page
   * follows whoever signed in from another tab. A user who has left meanwhile stays where they went.
   */
  protected async send(event: Event): Promise<void> {
    event.preventDefault();
    const stadium = this.lookup().stadium;
    if (!stadium || this.fields().submitting()) {
      return;
    }
    this.attempted.set(true);
    let sent = false;
    await submit(this.fields, {
      action: async () => {
        try {
          this.refusal.set(null);
          if (!(await this.session.refresh())) {
            this.refusal.set('unavailable');
            return undefined;
          }
          if (this.session.user() === null) {
            this.refusal.set('signed-out');
            return undefined;
          }
          const { reason, details } = this.model();
          await firstValueFrom(
            this.api.report(this.reviewId(), {
              reason: reason as ReportReason,
              ...(details.trim() && { details: details.trim() }),
            }),
          );
          sent = true;
          return undefined;
        } catch (error) {
          return this.refused(error);
        }
      },
    });
    if (sent) {
      if (!this.left) {
        await this.router.navigate(['/stades', stadium.slug], { replaceUrl: true });
      }
      this.notice.announce(
        'Votre signalement est transmis à la modération. Un e-mail vous le confirme.',
      );
      return;
    }
    if (this.left) {
      return;
    }
    this.errors.set(this.currentErrors());
    if (this.errors().length > 0) {
      this.refusal.set(null);
      this.focusAfterRender(() => this.errorSummary());
    } else {
      this.focusAfterRender(() => (this.outcomeElement() ?? this.refusedElement())?.nativeElement);
    }
  }

  private currentErrors(): StepError[] {
    return [
      { label: 'Motif', target: `reason-${REASON_ORDER[0]}`, message: this.reasonError() },
      { label: 'Précisions', target: 'details', message: this.detailsError() },
    ].filter((error): error is StepError => error.message !== null);
  }

  private async refused(error: unknown): Promise<TreeValidationResult> {
    const errors = fieldErrors(error).flatMap(({ field, code }) =>
      field === 'reason' || field === 'details'
        ? [{ ...fieldError(field, code), fieldTree: this.fields[field] }]
        : [],
    );
    if (errors.length > 0) {
      return errors;
    }
    const { status, code } =
      error instanceof HttpErrorResponse
        ? { status: error.status, code: error.error?.code }
        : { status: 0, code: undefined };
    if (status === 404) {
      this.outcome.set('gone');
    } else if (code === 'own-review' || code === 'already-reported') {
      this.outcome.set(code);
    } else if (status === 429) {
      this.refusal.set('throttled');
    } else {
      if (status === 403) {
        await this.session.refresh();
      }
      this.refusal.set(this.session.user() === null ? 'signed-out' : 'unavailable');
    }
    return undefined;
  }

  private focusAfterRender(target: () => { focus(): void } | undefined): void {
    afterNextRender(() => target()?.focus(), { injector: this.injector });
  }
}
