import {
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { Location } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { TreeValidationResult, submit } from '@angular/forms/signals';
import { Title } from '@angular/platform-browser';
import { ActivatedRoute, NavigationEnd, Router, RouterLink } from '@angular/router';
import { filter, firstValueFrom } from 'rxjs';
import { fieldErrors } from '../account/api-errors';
import { Session } from '../account/session';
import { ShellNotice } from '../shell/shell-notice';
import { StadiumLookup, stadiumHeading } from '../stadiums/stadium-resolver';
import { CommentStep } from './comment-step';
import { CostsStep } from './costs-step';
import { ErrorSummary } from './error-summary';
import { ConfirmDialog } from '../shell/confirm-dialog';
import { Leavable } from '../shell/leave-guard';
import { PhotoFiles } from './photo-files';
import { RatingsStep } from './ratings-step';
import { RecentPublication } from './recent-publication';
import { ReviewApi } from './review-api';
import {
  emptyDraft,
  fieldError,
  overallRating,
  reviewFields,
  toSubmission,
  totalCost,
} from './review-draft';
import { dayText, euros, ratingText } from './review-labels';
import { STEPS, Step, StepError, errorsOf, fieldsOf } from './review-steps';
import { SummaryStep } from './summary-step';
import { VisitStep } from './visit-step';

/** Why a review was not published, when no field is to blame. */
type Refusal = 'signed-out' | 'other-account' | 'throttled' | 'photos' | 'unavailable';

const REFUSALS: Record<Exclude<Refusal, 'other-account'>, string> = {
  'signed-out':
    'Votre session a expiré. Votre saisie est conservée : connectez-vous dans un nouvel onglet, puis réessayez.',
  throttled: "Vous avez publié beaucoup d'avis en peu de temps. Réessayez dans une heure.",
  photos:
    "Vos photos n'ont pas pu être envoyées, votre avis n'est donc pas publié. Votre saisie est conservée : réessayez dans quelques instants, ou retirez les photos.",
  unavailable:
    "Votre avis n'a pas pu être envoyé. Votre saisie est conservée : réessayez dans quelques instants.",
};

/**
 * Page where a signed-in member reviews a stadium, in five steps. The step is part of the address, so that the back
 * button of the browser returns to the previous one; what is typed stays here until the page is left. A step opens
 * only when the ones before it are valid: otherwise the first one to correct is shown instead. The review keeps the
 * same identifier from one attempt to the next, so that it is never published twice.
 */
@Component({
  selector: 'app-review-form',
  imports: [
    CommentStep,
    CostsStep,
    ErrorSummary,
    ConfirmDialog,
    RatingsStep,
    RouterLink,
    SummaryStep,
    VisitStep,
  ],
  templateUrl: './review-form.html',
  host: { '(window:beforeunload)': 'warnBeforeClosing($event)' },
})
export class ReviewForm implements Leavable {
  readonly lookup = input.required<StadiumLookup>();
  /** Step asked for by the address. */
  readonly etape = input<string>();

  private readonly api = inject(ReviewApi);
  private readonly recent = inject(RecentPublication);
  private readonly notice = inject(ShellNotice);
  private readonly session = inject(Session);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly location = inject(Location);
  private readonly title = inject(Title);
  private readonly injector = inject(Injector);
  private readonly headingElement = viewChild<ElementRef<HTMLElement>>('heading');
  private readonly errorSummary = viewChild(ErrorSummary);
  private readonly refusedElement = viewChild<ElementRef<HTMLElement>>('refused');
  private readonly leaveDialog = viewChild(ConfirmDialog);

  private readonly id = crypto.randomUUID();
  private readonly initialDepth = this.depth();
  private readonly published = signal(false);
  private refusedByServer = false;

  protected readonly steps = STEPS;
  protected readonly stadiumHeading = stadiumHeading;
  protected readonly draft = signal(emptyDraft());
  protected readonly fields = reviewFields(this.draft);
  protected readonly files = new PhotoFiles();

  /** Steps that the author has tried to leave: all their errors are shown. */
  protected readonly attempted = signal<ReadonlySet<Step>>(new Set());
  protected readonly errors = signal<StepError[]>([]);
  protected readonly refusal = signal<Refusal | null>(null);
  private readonly returning = signal(false);

  protected readonly step = computed<Step>(() => {
    if (this.published()) {
      return 'relecture';
    }
    const asked = Math.max(
      STEPS.findIndex((step) => step.id === this.etape()),
      0,
    );
    const toCorrect = STEPS.findIndex((step) => errorsOf(step.id, this.fields).length > 0);
    return STEPS[toCorrect === -1 ? asked : Math.min(asked, toCorrect)].id;
  });
  protected readonly position = computed(
    () => STEPS.findIndex((step) => step.id === this.step()) + 1,
  );
  protected readonly description = computed(() => STEPS[this.position() - 1]);
  protected readonly next = computed(() => STEPS[this.position()]);

  /** Name that will sign the review; it stays on screen if the session ends meanwhile. */
  protected readonly pseudo = linkedSignal<string | undefined, string>({
    source: () => this.session.user()?.pseudo,
    computation: (current, previous) => current ?? previous?.value ?? '',
  });
  protected readonly visitDay = computed(() => {
    const visit = this.fields.visitedOn();
    return visit.value() && visit.valid() ? dayText(visit.value()) : null;
  });
  protected readonly previewCost = computed(() => {
    const total = totalCost(this.draft());
    return total === null ? '–' : euros(total);
  });
  protected readonly previewRating = computed(() => {
    const rating = overallRating(this.draft());
    return rating === null ? '–' : ratingText(rating);
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => this.files.close());
    let shown: Step | null = null;
    effect(() => {
      const step = this.step();
      const asked = this.etape();
      if (!this.lookup().stadium) {
        this.title.setTitle(`${stadiumHeading(this.lookup())} · Avis Stades`);
        return;
      }
      untracked(() => {
        const { name } = this.description();
        this.title.setTitle(
          `Étape ${this.position()} sur 5 : ${name} · Donner mon avis · Avis Stades`,
        );
        if (asked !== undefined && asked !== step && !this.published()) {
          void this.show(step, true);
        }
        if (shown !== null && shown !== step) {
          this.refusal.set(null);
          this.errors.set(this.refusedByServer ? errorsOf(step, this.fields) : []);
          this.focusAfterRender(
            this.refusedByServer
              ? () => this.errorSummary()
              : () => this.headingElement()?.nativeElement,
          );
          this.refusedByServer = false;
        }
        if (step === 'relecture') {
          this.returning.set(false);
        }
        shown = step;
      });
    });
  }

  /** Leaves the current step if it has no error; otherwise lists them and moves the focus to the list. */
  protected async proceed(event: Event): Promise<void> {
    event.preventDefault();
    if (this.photosAreBeingPrepared()) {
      return;
    }
    const step = this.step();
    this.attempted.update((steps) => new Set([...steps, step]));
    const errors = errorsOf(step, this.fields);
    this.errors.set(errors);
    if (errors.length > 0) {
      this.focusAfterRender(() => this.errorSummary());
      return;
    }
    const next = this.next();
    if (next) {
      await this.show(this.returning() ? 'relecture' : next.id);
    } else {
      await this.publish();
    }
  }

  protected refusalText(reason: Refusal): string {
    return reason === 'other-account'
      ? `Vous êtes maintenant connecté sous le pseudo ${this.pseudo()} : votre avis sera signé de ce pseudo. Pour publier quand même, réessayez.`
      : REFUSALS[reason];
  }

  /** Whether the page can be left: without question if nothing would be lost, otherwise as the author answers. */
  canLeave(): boolean | Promise<boolean> {
    return !this.hasEntryToLose() || (this.leaveDialog()?.ask() ?? true);
  }

  protected warnBeforeClosing(event: Event): void {
    if (this.hasEntryToLose()) {
      event.preventDefault();
    }
  }

  protected goBack(): void {
    if (this.photosAreBeingPrepared()) {
      return;
    }
    void this.show(STEPS[this.position() - 2].id);
  }

  /** Opens a step from the summary; going on returns straight to it. */
  protected edit(step: Step): void {
    this.returning.set(true);
    void this.show(step);
  }

  protected quit(slug: string): void {
    void this.router.navigate(['/stades', slug]);
  }

  private photosAreBeingPrepared(): boolean {
    if (this.files.preparing()) {
      this.files.progress.set('Préparation des photos en cours, patientez.');
    }
    return this.files.preparing();
  }

  private hasEntryToLose(): boolean {
    return !this.published() && JSON.stringify(this.draft()) !== JSON.stringify(emptyDraft());
  }

  /** Publishes the review, then returns to the stadium; a refusal keeps the entry and is explained here. */
  private async publish(): Promise<void> {
    const stadium = this.lookup().stadium;
    if (!stadium || this.fields().submitting()) {
      return;
    }
    let created = false;
    await submit(this.fields, {
      action: async () => {
        try {
          const obstacle = await this.obstacle();
          this.refusal.set(obstacle);
          if (obstacle) {
            return undefined;
          }
          const review = toSubmission(this.id, this.draft());
          const photos = this.draft().photos.flatMap(({ id }) => this.files.get(id)?.photo ?? []);
          ({ created } = await firstValueFrom(this.api.publish(stadium.id, review, photos)));
          this.published.set(true);
          return undefined;
        } catch (error) {
          return this.refused(error);
        }
      },
    });
    if (this.published()) {
      this.recent.record(stadium.id);
      await this.returnToStadium(stadium.slug);
      this.notice.announce(created ? 'Votre avis est publié.' : 'Votre avis était déjà publié.');
    } else if (this.refusal()) {
      this.focusAfterRender(() => this.refusedElement()?.nativeElement);
    }
  }

  /**
   * What prevents the review from being signed as the page says. The session is read again each time, because it may
   * have ended, or changed hands in another tab, and a published review cannot be corrected.
   */
  private async obstacle(): Promise<Refusal | null> {
    const signature = this.pseudo();
    if (!(await this.session.refresh())) {
      return 'unavailable';
    }
    if (this.session.user() === null) {
      return 'signed-out';
    }
    return this.pseudo() === signature ? null : 'other-account';
  }

  /**
   * Leaves for the stadium, first going back over the steps added to the history: the back button then leads to the
   * page before the form, not to an empty one.
   */
  private async returnToStadium(slug: string): Promise<void> {
    const steps = this.depth() - this.initialDepth;
    if (steps > 0) {
      const arrival = firstValueFrom(
        this.router.events.pipe(filter((event) => event instanceof NavigationEnd)),
      );
      this.location.historyGo(-steps);
      await arrival;
    }
    await this.router.navigate(['/stades', slug], { replaceUrl: true });
  }

  /** Number of steps added to the history so far, kept in each of its entries. */
  private depth(): number {
    return (this.location.getState() as { reviewDepth?: number } | null)?.reviewDepth ?? 0;
  }

  /**
   * Attaches the errors of the server to their fields, which brings back the first step to correct, or tells why the
   * review could not be published.
   */
  private async refused(error: unknown): Promise<TreeValidationResult> {
    const known = STEPS.flatMap(({ id }) =>
      fieldsOf(id, this.fields).map((field) => ({ ...field, step: id })),
    );
    const errors = fieldErrors(error).flatMap(({ field: name, code }) =>
      known
        .filter((field) => field.name === name)
        .map(({ step, state }) => ({ step, ...fieldError(name, code), fieldTree: state })),
    );
    if (errors.length > 0) {
      this.refusedByServer = true;
      this.returning.set(true);
      this.attempted.update((steps) => new Set([...steps, ...errors.map(({ step }) => step)]));
      return errors.map(({ kind, message, fieldTree }) => ({ kind, message, fieldTree }));
    }
    const status = error instanceof HttpErrorResponse ? error.status : 0;
    if (status === 403) {
      await this.session.refresh();
    }
    if (status === 429) {
      this.refusal.set('throttled');
    } else if (error instanceof HttpErrorResponse && error.error?.code === 'photos-unavailable') {
      this.refusal.set('photos');
    } else {
      this.refusal.set(this.session.user() === null ? 'signed-out' : 'unavailable');
    }
    return undefined;
  }

  private show(step: Step, replaceUrl = false): Promise<boolean> {
    return this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { etape: step },
      replaceUrl,
      state: { reviewDepth: this.depth() + (replaceUrl ? 0 : 1) },
    });
  }

  private focusAfterRender(target: () => { focus(): void } | undefined): void {
    afterNextRender(() => target()?.focus(), { injector: this.injector });
  }
}
