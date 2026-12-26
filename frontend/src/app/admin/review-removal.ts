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
import { Router, RouterLink } from '@angular/router';
import { fieldErrors, generalErrorMessage } from '../account/api-errors';
import { ReviewContent } from '../moderation/review-content';
import { ErrorSummary } from '../reviews/error-summary';
import { ReportReason } from '../reviews/review-api';
import { REASON_ORDER, dayText, reasonLabel, remainingText } from '../reviews/review-labels';
import { ConfirmDialog } from '../shell/confirm-dialog';
import { Leavable } from '../shell/leave-guard';
import { ShellNotice } from '../shell/shell-notice';
import { AdminApi, AdminReview, problemCode, refusalText } from './admin-api';

type Field = 'ground' | 'statement';

const FIELDS: { field: Field; label: string; target: string }[] = [
  { field: 'ground', label: 'Motif', target: 'removal-ground' },
  { field: 'statement', label: 'Explication', target: 'removal-statement' },
];
const LONGEST_STATEMENT = 1000;
const MESSAGES: Record<string, string> = {
  'ground:required': 'Choisissez un motif.',
  'statement:required': 'Expliquez votre décision.',
  'statement:too-long': "L'explication ne peut pas dépasser 1 000 caractères.",
};

function messageOf(field: string, code: string): string {
  return MESSAGES[`${field}:${code}`] ?? 'Cette valeur a été refusée, vérifiez-la et réessayez.';
}

/**
 * Deletes any review for good, with the reasons sent to its author. What was typed is kept as long as the deletion is
 * not done.
 */
@Component({
  selector: 'app-review-removal',
  imports: [ConfirmDialog, ErrorSummary, ReviewContent, RouterLink],
  templateUrl: './review-removal.html',
  host: { '(window:beforeunload)': 'warnBeforeClosing($event)' },
})
export class ReviewRemoval implements OnInit, Leavable {
  readonly reviewId = input.required<string>();

  private readonly api = inject(AdminApi);
  private readonly router = inject(Router);
  private readonly notice = inject(ShellNotice);
  private readonly injector = inject(Injector);
  private readonly summary = viewChild(ErrorSummary);
  private readonly alertElement = viewChild<ElementRef<HTMLElement>>('alert');
  private readonly deletion = viewChild<ConfirmDialog>('deletion');
  private readonly leaving = viewChild<ConfirmDialog>('leaving');
  private left = false;

  protected readonly grounds = REASON_ORDER;
  protected readonly reasonLabel = reasonLabel;

  protected readonly shown = signal<AdminReview | null>(null);
  protected readonly loadError = signal<string | null>(null);
  protected readonly gone = signal(false);
  protected readonly ground = signal<ReportReason | ''>('');
  protected readonly statement = signal('');
  protected readonly deleting = signal(false);
  protected readonly refusal = signal<string | null>(null);
  protected readonly summarized = signal(false);
  private readonly attempted = signal(false);
  private readonly serverErrors = signal<Partial<Record<Field, string>>>({});

  protected readonly subject = computed(() => {
    const shown = this.shown();
    const author = shown?.review.author;
    return `${author ? `de ${author}` : "d'un compte supprimé"} sur ${shown?.stadium.name}`;
  });
  protected readonly question = computed(() => {
    const shown = this.shown();
    return shown
      ? `Supprimer l'avis ${this.subject()}, visite du ${dayText(shown.review.visitedOn)} ?`
      : "Supprimer l'avis ?";
  });
  protected readonly statementCount = computed(() =>
    remainingText(this.statement(), LONGEST_STATEMENT),
  );
  protected readonly errors = computed<Partial<Record<Field, string>>>(() => ({
    ...(this.attempted() ? this.check() : {}),
    ...this.serverErrors(),
  }));
  protected readonly listed = computed(() =>
    FIELDS.flatMap(({ field, label, target }) => {
      const message = this.errors()[field];
      return message ? [{ label, target, message }] : [];
    }),
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.left = true));
  }

  ngOnInit(): void {
    void this.load();
  }

  /** Nobody leaves while a deletion is on its way: it can no longer be stopped, and its outcome has to be told. */
  canLeave(): boolean | Promise<boolean> {
    if (this.deleting()) {
      return false;
    }
    return this.unsaved() ? (this.leaving()?.ask() ?? true) : true;
  }

  protected warnBeforeClosing(event: BeforeUnloadEvent): void {
    if (this.unsaved()) {
      event.preventDefault();
    }
  }

  protected editGround(event: Event): void {
    this.ground.set((event.target as HTMLSelectElement).value as ReportReason | '');
    this.serverErrors.update(({ ground: _, ...others }) => others);
  }

  protected editStatement(event: Event): void {
    this.statement.set((event.target as HTMLTextAreaElement).value);
    this.serverErrors.update(({ statement: _, ...others }) => others);
  }

  protected async submit(event: Event, stadium: AdminReview['stadium']): Promise<void> {
    event.preventDefault();
    if (this.deleting()) {
      return;
    }
    this.refusal.set(null);
    this.attempted.set(true);
    const ground = this.ground();
    if (!ground || this.listed().length > 0) {
      this.showErrors();
      return;
    }
    if (!(await this.deletion()?.ask())) {
      return;
    }
    this.deleting.set(true);
    try {
      await this.api.deleteReview(this.reviewId(), {
        ground,
        statement: this.statement().trim(),
      });
      this.forgetEntry();
      this.deleting.set(false);
      if (!this.left) {
        await this.router.navigate(['/stades', stadium.slug], { replaceUrl: true });
      }
      this.notice.announce("L'avis est supprimé. Son auteur est prévenu.");
    } catch (error) {
      this.refuse(error);
    } finally {
      this.deleting.set(false);
    }
  }

  private refuse(error: unknown): void {
    if (this.left) {
      return;
    }
    const errors = fieldErrors(error);
    if (errors.length > 0) {
      this.serverErrors.set(
        Object.fromEntries(errors.map(({ field, code }) => [field, messageOf(field, code)])),
      );
      this.showErrors();
      return;
    }
    if (error instanceof HttpErrorResponse && error.status === 404) {
      this.forgetEntry();
      this.gone.set(true);
    } else if (problemCode(error) === 'own-review') {
      this.forgetEntry();
      this.shown.update((shown) => shown && { ...shown, own: true });
      return;
    } else {
      this.refusal.set(
        refusalText(
          error,
          "L'avis n'a pas pu être supprimé. Votre saisie est conservée : réessayez dans quelques instants.",
        ),
      );
    }
    this.focusAfterRender(() => this.alertElement()?.nativeElement);
  }

  private check(): Partial<Record<Field, string>> {
    const length = this.statement().trim().length;
    return {
      ...(this.ground() ? {} : { ground: messageOf('ground', 'required') }),
      ...(length === 0 ? { statement: messageOf('statement', 'required') } : {}),
      ...(length > LONGEST_STATEMENT ? { statement: messageOf('statement', 'too-long') } : {}),
    };
  }

  private unsaved(): boolean {
    return this.ground() !== '' || this.statement().trim() !== '';
  }

  private forgetEntry(): void {
    this.ground.set('');
    this.statement.set('');
    this.attempted.set(false);
  }

  private showErrors(): void {
    this.summarized.set(true);
    this.focusAfterRender(() => this.summary());
  }

  private focusAfterRender(target: () => { focus(): void } | undefined): void {
    afterNextRender(() => target()?.focus(), { injector: this.injector });
  }

  private async load(): Promise<void> {
    try {
      this.shown.set(await this.api.review(this.reviewId()));
    } catch (error) {
      if (error instanceof HttpErrorResponse && [400, 404].includes(error.status)) {
        this.gone.set(true);
      } else {
        this.loadError.set(generalErrorMessage(error));
      }
    }
  }
}
