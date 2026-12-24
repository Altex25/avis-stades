import { Component, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import {
  Observable,
  Subject,
  catchError,
  debounceTime,
  defer,
  distinctUntilChanged,
  filter,
  map,
  of,
  startWith,
  switchMap,
} from 'rxjs';
import { StadiumApi, StadiumSummary } from '../stadiums/stadium-api';

const MIN_LENGTH = 2;
const MAX_LENGTH = 100;
const TYPING_PAUSE = 250;

interface Results {
  query: string;
  stadiums: StadiumSummary[] | null;
}

/**
 * Search really sent for a typed text: trimmed, cut to the length the API accepts without splitting a character in
 * two, empty when too short.
 */
function toQuery(typed: string): string {
  const query = typed
    .trim()
    .slice(0, MAX_LENGTH)
    .replace(/[\uD800-\uDBFF]$/, '');
  return query.length < MIN_LENGTH ? '' : query;
}

/**
 * Home page: finds a stadium by its name, city, country or club. The `q` parameter of the address holds the search,
 * so that it survives a visit to a stadium page and can be shared; typing updates it after a short pause, unless a
 * stadium page is already opening.
 */
@Component({
  selector: 'app-home',
  imports: [RouterLink],
  templateUrl: './home.html',
})
export class Home {
  private readonly api = inject(StadiumApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly keystrokes = new Subject<string>();
  private readonly retries = new Subject<void>();
  private readonly searchField = viewChild.required<ElementRef<HTMLInputElement>>('searchField');

  protected readonly maxLength = MAX_LENGTH;
  protected readonly typed = signal('');
  protected readonly results = signal<Results | null>(null);
  protected readonly failed = computed(() => this.results()?.stadiums === null);
  protected readonly stadiums = computed(() => this.results()?.stadiums ?? []);

  /** Sentence announced to screen readers: progress of the first load, number of results or failure. */
  protected readonly status = computed(() => {
    const results = this.results();
    if (!results) {
      return 'Chargement des stades…';
    }
    if (!results.stadiums) {
      return "Les stades n'ont pas pu être chargés. Réessayez dans quelques instants.";
    }
    const count = results.stadiums.length;
    if (!results.query) {
      if (count === 0) {
        return "Aucun stade n'est encore référencé.";
      }
      return count === 1 ? '1 stade référencé.' : `${count} stades référencés.`;
    }
    if (count === 0) {
      return `Aucun stade ne correspond à « ${results.query} ». Vérifiez l'orthographe. Le stade n'est peut-être pas encore référencé.`;
    }
    return count === 1
      ? `1 stade trouvé pour « ${results.query} ».`
      : `${count} stades trouvés pour « ${results.query} ».`;
  });

  constructor() {
    this.keystrokes
      .pipe(
        debounceTime(TYPING_PAUSE),
        filter(() => !this.router.currentNavigation()),
        map(toQuery),
        takeUntilDestroyed(),
      )
      .subscribe((query) => {
        void this.router.navigate([], {
          relativeTo: this.route,
          queryParams: { q: query || null },
          replaceUrl: true,
          scroll: 'manual',
        });
      });
    this.route.queryParamMap
      .pipe(
        map((parameters) => toQuery(parameters.get('q') ?? '')),
        distinctUntilChanged(),
        switchMap((query) => {
          if (toQuery(this.typed()) !== query) {
            this.typed.set(query);
          }
          return this.retries.pipe(
            startWith(undefined),
            switchMap(() => this.search(query)),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((results) => this.results.set(results));
  }

  protected updateSearch(event: Event): void {
    this.typed.set((event.target as HTMLInputElement).value);
    this.keystrokes.next(this.typed());
  }

  /** Sends the current search again after a failure and gives the focus back to the field. */
  protected retry(): void {
    this.searchField().nativeElement.focus();
    this.retries.next();
  }

  /** Asks the API; after a failure, the status goes back to loading so that a second failure is announced too. */
  private search(query: string): Observable<Results> {
    if (this.failed()) {
      this.results.set(null);
    }
    return defer(() => this.api.search(query)).pipe(
      map((stadiums): Results => ({ query, stadiums })),
      catchError(() => of<Results>({ query, stadiums: null })),
    );
  }

  /** City, country and clubs, for instance « Milan, Italie · AC Milan, Inter Milan ». */
  protected description(stadium: StadiumSummary): string {
    const place = `${stadium.city}, ${stadium.country}`;
    return stadium.clubs.length > 0 ? `${place} · ${stadium.clubs.join(', ')}` : place;
  }
}
