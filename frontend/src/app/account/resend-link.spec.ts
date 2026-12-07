import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ResendLink } from './resend-link';

describe('ResendLink', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ResendLink],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function submitWith(email: string) {
    const fixture = TestBed.createComponent(ResendLink);
    document.body.appendChild(fixture.nativeElement);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const input = page.querySelector<HTMLInputElement>('#email')!;
    input.value = email;
    input.dispatchEvent(new Event('input'));
    page.querySelector<HTMLButtonElement>('button[type=submit]')!.click();
    await fixture.whenStable();
    const settle = async () => {
      await new Promise((resolve) => setTimeout(resolve));
      await fixture.whenStable();
      fixture.detectChanges();
    };
    return { page, settle };
  }

  it('answers the same way whether or not the address has an account', async () => {
    const { page, settle } = await submitWith('julien@example.org');

    const request = http.expectOne('api/accounts/verification-links');
    expect(request.request.body).toEqual({ email: 'julien@example.org' });
    request.flush(null, { status: 202, statusText: 'Accepted' });
    await settle();
    await settle();

    expect(page.querySelector('[role=status]')!.textContent).toContain('Si un compte non confirmé');
  });

  it('does not call the API with an invalid address', async () => {
    const { page, settle } = await submitWith('julien');
    await settle();
    await settle();

    expect(page.querySelector('#email-error')!.textContent).toContain('adresse e-mail valide');
    const summary = page.querySelector<HTMLElement>('section[aria-labelledby=feedback-title]')!;
    expect(summary.textContent).toContain('adresse e-mail valide');
    expect(document.activeElement).toBe(summary);
  });

  it('explains a refused request', async () => {
    const { page, settle } = await submitWith('julien@example.org');

    http
      .expectOne('api/accounts/verification-links')
      .flush(null, { status: 429, statusText: 'Too Many Requests' });
    await settle();
    await settle();

    expect(page.querySelector('section[aria-labelledby=feedback-title]')!.textContent).toContain(
      'Trop de tentatives',
    );
  });
});
