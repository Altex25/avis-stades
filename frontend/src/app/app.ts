import {
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  effect,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { httpResource } from '@angular/common/http';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map, pairwise } from 'rxjs';
import { Session } from './account/session';
import { ShellNotice } from './shell/shell-notice';

interface EnvironmentDescription {
  name: string | null;
}

/**
 * Application shell: skip link, test environment banner, header with the account links and main content area,
 * which starts with the confirmation of the last action ({@link ShellNotice}) and moves the focus to it.
 */
@Component({
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  selector: 'app-root',
  templateUrl: './app.html',
})
export class App {
  private readonly main = viewChild.required<ElementRef<HTMLElement>>('content');
  private readonly noticeElement = viewChild<ElementRef<HTMLElement>>('shellNotice');
  private readonly signOutFailedAlert = viewChild<ElementRef<HTMLElement>>('signOutFailed');
  private readonly injector = inject(Injector);
  private readonly router = inject(Router);

  protected readonly session = inject(Session);
  protected readonly notice = inject(ShellNotice);
  protected readonly signOutFailed = signal(false);

  protected readonly environment = httpResource<EnvironmentDescription>(() => 'api/environment');

  constructor() {
    this.router.events.pipe(filter((event) => event instanceof NavigationEnd)).subscribe(() => {
      this.notice.clear();
      this.signOutFailed.set(false);
    });
    effect(() => {
      if (this.notice.message()) {
        afterNextRender(() => this.noticeElement()?.nativeElement.focus(), {
          injector: this.injector,
        });
      }
    });
    this.router.events
      .pipe(
        filter((event) => event instanceof NavigationEnd),
        map((event) => event.urlAfterRedirects.split(/[?#]/)[0]),
        pairwise(),
        filter(([previous, current]) => previous !== current),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe(() => afterNextRender(() => this.focusPageHeading(), { injector: this.injector }));
  }

  protected isTestEnvironment(): boolean {
    return this.environment.hasValue() && !!this.environment.value().name;
  }

  /**
   * Moves the keyboard focus to the main content without navigating, because the `#contenu` fragment would be
   * resolved against `<base href>` and reload the home page from any other route.
   */
  protected skipToContent(event: Event, content: HTMLElement): void {
    event.preventDefault();
    content.focus();
  }

  /**
   * Signs out, returns to the home page and announces it by moving the focus to the confirmation; a failure is
   * announced the same way and leaves the user signed in.
   */
  protected async signOut(): Promise<void> {
    this.signOutFailed.set(false);
    try {
      await this.session.signOut();
    } catch {
      this.signOutFailed.set(true);
      afterNextRender(() => this.signOutFailedAlert()?.nativeElement.focus(), {
        injector: this.injector,
      });
      return;
    }
    await this.router.navigateByUrl('/');
    this.notice.announce('Vous êtes déconnecté.');
  }

  /**
   * Puts the focus on the heading of the new page, so that screen readers announce its name, unless the new page
   * has already moved it inside the main content, for instance to a confirmation.
   */
  private focusPageHeading(): void {
    const main = this.main().nativeElement;
    const focused = document.activeElement;
    if (focused && focused !== main && main.contains(focused)) {
      return;
    }
    const heading = main.querySelector<HTMLElement>('h1');
    if (heading) {
      heading.tabIndex = -1;
      heading.focus();
    } else {
      main.focus();
    }
  }
}
