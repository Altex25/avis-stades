import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { VerifyEmail } from './verify-email';

describe('VerifyEmail', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [VerifyEmail],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function open(token: string | undefined) {
    const fixture = TestBed.createComponent(VerifyEmail);
    if (token) {
      fixture.componentRef.setInput('jeton', token);
    }
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const confirm = async (
      answer?: { status: number; statusText: string },
      body: object | null = null,
    ) => {
      page.querySelector<HTMLInputElement>('input')!.value = 'Tribune-Nord7';
      page.querySelector<HTMLButtonElement>('button')!.click();
      if (answer) {
        const request = http.expectOne('api/accounts/verifications');
        expect(request.request.body).toEqual({ token, password: 'Tribune-Nord7' });
        request.flush(body, answer);
      }
      await fixture.whenStable();
      return page.querySelector('[role=status]')!.textContent;
    };
    return { page, confirm };
  }

  it('waits for an explicit click before confirming', async () => {
    const { page } = await open('abc');

    expect(page.querySelector('button')!.textContent).toContain('Confirmer mon adresse');
    http.expectNone('api/accounts/verifications');
    const home = page.querySelector<HTMLAnchorElement>('a[href="/"]')!;
    expect(home.textContent?.trim()).toBe("Retour à l'accueil");
    expect(home.classList).toContain('btn-secondary');
  });

  it('keeps the button while sending, then moves the focus to the result', async () => {
    const { page } = await open('abc');
    document.body.appendChild(page);
    const button = page.querySelector<HTMLButtonElement>('button')!;

    page.querySelector<HTMLInputElement>('input')!.value = 'Tribune-Nord7';
    button.click();
    await new Promise((resolve) => setTimeout(resolve));
    expect(button.isConnected).toBe(true);
    expect(button.getAttribute('aria-disabled')).toBe('true');
    button.click();
    http.expectOne('api/accounts/verifications').flush(null, { status: 410, statusText: 'Gone' });
    for (let round = 0; round < 3; round++) {
      await new Promise((resolve) => setTimeout(resolve));
    }

    expect(document.activeElement).toBe(page.querySelector('[role=status]'));
    page.remove();
  });

  it('asks for the password before sending anything', async () => {
    const { page } = await open('abc');
    document.body.appendChild(page);

    page.querySelector<HTMLButtonElement>('button')!.click();
    await new Promise((resolve) => setTimeout(resolve));

    http.expectNone('api/accounts/verifications');
    const field = page.querySelector('input')!;
    expect(page.querySelector('#password-error')!.textContent).toBe('Indiquez votre mot de passe.');
    expect(field.getAttribute('aria-invalid')).toBe('true');
    expect(field.getAttribute('aria-describedby')).toContain('password-error');
    expect(document.activeElement).toBe(field);
    page.remove();
  });

  it('keeps the form and explains a wrong password', async () => {
    const { page, confirm } = await open('abc');

    await confirm(
      { status: 400, statusText: 'Bad Request' },
      { errors: [{ field: 'password', code: 'wrong' }] },
    );

    const alert = page.querySelector('[role=alert]')!;
    expect(alert.id).toBe('password-error');
    expect(alert.textContent).toContain('Mot de passe incorrect');
    expect(page.querySelector('a[href="/inscription"]')).not.toBeNull();
    expect(await confirm({ status: 204, statusText: 'No Content' })).toContain('compte est activé');
  });

  it('tells when too many passwords were tried', async () => {
    const { page, confirm } = await open('abc');

    await confirm({ status: 429, statusText: 'Too Many Requests' });

    expect(page.querySelector('#password-error')!.textContent).toContain('Trop de tentatives');
  });

  it('confirms the address', async () => {
    const { confirm } = await open('abc');

    expect(await confirm({ status: 204, statusText: 'No Content' })).toContain('compte est activé');
  });

  it('offers a new link when the link is expired or used', async () => {
    const { confirm } = await open('abc');

    expect(await confirm({ status: 410, statusText: 'Gone' })).toContain(
      'Demandez un nouveau lien',
    );
  });

  it('treats a link without token as invalid', async () => {
    const { confirm } = await open(undefined);

    expect(await confirm()).toContain("Ce lien n'est plus valable");
  });

  it('reports an unavailable service', async () => {
    const { page, confirm } = await open('abc');

    expect(await confirm({ status: 503, statusText: 'Service Unavailable' })).toContain(
      'momentanément indisponible',
    );
    expect(page.querySelector('input')!.value).toBe('Tribune-Nord7');
  });
});
