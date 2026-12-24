import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Title } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { Register } from './register';

describe('Register', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Register],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    document.body.innerHTML = '';
  });

  async function render() {
    const fixture = TestBed.createComponent(Register);
    document.body.appendChild(fixture.nativeElement);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const type = (id: string, value: string) => {
      const input = page.querySelector<HTMLInputElement>(`#${id}`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    const fill = (password = 'Tribune-Nord7') => {
      type('pseudo', 'Julien');
      type('email', 'julien@example.org');
      type('password', password);
      page.querySelector<HTMLInputElement>('#termsAccepted')!.click();
    };
    const send = async () => {
      page.querySelector<HTMLButtonElement>('button[type=submit]')!.click();
      await fixture.whenStable();
    };
    const settle = async () => {
      for (let round = 0; round < 3; round++) {
        await new Promise((resolve) => setTimeout(resolve));
        await fixture.whenStable();
      }
    };
    const summary = () => page.querySelector<HTMLElement>('section[aria-labelledby=summary-title]');
    return { page, type, fill, send, settle, summary };
  }

  it('lists every missing field in a focused summary without calling the API', async () => {
    const { page, send, settle, summary } = await render();

    await send();
    await settle();

    expect(summary()!.textContent).toContain('Le formulaire contient des erreurs');
    expect(summary()!.querySelectorAll('li')).toHaveLength(4);
    expect(document.activeElement).toBe(summary());
    const pseudo = page.querySelector('#pseudo')!;
    expect(pseudo.getAttribute('aria-invalid')).toBe('true');
    expect(pseudo.getAttribute('aria-describedby')).toBe('pseudo-hint pseudo-error');
    expect(page.querySelector('#pseudo-error')!.textContent).toContain('Choisissez un pseudo.');
    expect(page.querySelector('#termsAccepted')!.hasAttribute('required')).toBe(true);
  });

  it('marks each accepted password form as met while the user types', async () => {
    const { page, type, settle } = await render();
    const states = () =>
      Array.from(page.querySelectorAll('#password-forms li'), (item) =>
        item.textContent!.includes('non respectée') ? '○' : '✓',
      );

    expect(states()).toEqual(['○', '○']);
    type('password', 'Tribune-Nord7');
    await settle();

    expect(states()).toEqual(['✓', '○']);
    expect(page.querySelector('#password')!.getAttribute('aria-describedby')).toBe(
      'password-hint password-forms',
    );
  });

  it('shows no summary while the user is still filling in the form', async () => {
    const { page, type, settle, summary } = await render();

    type('pseudo', 'J');
    page.querySelector('#pseudo')!.dispatchEvent(new Event('blur'));
    await settle();

    expect(summary()).toBeNull();
  });

  it('refuses a weak or too long password before calling the API', async () => {
    const { page, fill, type, send, settle } = await render();
    fill('motdepasse');

    await send();
    await settle();
    expect(page.querySelector('#password-error')!.textContent).toContain(
      'Mot de passe trop faible.',
    );

    type('password', 'é'.repeat(37));
    await settle();
    expect(page.querySelector('#password-error')!.textContent).toContain('Mot de passe trop long');
  });

  it('creates the account, focuses the confirmation and renames the page', async () => {
    const { page, fill, send, settle } = await render();
    fill();

    await send();
    const request = http.expectOne('api/accounts');
    expect(request.request.body).toEqual({
      pseudo: 'Julien',
      email: 'julien@example.org',
      password: 'Tribune-Nord7',
      termsAccepted: true,
    });
    request.flush(null, { status: 202, statusText: 'Accepted' });
    await settle();

    const heading = page.querySelector('h1')!;
    expect(heading.textContent).toContain('Vérifiez votre boîte de réception');
    expect(document.activeElement).toBe(heading);
    expect(TestBed.inject(Title).getTitle()).toBe(
      'Vérifiez votre boîte de réception · Avis Stades',
    );
  });

  it('shows the errors returned by the API on their fields and focuses the summary', async () => {
    const { page, fill, send, settle, summary } = await render();
    fill();

    await send();
    http
      .expectOne('api/accounts')
      .flush(
        { errors: [{ field: 'pseudo', code: 'taken' }] },
        { status: 409, statusText: 'Conflict' },
      );
    await settle();

    expect(page.querySelector('#pseudo-error')!.textContent).toContain(
      'Ce pseudo est déjà utilisé',
    );
    expect(summary()!.textContent).toContain('Ce pseudo est déjà utilisé');
    expect(document.activeElement).toBe(summary());
  });

  it('explains a refusal that concerns no field', async () => {
    const { fill, send, settle, summary } = await render();
    fill();

    await send();
    http.expectOne('api/accounts').flush(null, { status: 429, statusText: 'Too Many Requests' });
    await settle();

    expect(summary()!.textContent).toContain('Trop de tentatives');
    expect(document.activeElement).toBe(summary());
  });

  it('offers to sign in to someone who already has an account', async () => {
    const { page } = await render();

    const link = page.querySelector<HTMLAnchorElement>('a[href="/connexion"]')!;
    expect(link.textContent?.trim()).toBe('Se connecter');
    expect(link.classList).toContain('btn-secondary');
    expect(link.parentElement!.textContent).toContain('Déjà inscrit ?');
  });
});
