import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, NavigationEnd, Router, RouterLink, RouterOutlet } from '@angular/router';
import { filter, firstValueFrom, map, startWith } from 'rxjs';
import { generalErrorMessage } from '../account/api-errors';
import { SecondFactorChallenge, StaffSpace } from '../account/second-factor-challenge';
import { AccountRole, Session } from '../account/session';

interface SpaceDescription {
  title: string;
  api: string;
  roles: AccountRole[];
  reserved: string;
  content?: string;
}

const SPACES: Record<StaffSpace, SpaceDescription> = {
  moderation: {
    title: 'Espace modération',
    api: 'api/moderation/workspace',
    roles: ['MODERATOR', 'ADMIN'],
    reserved: "Cet espace est réservé à l'équipe de modération.",
    content: 'Cet espace accueillera le traitement des signalements.',
  },
  administration: {
    title: 'Administration',
    api: 'api/admin/team',
    roles: ['ADMIN'],
    reserved: 'Cet espace est réservé aux administrateurs.',
  },
};

/**
 * Moderation or administration space, chosen by the route. A visitor is invited to sign in and a member told the
 * space is reserved; for the team, the API decides, and its demand for the second factor shows the code screen.
 * Once confirmed, the administration shows its own pages below its heading, which names the page for screen readers.
 */
@Component({
  selector: 'app-staff-workspace',
  imports: [RouterLink, RouterOutlet, SecondFactorChallenge],
  templateUrl: './staff-workspace.html',
})
export class StaffWorkspace {
  private readonly http = inject(HttpClient);
  private readonly session = inject(Session);
  private readonly injector = inject(Injector);
  private readonly heading = viewChild<ElementRef<HTMLElement>>('heading');
  private readonly challenge = viewChild(SecondFactorChallenge);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly childTitle = toSignal(
    this.router.events.pipe(
      filter((event) => event instanceof NavigationEnd),
      startWith(null),
      map(() => this.route.firstChild?.snapshot?.title),
    ),
  );

  readonly space = input.required<StaffSpace>();

  protected readonly description = computed(() => SPACES[this.space()]);
  protected readonly pageName = computed(() => {
    const title = this.childTitle();
    return title && title !== this.description().title ? title.toLowerCase() : null;
  });
  protected readonly state = signal<'idle' | 'loading' | 'ready' | 'second-factor' | 'unavailable'>(
    'idle',
  );
  protected readonly unavailableMessage = generalErrorMessage(null);

  protected readonly access = computed(() => {
    const user = this.session.user();
    if (!user) {
      return this.session.loaded() ? 'visitor' : 'pending';
    }
    return this.description().roles.includes(user.role) ? 'allowed' : 'reserved';
  });

  constructor() {
    effect(() => {
      if (this.access() === 'allowed') {
        untracked(() => void this.open());
      } else {
        untracked(() => this.state.set('idle'));
      }
    });
  }

  protected async onConfirmed(): Promise<void> {
    const opening = this.open();
    afterNextRender(() => this.heading()?.nativeElement.focus(), { injector: this.injector });
    await opening;
  }

  private async open(): Promise<void> {
    this.state.set('loading');
    try {
      await firstValueFrom(this.http.get(this.description().api));
      this.state.set('ready');
    } catch (error) {
      const secondFactorRequired =
        error instanceof HttpErrorResponse &&
        error.status === 401 &&
        error.error?.code === 'second-factor-required';
      const active = document.activeElement;
      const followFocus = active === document.body || active === this.heading()?.nativeElement;
      this.state.set(secondFactorRequired ? 'second-factor' : 'unavailable');
      if (secondFactorRequired && followFocus) {
        afterNextRender(() => this.challenge()?.focusHeading(), { injector: this.injector });
      }
    }
  }
}
