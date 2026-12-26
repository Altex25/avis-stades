import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Title } from '@angular/platform-browser';
import { Router, TitleStrategy, provideRouter, withComponentInputBinding } from '@angular/router';
import { App } from './app';
import { routes } from './app.routes';
import { PageTitleStrategy } from './shell/page-title-strategy';
import { Session } from './account/session';
import { ShellNotice } from './shell/shell-notice';
import { AdminNotice } from './admin/admin-notice';

describe('Routes', () => {
  it('loads the pages of the team only for their own addresses', () => {
    expect(routes.filter((route) => route.loadChildren).map((route) => route.path)).toEqual([
      'moderation',
      'administration',
    ]);
  });
});

describe('App', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(routes, withComponentInputBinding()),
        { provide: TitleStrategy, useClass: PageTitleStrategy },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  async function render(environment: string | null) {
    const fixture = TestBed.createComponent(App);
    document.body.appendChild(fixture.nativeElement);
    fixture.detectChanges();
    http.expectOne('api/environment').flush({ name: environment });
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  it('starts with a skip link that moves the focus to the main content without navigating', async () => {
    const fixture = await render(null);
    const page = fixture.nativeElement as HTMLElement;

    const skipLink = page.querySelector('a')!;
    expect(skipLink.textContent?.trim()).toBe('Aller au contenu');
    const click = new MouseEvent('click', { bubbles: true, cancelable: true });
    skipLink.dispatchEvent(click);

    expect(click.defaultPrevented).toBe(true);
    expect(document.activeElement).toBe(page.querySelector('main#contenu'));
    page.remove();
  });

  it('warns that recette is a test environment', async () => {
    const fixture = await render('recette');

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Environnement de test');
    fixture.nativeElement.remove();
  });

  it('shows no warning in production', async () => {
    const fixture = await render(null);

    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain(
      'Environnement de test',
    );
    fixture.nativeElement.remove();
  });

  it('names every page and moves the focus to its heading after a navigation', async () => {
    const fixture = await render(null);
    const router = TestBed.inject(Router);
    const title = TestBed.inject(Title);

    await router.navigateByUrl('/conditions-utilisation');
    expect(title.getTitle()).toBe("Conditions d'utilisation · Avis Stades");

    await router.navigateByUrl('/adresse-inconnue');
    await fixture.whenStable();
    expect(title.getTitle()).toBe('Page introuvable · Avis Stades');
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
    expect(document.activeElement?.tagName).toBe('H1');
    expect(document.activeElement?.textContent).toContain('Page introuvable');
    const home = (fixture.nativeElement as HTMLElement).querySelector<HTMLAnchorElement>(
      'main a[href="/"]',
    )!;
    expect(home.textContent?.trim()).toBe("Retour à l'accueil");
    expect(home.classList).toContain('btn-secondary');
    fixture.nativeElement.remove();
  });

  it('leaves the focus in place when only the query parameters change', async () => {
    const fixture = await render(null);
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/adresse-inconnue');
    await router.navigateByUrl('/conditions-utilisation');
    await new Promise((resolve) => setTimeout(resolve));
    const link = (fixture.nativeElement as HTMLElement).querySelector<HTMLElement>('nav a')!;
    link.focus();

    await router.navigateByUrl('/conditions-utilisation?jeton=abc');
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();

    expect(document.activeElement).toBe(link);
    fixture.nativeElement.remove();
  });

  it('leaves the focus where the new page put it', async () => {
    const fixture = await render(null);
    const loading = TestBed.inject(Session).load();
    http.expectOne('api/session').flush({ pseudo: 'Karim', role: 'ADMIN', secondFactor: true });
    await loading;
    const router = TestBed.inject(Router);
    const settle = async () => {
      for (let round = 0; round < 3; round++) {
        await new Promise((resolve) => setTimeout(resolve));
        await fixture.whenStable();
      }
    };
    await router.navigateByUrl('/administration/comptes/j1');
    await settle();
    http.expectOne('api/admin/team').flush([]);
    await settle();
    http.expectOne('api/admin/accounts/j1').flush({
      id: 'j1',
      pseudo: 'julien_v',
      maskedEmail: 'j•••@orange.fr',
      role: 'MEMBER',
      registeredAt: '2026-10-03T10:00:00Z',
      roleChangedAt: null,
    });
    await settle();

    TestBed.inject(AdminNotice).announce('julien_v a maintenant le rôle modérateur.');
    await router.navigateByUrl('/administration');
    await settle();
    http.expectOne('api/admin/team').flush([]);
    http.expectOne('api/admin/role-changes').flush([]);
    await settle();

    expect(document.activeElement?.id).toBe('role-confirmation');
    fixture.nativeElement.remove();
  });

  async function signInAs(pseudo: string, role = 'MEMBER') {
    const signingIn = TestBed.inject(Session).signIn('julien@example.org', 'Tribune-Nord7');
    http
      .expectOne({ method: 'POST', url: 'api/session' })
      .flush({ pseudo, role, secondFactor: false });
    await signingIn;
  }

  async function staffLinks(role: string) {
    const fixture = await render(null);
    await signInAs('Sophie', role);
    fixture.detectChanges();
    const nav = (fixture.nativeElement as HTMLElement).querySelector('nav[aria-label=Compte]')!;
    const links = [...nav.querySelectorAll('a')]
      .map((link) => [link.textContent?.trim(), link.getAttribute('href')])
      .filter(([, href]) => href !== '/mon-compte');
    fixture.nativeElement.remove();
    return links;
  }

  it('shows the moderation link to a moderator', async () => {
    expect(await staffLinks('MODERATOR')).toEqual([['Modération', '/moderation']]);
  });

  it('draws every header control as a secondary button for an admin', async () => {
    const fixture = await render(null);
    await signInAs('Sophie', 'ADMIN');
    fixture.detectChanges();
    const nav = (fixture.nativeElement as HTMLElement).querySelector('nav[aria-label=Compte]')!;

    const controls = [...nav.querySelectorAll('a, button')];
    expect(controls).toHaveLength(4);
    controls.forEach((control) => expect(control.classList).toContain('btn-secondary'));
    fixture.nativeElement.remove();
  });

  it('shows both staff links to an admin', async () => {
    expect(await staffLinks('ADMIN')).toEqual([
      ['Modération', '/moderation'],
      ['Administration', '/administration'],
    ]);
  });

  it('opens each staff space from its route', async () => {
    const fixture = await render(null);
    const loading = TestBed.inject(Session).load();
    http.expectOne('api/session').flush(null, { status: 204, statusText: 'No Content' });
    await loading;
    const router = TestBed.inject(Router);
    const page = fixture.nativeElement as HTMLElement;

    await router.navigateByUrl('/moderation');
    await fixture.whenStable();
    expect(TestBed.inject(Title).getTitle()).toBe('Espace modération · Avis Stades');
    expect(page.querySelector('main h1')!.textContent?.trim()).toBe('Espace modération');

    await router.navigateByUrl('/administration');
    await fixture.whenStable();
    expect(TestBed.inject(Title).getTitle()).toBe('Administration · Avis Stades');
    expect(page.querySelector('main h1')!.textContent?.trim()).toBe('Administration');
    expect(page.querySelector('main')!.textContent).toContain(
      'Connectez-vous pour accéder à cet espace.',
    );
    page.remove();
  });

  it('shows no staff link to a member', async () => {
    expect(await staffLinks('MEMBER')).toEqual([]);
  });

  it('offers sign-in and registration links to an anonymous visitor', async () => {
    const fixture = await render(null);
    const nav = (fixture.nativeElement as HTMLElement).querySelector('nav[aria-label=Compte]')!;

    const links = [...nav.querySelectorAll('a')].map((link) => [
      link.textContent?.trim(),
      link.getAttribute('href'),
    ]);
    expect(links).toEqual([
      ['Se connecter', '/connexion'],
      ['Créer un compte', '/inscription'],
    ]);
    nav.querySelectorAll('a').forEach((link) => expect(link.classList).toContain('btn-secondary'));
    expect(nav.querySelector('button')).toBeNull();
    fixture.nativeElement.remove();
  });

  it('shows the pseudo and a sign-out button once signed in', async () => {
    const fixture = await render(null);
    await signInAs('Julien');
    fixture.detectChanges();
    const nav = (fixture.nativeElement as HTMLElement).querySelector('nav[aria-label=Compte]')!;

    expect(nav.textContent).toContain('Julien');
    expect(nav.querySelector('button')!.textContent?.trim()).toBe('Se déconnecter');
    expect(nav.querySelectorAll('a')).toHaveLength(1);
    nav
      .querySelectorAll('a, button')
      .forEach((control) => expect(control.classList).toContain('btn-secondary'));
    fixture.nativeElement.remove();
  });

  it('links the pseudo to the account page', async () => {
    const fixture = await render(null);
    await signInAs('ogcn_06');
    fixture.detectChanges();
    const link = (fixture.nativeElement as HTMLElement).querySelector<HTMLAnchorElement>(
      'nav[aria-label=Compte] a',
    )!;

    expect(link.getAttribute('href')).toBe('/mon-compte');
    expect(link.textContent?.replace(/\s+/g, ' ').trim()).toBe('ogcn_06, mon compte');
    expect(link.querySelector('.sr-only')!.textContent).toBe(', mon compte');
    fixture.nativeElement.remove();
  });

  it('announces the sign-out and returns home', async () => {
    const fixture = await render(null);
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/conditions-utilisation');
    await signInAs('Julien');
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;

    page.querySelector<HTMLButtonElement>('nav[aria-label=Compte] button')!.click();
    http
      .expectOne({ method: 'POST', url: 'api/session/logout' })
      .flush(null, { status: 204, statusText: 'No Content' });
    await new Promise((resolve) => setTimeout(resolve));
    http.expectOne('api/session').flush(null, { status: 204, statusText: 'No Content' });
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    http.expectOne('api/stadiums').flush([]);
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();

    expect(router.url).toBe('/');
    const notice = page.querySelector<HTMLElement>('main [role=status]')!;
    expect(notice.textContent?.trim()).toBe('Vous êtes déconnecté.');
    expect(document.activeElement).toBe(notice);
    expect(page.querySelector('nav[aria-label=Compte] a')!.textContent?.trim()).toBe(
      'Se connecter',
    );
    page.remove();
  });

  it('focuses the stadium name after opening it', async () => {
    const fixture = await render(null);
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/conditions-utilisation');

    const navigation = router.navigateByUrl('/stades/san-siro');
    await new Promise((resolve) => setTimeout(resolve));
    http.expectOne('api/stadiums/san-siro').flush({
      id: '2',
      slug: 'san-siro',
      name: 'San Siro',
      city: 'Milan',
      country: 'Italie',
      clubs: ['AC Milan', 'Inter Milan'],
      capacity: 75817,
      photo: null,
    });
    await navigation;
    await fixture.whenStable();
    fixture.detectChanges();

    const heading = (fixture.nativeElement as HTMLElement).querySelector('main h1')!;
    expect(heading.textContent?.trim()).toBe('San Siro');
    expect(document.activeElement).toBe(heading);
    fixture.nativeElement.remove();
  });

  it('announces and focuses the shell notice after the navigation', async () => {
    const fixture = await render(null);
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/conditions-utilisation');
    const page = fixture.nativeElement as HTMLElement;

    await router.navigateByUrl('/');
    TestBed.inject(ShellNotice).announce(
      'Votre compte a été supprimé. Un e-mail de confirmation vous a été envoyé.',
    );
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    http.expectOne('api/stadiums').flush([]);
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();

    const notice = page.querySelector<HTMLElement>('main [role=status]')!;
    expect(notice.textContent?.trim()).toBe(
      'Votre compte a été supprimé. Un e-mail de confirmation vous a été envoyé.',
    );
    expect(document.activeElement).toBe(notice);
    page.remove();
  });

  it('clears the notice on the next navigation', async () => {
    const fixture = await render(null);
    const router = TestBed.inject(Router);
    const page = fixture.nativeElement as HTMLElement;
    await router.navigateByUrl('/');
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    http.expectOne('api/stadiums').flush([]);
    TestBed.inject(ShellNotice).announce('Vous êtes déconnecté.');
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.textContent).toContain('Vous êtes déconnecté.');

    await router.navigateByUrl('/conditions-utilisation');
    await fixture.whenStable();
    fixture.detectChanges();

    expect(TestBed.inject(ShellNotice).message()).toBeNull();
    expect(page.textContent).not.toContain('Vous êtes déconnecté.');
    page.remove();
  });

  it('says so and keeps the user signed in when the sign-out fails', async () => {
    const fixture = await render(null);
    await signInAs('Julien');
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;

    page.querySelector<HTMLButtonElement>('nav[aria-label=Compte] button')!.click();
    http.expectOne({ method: 'POST', url: 'api/session/logout' }).error(new ProgressEvent('error'));
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    await new Promise((resolve) => setTimeout(resolve));

    const alert = page.querySelector<HTMLElement>('[role=alert]')!;
    expect(alert.textContent?.trim()).toBe(
      'La déconnexion a échoué. Vérifiez votre connexion et réessayez.',
    );
    expect(document.activeElement).toBe(alert);
    expect(page.querySelector('nav[aria-label=Compte] button')!.textContent?.trim()).toBe(
      'Se déconnecter',
    );
    page.remove();
  });
});
