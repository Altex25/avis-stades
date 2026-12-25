import { Component, Injector, afterNextRender, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { map, tap } from 'rxjs';
import { LoadStatus } from '../reviews/load-status';
import { ModerationApi, ReportedReview } from './moderation-api';
import { reasonsText, sinceText } from './moderation-labels';
import { ModerationNav } from './moderation-nav';
import { PagedList } from './paged-list';

/** Reviews waiting for a decision, from the oldest report. Who reported them is never shown. */
@Component({
  selector: 'app-moderation-queue',
  imports: [LoadStatus, ModerationNav, RouterLink],
  templateUrl: './moderation-queue.html',
})
export class ModerationQueue {
  private readonly api = inject(ModerationApi);
  private readonly injector = inject(Injector);

  protected readonly total = signal<number | null>(null);
  protected readonly reasonsText = reasonsText;
  protected readonly sinceText = sinceText;
  protected readonly list = new PagedList<ReportedReview>(
    (page) =>
      this.api.queue(page).pipe(
        tap(({ total }) => this.total.set(total)),
        map(({ hasMore, reviews }) => ({ hasMore, items: reviews })),
      ),
    (item) =>
      afterNextRender(
        () => document.getElementById(item ? `reported-${item.id}` : 'queue-empty')?.focus(),
        {
          injector: this.injector,
        },
      ),
  );

  constructor() {
    void this.list.next();
  }
}
