import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import {
  EMPTY,
  Subject,
  catchError,
  debounceTime,
  defer,
  distinctUntilChanged,
  filter,
  map,
  startWith,
  switchMap,
} from 'rxjs';
import { LoadStatus } from '../reviews/load-status';
import { LONGEST_QUERY, toQuery } from '../stadiums/stadium-query';
import { AdminApi, AdminStadiumList } from './admin-api';
import { AdminNav } from './admin-nav';

const TYPING_PAUSE = 250;

/**
 * Stadiums of the catalogue, with those that have no photo yet. The address holds the search and the filter, so that
 * they are found again on the way back from a stadium.
 */
@Component({
  selector: 'app-stadium-list',
  imports: [AdminNav, LoadStatus, RouterLink],
  templateUrl: './stadium-list.html',
})
export class StadiumList {
  private readonly api = inject(AdminApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly keystrokes = new Subject<string>();
  private readonly attempts = new Subject<void>();

  protected readonly maxLength = LONGEST_QUERY;
  protected readonly typed = signal('');
  protected readonly withoutPhotoOnly = signal(false);
  protected readonly list = signal<AdminStadiumList | null>(null);
  protected readonly loading = signal(true);
  protected readonly failed = signal(false);
  protected readonly retryable = signal(false);

  protected readonly stadiums = computed(() =>
    (this.list()?.stadiums ?? []).filter(
      (stadium) => !this.withoutPhotoOnly() || !stadium.hasPhoto,
    ),
  );
  protected readonly progress = computed(() => {
    const list = this.list();
    if (!list) {
      return '';
    }
    if (list.withPhoto === 0) {
      return "Aucun stade n'a encore de photo.";
    }
    return list.withPhoto === 1
      ? `1 stade sur ${list.total} a une photo.`
      : `${list.withPhoto} stades sur ${list.total} ont une photo.`;
  });
  protected readonly status = computed(() => {
    const count = this.stadiums().length;
    if (count === 0) {
      return 'Aucun stade ne correspond.';
    }
    return count === 1 ? '1 stade affiché.' : `${count} stades affichés.`;
  });

  constructor() {
    this.keystrokes
      .pipe(
        debounceTime(TYPING_PAUSE),
        filter(() => !this.router.currentNavigation()),
        map(toQuery),
        takeUntilDestroyed(),
      )
      .subscribe((query) => this.keepInAddress({ q: query || null }));
    this.route.queryParamMap
      .pipe(takeUntilDestroyed())
      .subscribe((parameters) => this.withoutPhotoOnly.set(parameters.get('sansPhoto') === '1'));
    this.route.queryParamMap
      .pipe(
        map((parameters) => toQuery(parameters.get('q') ?? '')),
        distinctUntilChanged(),
        switchMap((query) => {
          if (toQuery(this.typed()) !== query) {
            this.typed.set(query);
          }
          return this.attempts.pipe(
            startWith(undefined),
            switchMap(() => this.load(query)),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((list) => {
        this.loading.set(false);
        this.retryable.set(false);
        this.list.set(list);
      });
  }

  protected search(event: Event): void {
    this.typed.set((event.target as HTMLInputElement).value);
    this.keystrokes.next(this.typed());
  }

  protected filterWithoutPhoto(event: Event): void {
    const checked = (event.target as HTMLInputElement).checked;
    this.withoutPhotoOnly.set(checked);
    this.keepInAddress({ sansPhoto: checked ? '1' : null });
  }

  protected retry(): void {
    this.attempts.next();
  }

  private keepInAddress(queryParams: Record<string, string | null>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams,
      queryParamsHandling: 'merge',
      replaceUrl: true,
      scroll: 'manual',
    });
  }

  private load(query: string) {
    this.loading.set(true);
    this.failed.set(false);
    return defer(() => this.api.stadiums(query)).pipe(
      catchError(() => {
        this.loading.set(false);
        this.failed.set(true);
        this.retryable.set(true);
        this.list.set(null);
        return EMPTY;
      }),
    );
  }
}
