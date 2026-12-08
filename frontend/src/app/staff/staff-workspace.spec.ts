import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { AccountRole, Session, SignedInUser } from '../account/session';
import { StaffWorkspace } from './staff-workspace';

describe('StaffWorkspace', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [StaffWorkspace],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    document.body.innerHTML = '';
  });

  async function signedInAs(role: AccountRole | null, secondFactor = false) {
    const loading = TestBed.inject(Session).load();
    const request = http.expectOne('api/session');
    if (role) {
      request.flush({ pseudo: 'Sophie', role, secondFactor } satisfies SignedInUser);
    } else {
      request.flush(null, { status: 204, statusText: 'No Content' });
    }
    await loading;
  }

  async function render(space: 'moderation' | 'administration') {
    const fixture = TestBed.createComponent(StaffWorkspace);
    fixture.componentRef.setInput('space', space);
    document.body.appendChild(fixture.nativeElement);
    const page = fixture.nativeElement as HTMLElement;
    const settle = async () => {
      for (let round = 0; round < 3; round++) {
        await new Promise((resolve) => setTimeout(resolve));
        await fixture.whenStable();
      }
    };
    await settle();
    const heading = () => page.querySelector('h1')!.textContent?.trim();
    return { page, settle, heading };
  }

  const secondFactorRequired = {
    status: 401,
    statusText: 'Unauthorized',
  };

  it('showsTheChallengeWhenTheApiAsksForTheSecondFactor', async () => {
    await signedInAs('MODERATOR');
    const { page, settle, heading } = await render('moderation');

    http
      .expectOne({ method: 'GET', url: 'api/moderation/workspace' })
      .flush({ code: 'second-factor-required' }, secondFactorRequired);
    await settle();

    expect(heading()).toBe('Confirmez votre connexion');
    expect(page.textContent).toContain("L'espace modération demande un code à usage unique");
  });

  it('follows the focus from the page heading to the code screen heading', async () => {
    await signedInAs('MODERATOR');
    const { page, settle } = await render('moderation');
    page.querySelector<HTMLElement>('h1')!.focus();

    http
      .expectOne('api/moderation/workspace')
      .flush({ code: 'second-factor-required' }, secondFactorRequired);
    await settle();

    expect(document.activeElement?.textContent?.trim()).toBe('Confirmez votre connexion');
  });

  it('leaves the focus alone when the visitor is elsewhere on the page', async () => {
    await signedInAs('MODERATOR');
    const { settle } = await render('moderation');
    const elsewhere = document.createElement('button');
    document.body.appendChild(elsewhere);
    elsewhere.focus();

    http
      .expectOne('api/moderation/workspace')
      .flush({ code: 'second-factor-required' }, secondFactorRequired);
    await settle();

    expect(document.activeElement).toBe(elsewhere);
  });

  it('tells that the space is loading', async () => {
    await signedInAs('MODERATOR', true);
    const { page, settle } = await render('moderation');

    expect(page.querySelector('[role=status]')!.textContent?.trim()).toBe(
      "Chargement de l'espace…",
    );
    http.expectOne('api/moderation/workspace').flush({});
    await settle();
    expect(page.querySelector('[role=status]')!.textContent?.trim()).toBe('');
  });

  it('showsTheWorkspaceOnceConfirmed', async () => {
    await signedInAs('ADMIN');
    const { page, settle, heading } = await render('administration');
    http
      .expectOne('api/admin/workspace')
      .flush({ code: 'second-factor-required' }, secondFactorRequired);
    await settle();
    [...page.querySelectorAll('button')]
      .find((button) => button.textContent?.trim() === "M'envoyer un code")!
      .click();
    await settle();
    http
      .expectOne('api/session/code')
      .flush({ maskedEmail: 'k•••@example.org', expiresAt: new Date().toISOString() });
    await settle();
    const field = page.querySelector<HTMLInputElement>('#one-time-code')!;
    field.value = '482913';
    field.dispatchEvent(new Event('input'));
    [...page.querySelectorAll('button')]
      .find((button) => button.textContent?.trim() === 'Valider')!
      .click();
    await settle();
    http
      .expectOne('api/session/code/verification')
      .flush({ pseudo: 'Karim', role: 'ADMIN', secondFactor: true });
    await settle();
    expect(document.activeElement).toBe(page.querySelector('h1'));

    http.expectOne({ method: 'GET', url: 'api/admin/workspace' }).flush({});
    await settle();

    expect(heading()).toBe('Administration');
    expect(page.textContent).toContain('Cet espace accueillera la gestion des rôles des comptes.');
    expect(document.activeElement).toBe(page.querySelector('h1'));
  });

  it('shows the moderation workspace to a confirmed session', async () => {
    await signedInAs('MODERATOR', true);
    const { page, settle, heading } = await render('moderation');

    http.expectOne('api/moderation/workspace').flush({});
    await settle();

    expect(heading()).toBe('Espace modération');
    expect(page.textContent).toContain('Cet espace accueillera le traitement des signalements.');
  });

  it('tellsAMemberTheSpaceIsReserved', async () => {
    await signedInAs('MEMBER');
    const moderation = await render('moderation');

    expect(moderation.heading()).toBe('Espace modération');
    expect(moderation.page.textContent).toContain(
      "Cet espace est réservé à l'équipe de modération.",
    );
    expect(moderation.page.querySelector('#one-time-code')).toBeNull();
    http.expectNone('api/moderation/workspace');
  });

  it('tells a moderator the administration is reserved to administrators', async () => {
    await signedInAs('MODERATOR');
    const { page } = await render('administration');

    expect(page.textContent).toContain('Cet espace est réservé aux administrateurs.');
    http.expectNone('api/admin/workspace');
  });

  it('invitesAVisitorToSignIn', async () => {
    await signedInAs(null);
    const { page, heading } = await render('administration');

    expect(heading()).toBe('Administration');
    expect(page.textContent).toContain('Connectez-vous pour accéder à cet espace.');
    const link = page.querySelector<HTMLAnchorElement>('a[href="/connexion"]')!;
    expect(link.textContent?.trim()).toBe('Se connecter');
  });

  it('says nothing about access while the session is still loading', async () => {
    const { page } = await render('moderation');

    expect(page.textContent).not.toContain('Connectez-vous');
    http.expectNone('api/moderation/workspace');
  });

  it('reports an unavailable service', async () => {
    await signedInAs('MODERATOR', true);
    const { page, settle } = await render('moderation');

    http
      .expectOne('api/moderation/workspace')
      .flush(null, { status: 500, statusText: 'Server Error' });
    await settle();

    expect(page.querySelector('[role=alert]')!.textContent).toContain(
      'Le service est momentanément indisponible.',
    );
  });
});
