import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  input,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import {
  EMPTY,
  Subject,
  catchError,
  concat,
  exhaustMap,
  of,
  startWith,
  switchMap,
  timer,
} from 'rxjs';
import { LoadStatus } from './load-status';
import { RecentPublication } from './recent-publication';
import { ReviewApi, StadiumStatistics } from './review-api';
import { costLabel, criterionLabel, euros, ratingText } from './review-labels';

/** Time left to the server to compute the averages again after a publication. */
const COMPUTATION_DELAY = 2000;

/**
 * Averages of a stadium: the ratings first, then the accessibility and the average cost of a trip. Shows nothing when
 * the stadium has no review, and reads them once more when one has just been published. Its host has no box of its own:
 * its blocks take their place in the grid of the page.
 */
@Component({
  selector: 'app-stadium-figures',
  imports: [LoadStatus],
  templateUrl: './stadium-figures.html',
  host: { class: 'contents' },
})
export class StadiumFigures {
  readonly stadiumId = input.required<string>();

  private readonly api = inject(ReviewApi);
  private readonly recent = inject(RecentPublication);
  private readonly injector = inject(Injector);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly attempts = new Subject<void>();

  protected readonly loaded = signal<StadiumStatistics | null>(null);
  protected readonly loading = signal(true);
  protected readonly failed = signal(false);
  protected readonly retryable = signal(false);

  protected readonly statistics = computed(() => {
    const loaded = this.loaded();
    return loaded && loaded.reviewCount > 0 ? loaded : null;
  });
  protected readonly accessibility = computed(() =>
    this.statistics()?.ratings.find((rating) => rating.criterion === 'REDUCED_MOBILITY'),
  );
  protected readonly otherRatings = computed(
    () =>
      this.statistics()?.ratings.filter((rating) => rating.criterion !== 'REDUCED_MOBILITY') ?? [],
  );

  protected readonly criterionLabel = criterionLabel;
  protected readonly costLabel = costLabel;
  protected readonly ratingText = ratingText;
  protected readonly euros = euros;

  constructor() {
    toObservable(this.stadiumId)
      .pipe(
        switchMap((stadiumId) => {
          this.loaded.set(null);
          this.retryable.set(false);
          return this.attempts.pipe(
            startWith(undefined),
            exhaustMap(() => this.load(stadiumId)),
            switchMap((statistics) => concat(of(statistics), this.readAgain(stadiumId))),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((statistics) => {
        this.loading.set(false);
        this.loaded.set(statistics);
        if (this.retryable()) {
          this.retryable.set(false);
          afterNextRender(() => this.focusFirstHeading(), { injector: this.injector });
        }
      });
  }

  protected retry(): void {
    this.attempts.next();
  }

  private load(stadiumId: string) {
    this.loading.set(true);
    this.failed.set(false);
    return this.api.statistics(stadiumId).pipe(
      catchError(() => {
        this.loading.set(false);
        this.failed.set(true);
        this.retryable.set(true);
        return EMPTY;
      }),
    );
  }

  /** Second reading after a publication; if it fails, the first averages stay. */
  private readAgain(stadiumId: string) {
    return this.recent.take(stadiumId)
      ? timer(COMPUTATION_DELAY).pipe(
          switchMap(() => this.api.statistics(stadiumId)),
          catchError(() => EMPTY),
        )
      : EMPTY;
  }

  /** The button that had the focus is gone: goes on to the first block, or to the page heading without any. */
  private focusFirstHeading(): void {
    const heading =
      this.host.nativeElement.querySelector<HTMLElement>('h2') ??
      document.querySelector<HTMLElement>('h1');
    heading?.setAttribute('tabindex', '-1');
    heading?.focus();
  }
}
