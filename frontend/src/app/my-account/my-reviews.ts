import {
  Component,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { from, map, tap } from 'rxjs';
import { Session } from '../account/session';
import { PagedList } from '../moderation/paged-list';
import { LoadStatus } from '../reviews/load-status';
import {
  criterionLabel,
  dayText,
  euros,
  instantText,
  ratingText,
  reasonLabel,
  transportLabel,
} from '../reviews/review-labels';
import { ReviewPhotos } from '../reviews/review-photos';
import { ConfirmDialog } from '../shell/confirm-dialog';
import { MyAccountApi, MyReview } from './my-account-api';

/** Time left to a screen reader to read where the focus went, before the message that would be cut off. */
const ANNOUNCEMENT_DELAY = 100;

/**
 * Page « Mes avis »: every review of the signed-in user, with the reason when the moderation hid it, and the way to
 * delete one. A visitor is invited to sign in, without any request.
 */
@Component({
  selector: 'app-my-reviews',
  imports: [ConfirmDialog, LoadStatus, ReviewPhotos, RouterLink],
  templateUrl: './my-reviews.html',
})
export class MyReviews {
  private readonly api = inject(MyAccountApi);
  private readonly session = inject(Session);
  private readonly injector = inject(Injector);
  private readonly dialog = viewChild(ConfirmDialog);
  private readonly pseudo = computed(() => this.session.user()?.pseudo);

  protected readonly visitor = computed(() => this.session.loaded() && !this.session.user());
  protected readonly list = signal<PagedList<MyReview> | null>(null);
  protected readonly total = signal(0);
  /** Review that the user is asked about, or that is being deleted. */
  protected readonly chosen = signal<MyReview | null>(null);
  /** Whether a deletion is being confirmed or sent: nothing else changes the list meanwhile. */
  protected readonly busy = signal(false);
  protected readonly question = computed(() => {
    const review = this.chosen();
    return review
      ? `Supprimer votre avis sur ${review.stadium.name}, visite du ${dayText(review.visitedOn)} ?`
      : 'Supprimer votre avis ?';
  });
  protected readonly status = signal('');
  /** Why the user has to sign in again, when the session ended during an action. */
  protected readonly expired = signal('');
  /** Identifier of the review that could not be deleted. */
  protected readonly failed = signal<string | null>(null);

  protected readonly criterionLabel = criterionLabel;
  protected readonly transportLabel = transportLabel;
  protected readonly reasonLabel = reasonLabel;
  protected readonly ratingText = ratingText;
  protected readonly dayText = dayText;
  protected readonly instantText = instantText;
  protected readonly euros = euros;

  constructor() {
    effect(() => {
      const list = this.pseudo() ? this.listOfReviews() : null;
      untracked(() => {
        this.list.set(list);
        if (list) {
          this.expired.set('');
        }
        void list?.next();
      });
    });
  }

  protected async more(list: PagedList<MyReview>): Promise<void> {
    if (!this.busy() && (await this.isSameAccount('Votre session a expiré.'))) {
      await list.next();
    }
  }

  protected async remove(review: MyReview): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.chosen.set(review);
    await new Promise<void>((resolve) =>
      afterNextRender(() => resolve(), { injector: this.injector }),
    );
    if (await this.dialog()?.ask()) {
      await this.delete(review);
    }
    this.busy.set(false);
  }

  /** Deletes a review; one that no longer exists counts as deleted, since the answer to a first attempt may be lost. */
  private async delete(review: MyReview): Promise<void> {
    const list = this.list();
    const lost = "Votre session a expiré, votre avis n'a pas été supprimé.";
    this.failed.set(null);
    this.status.set('Suppression en cours…');
    if (!list || !(await this.isSameAccount(lost))) {
      return;
    }
    try {
      await this.api.deleteReview(review.id);
    } catch (error) {
      if (!(error instanceof HttpErrorResponse) || error.status !== 404) {
        this.status.set('');
        if (this.pseudo()) {
          this.failed.set(review.id);
        } else {
          this.inviteToSignIn(lost);
        }
        return;
      }
    }
    this.status.set('');
    this.total.update((total) => total - 1);
    const next = list.remove(review.id);
    if (next === null && list.hasMore()) {
      this.focusOn('my-reviews-more');
      await list.next();
    } else {
      this.focus(next);
    }
    setTimeout(
      () => this.status.set(`Votre avis sur ${review.stadium.name} est supprimé.`),
      ANNOUNCEMENT_DELAY,
    );
  }

  /**
   * Reads the session again before an action: someone else may have signed in from another tab, and an unknown review
   * must not be taken for a deleted one. If the session cannot be read, the action itself will fail.
   */
  private async isSameAccount(lost: string): Promise<boolean> {
    const before = this.pseudo();
    const read = await this.session.refresh();
    const now = this.pseudo();
    if (!read || now === before) {
      return true;
    }
    if (now) {
      this.status.set(`Vous êtes maintenant connecté sous le pseudo ${now}.`);
      this.focusOn('my-reviews-title');
    } else {
      this.inviteToSignIn(lost);
    }
    return false;
  }

  private inviteToSignIn(lost: string): void {
    this.expired.set(lost);
    this.focusOn('my-reviews-visitor');
  }

  private listOfReviews(): PagedList<MyReview> {
    const list: PagedList<MyReview> = new PagedList(
      () =>
        from(this.api.reviews(untracked(list.items)?.length ?? 0)).pipe(
          tap(({ total }) => this.total.set(total)),
          map(({ hasMore, reviews }) => ({ hasMore, items: reviews })),
        ),
      (review) => this.focus(review),
    );
    return list;
  }

  private focus(review: MyReview | null): void {
    this.focusOn(review ? `my-review-${review.id}` : 'my-reviews-empty');
  }

  private focusOn(id: string): void {
    afterNextRender(() => document.getElementById(id)?.focus(), { injector: this.injector });
  }
}
