import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

/** Links between the team and the stadiums. */
@Component({
  selector: 'app-admin-nav',
  imports: [RouterLink],
  template: `
    <nav aria-label="Administration" class="mt-6 flex gap-6 border-b border-slate-200">
      <a
        routerLink="/administration"
        [attr.aria-current]="current() === 'team' ? 'page' : null"
        class="tab-link"
        >Équipe</a
      >
      <a
        routerLink="/administration/stades"
        [attr.aria-current]="current() === 'stadiums' ? 'page' : null"
        class="tab-link"
        >Stades</a
      >
    </nav>
  `,
})
export class AdminNav {
  readonly current = input.required<'team' | 'stadiums'>();
}
