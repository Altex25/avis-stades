import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  inject,
  input,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { EMPTY, Subject, catchError, exhaustMap, startWith, switchMap } from 'rxjs';
import { Session } from '../account/session';
import { LoadStatus } from './load-status';
import { Review, ReviewApi, ReviewPage } from './review-api';
import { ReviewPhotos } from './review-photos';
import {
  criterionLabel,
  dayText,
  euros,
  instantText,
  isOwnReview,
  ratingText,
  transportLabel,
} from './review-labels';

/**
 * Published reviews of a stadium, from the newest, ten at a time. A review published meanwhile shifts the pages: one
 * that comes back is shown only once.
 */
@Component({
  selector: 'app-stadium-reviews',
  imports: [LoadStatus, ReviewPhotos, RouterLink],
  templateUrl: './stadium-reviews.html',
  host: { class: 'block lg:col-start-1 lg:row-start-2' },
})
export class StadiumReviews {
  readonly stadiumId = input.required<string>();
  readonly slug = input.required<string>();

  private readonly api = inject(ReviewApi);
  private readonly session = inject(Session);
  private readonly injector = inject(Injector);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly requests = new Subject<void>();
  private nextPage = 0;

  /** Reviews shown so far, or null until the first page arrives. */
  protected readonly reviews = signal<Review[] | null>(null);
  protected readonly hasMore = signal(false);
  protected readonly loading = signal(true);
  protected readonly failed = signal(false);
  protected readonly retryable = signal(false);

  protected readonly criterionLabel = criterionLabel;
  protected readonly transportLabel = transportLabel;
  protected readonly ratingText = ratingText;
  protected readonly euros = euros;
  protected readonly dayText = dayText;
  protected readonly instantText = instantText;

  constructor() {
    toObservable(this.stadiumId)
      .pipe(
        switchMap((stadiumId) => {
          this.nextPage = 0;
          this.reviews.set(null);
          this.retryable.set(false);
          return this.requests.pipe(
            startWith(undefined),
            exhaustMap(() => this.load(stadiumId)),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((page) => this.append(page));
  }

  /** Whether to offer to report a review: to everyone but its author, once the session is known. */
  protected reportable(review: Review): boolean {
    return this.session.loaded() && !isOwnReview(review, this.session.user());
  }

  /** Whether this user may delete the review as an administrator: authors delete theirs from « Mes avis ». */
  protected deletable(review: Review): boolean {
    const user = this.session.user();
    return user?.role === 'ADMIN' && !isOwnReview(review, user);
  }

  /** Asks for the next page, or again for the one that failed; ignored while a page is on its way. */
  protected loadNext(): void {
    this.requests.next();
  }

  private load(stadiumId: string) {
    this.loading.set(true);
    this.failed.set(false);
    return this.api.reviews(stadiumId, this.nextPage).pipe(
      catchError(() => {
        this.loading.set(false);
        this.failed.set(true);
        this.retryable.set(true);
        return EMPTY;
      }),
    );
  }

  private append(page: ReviewPage): void {
    const shown = this.reviews();
    const known = new Set(shown?.map((review) => review.id));
    const added = page.reviews.filter((review) => !known.has(review.id));
    const requested = shown !== null || this.retryable();
    this.nextPage++;
    this.loading.set(false);
    this.retryable.set(false);
    this.reviews.set([...(shown ?? []), ...added]);
    this.hasMore.set(page.hasMore);
    if (!requested) {
      return;
    }
    if (shown && added.length > 0) {
      this.focusAfterRender(`#review-${added[0].id}`);
    } else if (!shown || !page.hasMore) {
      this.focusAfterRender('h2');
    }
  }

  private focusAfterRender(selector: string): void {
    afterNextRender(() => this.host.nativeElement.querySelector<HTMLElement>(selector)?.focus(), {
      injector: this.injector,
    });
  }
}
