import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { Login, retryDelayLabel } from './login';

describe('Login', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Login],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    document.body.innerHTML = '';
  });

  async function render() {
    const fixture = TestBed.createComponent(Login);
    document.body.appendChild(fixture.nativeElement);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const type = (id: string, value: string) => {
      const input = page.querySelector<HTMLInputElement>(`#${id}`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    const send = async (email = 'julien@example.org', password = 'Tribune-Nord7') => {
      type('email', email);
      type('password', password);
      page.querySelector<HTMLButtonElement>('button[type=submit]')!.click();
      await fixture.whenStable();
    };
    const settle = async () => {
      for (let round = 0; round < 3; round++) {
        await new Promise((resolve) => setTimeout(resolve));
        await fixture.whenStable();
      }
    };
    const feedback = () =>
      page.querySelector<HTMLElement>('section[aria-labelledby=feedback-title]');
    return { fixture, page, type, send, settle, feedback };
  }

  it('follows the sign-in mockup with autocomplete hints', async () => {
    const { page } = await render();

    expect(page.querySelector('h1')!.textContent?.trim()).toBe('Se connecter');
    expect(page.textContent).toContain('Pour donner votre avis sur un stade.');
    expect(page.querySelector('#email')!.getAttribute('autocomplete')).toBe('username');
    expect(page.querySelector('#email')!.getAttribute('type')).toBe('email');
    expect(page.querySelector('#password')!.getAttribute('autocomplete')).toBe('current-password');
    const register = page.querySelector<HTMLAnchorElement>('a[href="/inscription"]')!;
    expect(register.textContent?.trim()).toBe('Créer un compte');
    expect(register.classList).toContain('btn-secondary');
  });

  it('signs in and returns home', async () => {
    const { send, settle } = await render();
    const router = TestBed.inject(Router);

    await send();
    const request = http.expectOne({ method: 'POST', url: 'api/session' });
    expect(request.request.body).toEqual({
      email: 'julien@example.org',
      password: 'Tribune-Nord7',
    });
    request.flush({ pseudo: 'Julien' });
    await settle();

    expect(router.url).toBe('/');
  });

  it('returns to the page that asked to sign in', async () => {
    const { fixture, send, settle } = await render();
    fixture.componentRef.setInput('retour', '/stades/san-siro/avis');
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);

    await send();
    http.expectOne({ method: 'POST', url: 'api/session' }).flush({ pseudo: 'Julien' });
    await settle();

    expect(navigate).toHaveBeenCalledWith('/stades/san-siro/avis', { replaceUrl: true });
  });

  it('shows the generic message and focuses it on invalid credentials', async () => {
    const { send, settle, feedback } = await render();

    await send();
    http.expectOne('api/session').flush({}, { status: 401, statusText: 'Unauthorized' });
    await settle();

    expect(feedback()!.textContent).toContain('Adresse e-mail ou mot de passe incorrect.');
    expect(document.activeElement).toBe(feedback());
  });

  it('invites an unverified account to request a new link', async () => {
    const { send, settle, feedback } = await render();

    await send();
    http
      .expectOne('api/session')
      .flush({ code: 'email-not-verified' }, { status: 403, statusText: 'Forbidden' });
    await settle();

    expect(feedback()!.textContent).toContain(
      "Confirmez d'abord votre adresse e-mail : ouvrez le lien reçu lors de l'inscription.",
    );
    const link = feedback()!.querySelector('a')!;
    expect(link.textContent?.trim()).toBe('Recevoir un nouveau lien');
    expect(link.getAttribute('href')).toMatch(/\/nouveau-lien$/);
    expect(document.activeElement).toBe(feedback());
  });

  it('tells a slowed-down visitor when to retry', async () => {
    const { send, settle, feedback } = await render();

    await send();
    http
      .expectOne('api/session')
      .flush(
        {},
        { status: 429, statusText: 'Too Many Requests', headers: { 'Retry-After': '120' } },
      );
    await settle();

    expect(feedback()!.textContent).toContain('Trop de tentatives. Réessayez dans 2 minutes.');
  });

  it('does not call the API when fields are empty', async () => {
    const { page, send, settle, feedback } = await render();

    await send('', '');
    await settle();

    expect(feedback()!.textContent).toContain('Indiquez votre adresse e-mail.');
    expect(feedback()!.textContent).toContain('Indiquez votre mot de passe.');
    expect(page.querySelector('#email')!.getAttribute('aria-invalid')).toBe('true');
    expect(page.querySelector('#password')!.getAttribute('aria-describedby')).toBe(
      'password-error',
    );
    expect(document.activeElement).toBe(feedback());
  });

  it('toggles the password visibility', async () => {
    const { page, settle } = await render();
    const toggle = page.querySelector<HTMLButtonElement>('button[aria-controls=password]')!;
    expect(toggle.getAttribute('aria-pressed')).toBe('false');

    toggle.click();
    await settle();

    expect(page.querySelector('#password')!.getAttribute('type')).toBe('text');
    expect(toggle.getAttribute('aria-pressed')).toBe('true');
    expect(toggle.textContent?.trim()).toBe('Afficher');
  });
});

describe('retryDelayLabel', () => {
  it('counts seconds below a minute and whole minutes above', () => {
    expect(retryDelayLabel(1)).toBe('1 seconde');
    expect(retryDelayLabel(30)).toBe('30 secondes');
    expect(retryDelayLabel(60)).toBe('1 minute');
    expect(retryDelayLabel(61)).toBe('2 minutes');
    expect(retryDelayLabel(900)).toBe('15 minutes');
  });
});
