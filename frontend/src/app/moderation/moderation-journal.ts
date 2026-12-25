import { Component, Injector, afterNextRender, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { LoadStatus } from '../reviews/load-status';
import { DecisionEntry } from './decision-entry';
import { Decision, ModerationApi } from './moderation-api';
import { ModerationNav } from './moderation-nav';
import { PagedList } from './paged-list';

/** Journal of the moderation, from the latest decision. */
@Component({
  selector: 'app-moderation-journal',
  imports: [DecisionEntry, LoadStatus, ModerationNav, RouterLink],
  templateUrl: './moderation-journal.html',
})
export class ModerationJournal {
  private readonly api = inject(ModerationApi);
  private readonly injector = inject(Injector);

  protected readonly list = new PagedList<Decision>(
    (page) =>
      this.api
        .decisions(page)
        .pipe(map(({ hasMore, decisions }) => ({ hasMore, items: decisions }))),
    (item) =>
      afterNextRender(
        () => document.getElementById(item ? `decision-${item.id}` : 'journal-empty')?.focus(),
        {
          injector: this.injector,
        },
      ),
  );

  constructor() {
    void this.list.next();
  }
}
