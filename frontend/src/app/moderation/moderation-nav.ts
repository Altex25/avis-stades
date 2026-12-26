import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

/** Links between the reviews to handle and the past decisions. */
@Component({
  selector: 'app-moderation-nav',
  imports: [RouterLink],
  template: `
    <nav aria-label="Modération" class="mt-6 flex gap-6 border-b border-slate-200">
      <a
        routerLink="/moderation"
        [attr.aria-current]="current() === 'queue' ? 'page' : null"
        class="tab-link"
        >À traiter{{ waiting() === null ? '' : ' (' + waiting() + ')' }}</a
      >
      <a
        routerLink="/moderation/traites"
        [attr.aria-current]="current() === 'journal' ? 'page' : null"
        class="tab-link"
        >Traités</a
      >
    </nav>
  `,
})
export class ModerationNav {
  readonly current = input.required<'queue' | 'journal'>();
  /** Number of reviews to handle, when it is known. */
  readonly waiting = input<number | null>(null);
}
