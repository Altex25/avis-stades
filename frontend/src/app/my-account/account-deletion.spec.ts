import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { Session, SignedInUser } from '../account/session';
import { ShellNotice } from '../shell/shell-notice';
import { AccountDeletion } from './account-deletion';

describe('AccountDeletion', () => {
  let http: HttpTestingController;
  let navigations: string[];

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AccountDeletion],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    navigations = [];
    TestBed.inject(Router).navigateByUrl = (url: unknown) => {
      navigations.push(String(url));
      return Promise.resolve(true);
    };
  });

  afterEach(() => {
    http.verify();
    document.body.innerHTML = '';
  });

  async function signedIn(signed = true) {
    const loading = TestBed.inject(Session).load();
    const request = http.expectOne('api/session');
    if (signed) {
      request.flush({
        pseudo: 'ogcn_06',
        role: 'MEMBER',
        secondFactor: false,
      } satisfies SignedInUser);
    } else {
      request.flush(null, { status: 204, statusText: 'No Content' });
    }
    await loading;
  }

  async function render(signed = true) {
    await signedIn(signed);
    const fixture = TestBed.createComponent(AccountDeletion);
    document.body.appendChild(fixture.nativeElement);
    const page = fixture.nativeElement as HTMLElement;
    const settle = async () => {
      for (let round = 0; round < 3; round++) {
        await new Promise((resolve) => setTimeout(resolve));
        await fixture.whenStable();
      }
    };
    await settle();
    return { page, settle };
  }

  function field(page: HTMLElement): HTMLInputElement {
    return page.querySelector<HTMLInputElement>('input')!;
  }

  function type(page: HTMLElement, password: string) {
    const input = field(page);
    input.value = password;
    input.dispatchEvent(new Event('input'));
  }

  function submit(page: HTMLElement) {
    page.querySelector<HTMLFormElement>('form')!.requestSubmit();
  }

  async function refused(
    status: number,
    body: object | null,
    headers: Record<string, string> = {},
  ) {
    const { page, settle } = await render();
    type(page, 'Tribune-Sud8');
    submit(page);
    await settle();
    http
      .expectOne({ method: 'POST', url: 'api/account/deletion' })
      .flush(body, { status, statusText: 'Refused', headers });
    await settle();
    return page;
  }

  it('asks for the password with an accessible field', async () => {
    const { page } = await render();

    expect(page.querySelector('h1')!.textContent?.trim()).toBe('Supprimer mon compte');
    const back = page.querySelector('a')!;
    expect(back.getAttribute('href')).toBe('/mon-compte');
    expect(back.textContent?.replace(/\s+/g, ' ').trim()).toBe('← Mon compte');
    expect(back.querySelector('[aria-hidden=true]')!.textContent?.trim()).toBe('←');
    expect(back.classList).toContain('btn-secondary');
    expect(page.textContent?.replace(/\s+/g, ' ')).toContain(
      "Votre compte, votre adresse e-mail et tout ce que vous avez déposé sont effacés. Vos signalements d'avis et, si vous avez modéré, vos décisions sont conservés, sans lien avec vous. Votre pseudo reste réservé 7 jours, puis il est libéré. Cette action est définitive.",
    );
    const input = field(page);
    expect(input.type).toBe('password');
    expect(input.autocomplete).toBe('current-password');
    expect(page.querySelector(`label[for="${input.id}"]`)!.textContent?.trim()).toBe(
      'Mot de passe actuel',
    );
    const hint = document.getElementById(input.getAttribute('aria-describedby')!)!;
    expect(hint.textContent?.trim()).toBe("Pour confirmer que c'est bien vous.");
    expect(page.querySelector('button[type=submit]')!.textContent?.trim()).toBe(
      'Supprimer définitivement',
    );
    const cancel = [...page.querySelectorAll('a')].find(
      (anchor) => anchor.textContent?.trim() === 'Annuler',
    )!;
    expect(cancel.getAttribute('href')).toBe('/mon-compte');
  });

  it('refuses an empty password without sending', async () => {
    const { page, settle } = await render();

    submit(page);
    await settle();

    http.expectNone('api/account/deletion');
    const input = field(page);
    expect(input.getAttribute('aria-invalid')).toBe('true');
    const described = input.getAttribute('aria-describedby')!.split(' ');
    expect(described.map((id) => document.getElementById(id)!.textContent?.trim())).toContain(
      'Saisissez votre mot de passe.',
    );
    expect(document.activeElement).toBe(input);
  });

  it('deletes the account and goes home with a confirmation', async () => {
    const { page, settle } = await render();
    type(page, ' Tribune-Nord7 ');

    submit(page);
    await settle();
    const request = http.expectOne({ method: 'POST', url: 'api/account/deletion' });
    expect(request.request.body).toEqual({ password: ' Tribune-Nord7 ' });
    request.flush(null, { status: 204, statusText: 'No Content' });
    await settle();

    const session = TestBed.inject(Session);
    expect(session.user()).toBeNull();
    expect(session.loaded()).toBe(true);
    expect(navigations).toEqual(['/']);
    expect(TestBed.inject(ShellNotice).message()).toBe(
      'Votre compte a été supprimé. Un e-mail de confirmation vous a été envoyé.',
    );
  });

  it('explains a wrong password and focuses it', async () => {
    const page = await refused(400, { code: 'wrong-password' });

    const alert = page.querySelector<HTMLElement>('[role=alert]')!;
    expect(alert.textContent?.trim()).toBe('Mot de passe incorrect.');
    expect(document.activeElement).toBe(alert);
    expect(navigations).toEqual([]);
  });

  it('asks to wait after too many attempts', async () => {
    const page = await refused(429, {}, { 'Retry-After': '61' });

    expect(page.querySelector('[role=alert]')!.textContent?.trim()).toBe(
      "Trop d'essais. Réessayez dans 2 minutes.",
    );
  });

  it('explains why the last administrator cannot leave', async () => {
    const page = await refused(409, { code: 'last-admin' });

    expect(page.querySelector('[role=alert]')!.textContent?.trim()).toBe(
      "Vous êtes le dernier administrateur. Nommez d'abord un autre administrateur dans l'Administration.",
    );
  });

  it('reports any other failure', async () => {
    const page = await refused(500, null);

    expect(page.querySelector('[role=alert]')!.textContent?.trim()).toBe(
      'Le service est momentanément indisponible. Réessayez dans quelques instants.',
    );
    expect(TestBed.inject(Session).user()).not.toBeNull();
  });

  it('answers a 403 by inviting to sign in', async () => {
    const { page, settle } = await render();
    type(page, 'Tribune-Nord7');
    submit(page);
    await settle();
    http
      .expectOne({ method: 'POST', url: 'api/account/deletion' })
      .flush(null, { status: 403, statusText: 'Forbidden' });
    await settle();
    http.expectOne('api/session').flush(null, { status: 204, statusText: 'No Content' });
    await settle();

    expect(page.textContent).toContain('Connectez-vous pour voir votre compte.');
    expect(page.querySelector('form')).toBeNull();
    expect(navigations).toEqual([]);
  });

  it('marks the button busy while sending', async () => {
    const { page, settle } = await render();
    type(page, 'Tribune-Nord7');

    submit(page);
    await settle();

    expect(page.querySelector('button[type=submit]')!.getAttribute('aria-disabled')).toBe('true');
    expect(page.querySelector('[role=status]')!.textContent?.trim()).toBe('Suppression en cours…');
    submit(page);
    await settle();
    http
      .expectOne({ method: 'POST', url: 'api/account/deletion' })
      .flush(null, { status: 204, statusText: 'No Content' });
    await settle();
  });

  it('invites a visitor to sign in', async () => {
    const { page } = await render(false);

    expect(page.textContent).toContain('Connectez-vous pour voir votre compte.');
    const link = page.querySelector<HTMLAnchorElement>('a[href="/connexion"]')!;
    expect(link.textContent?.trim()).toBe('Se connecter');
    expect(link.classList).toContain('btn-secondary');
    expect(page.querySelector('form')).toBeNull();
  });
});
