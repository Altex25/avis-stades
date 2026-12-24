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
    const confirm = async (answer?: { status: number; statusText: string }) => {
      page.querySelector<HTMLButtonElement>('button')!.click();
      if (answer) {
        const request = http.expectOne('api/accounts/verifications');
        expect(request.request.body).toEqual({ token });
        request.flush(null, answer);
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
    const { confirm } = await open('abc');

    expect(await confirm({ status: 503, statusText: 'Service Unavailable' })).toContain(
      'momentanément indisponible',
    );
  });
});
