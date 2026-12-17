import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { SecondFactorChallenge } from './second-factor-challenge';

describe('SecondFactorChallenge', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [SecondFactorChallenge],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
    document.body.innerHTML = '';
  });

  async function render(space: 'moderation' | 'administration' = 'moderation') {
    const fixture = TestBed.createComponent(SecondFactorChallenge);
    fixture.componentRef.setInput('space', space);
    let confirmations = 0;
    fixture.componentInstance.confirmed.subscribe(() => confirmations++);
    document.body.appendChild(fixture.nativeElement);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const settle = async () => {
      for (let round = 0; round < 3; round++) {
        await new Promise((resolve) => setTimeout(resolve));
        await fixture.whenStable();
      }
    };
    const button = (label: string) =>
      [...page.querySelectorAll<HTMLButtonElement>('button')].find(
        (candidate) => candidate.textContent?.trim() === label,
      );
    const click = async (label: string) => {
      button(label)!.click();
      await settle();
    };
    const sendCode = async (maskedEmail = 's•••@example.org') => {
      await click("M'envoyer un code");
      http
        .expectOne({ method: 'POST', url: 'api/session/code' })
        .flush({ maskedEmail, expiresAt: new Date(Date.now() + 5 * 60_000).toISOString() });
      await settle();
    };
    const field = () => page.querySelector<HTMLInputElement>('#one-time-code')!;
    const type = async (value: string) => {
      field().value = value;
      field().dispatchEvent(new Event('input'));
      await fixture.whenStable();
    };
    const feedback = () => page.querySelector<HTMLElement>('#code-feedback');
    return {
      page,
      settle,
      button,
      click,
      sendCode,
      field,
      type,
      feedback,
      confirmations: () => confirmations,
    };
  }

  it('sendsACodeOnRequestAndShowsTheMaskedAddress', async () => {
    const { page, sendCode, field, type, click, settle, confirmations } = await render();

    expect(page.querySelector('h1')!.textContent?.trim()).toBe('Confirmez votre connexion');
    expect(page.textContent).toContain(
      "L'espace modération demande un code à usage unique, envoyé à votre adresse e-mail.",
    );
    expect(page.querySelector('#one-time-code')).toBeNull();

    await sendCode();

    expect(page.textContent).toContain(
      'Nous avons envoyé un code à 6 chiffres à s•••@example.org. Il expire dans 5 minutes.',
    );
    expect(page.querySelector('label[for=one-time-code]')!.textContent?.trim()).toBe(
      'Code reçu par e-mail',
    );
    expect(field().getAttribute('inputmode')).toBe('numeric');
    expect(field().getAttribute('autocomplete')).toBe('one-time-code');
    expect(document.activeElement).toBe(field());

    await type('482913');
    await click('Valider');
    const verification = http.expectOne({ method: 'POST', url: 'api/session/code/verification' });
    expect(verification.request.body).toEqual({ code: '482913' });
    verification.flush({ pseudo: 'Sophie', role: 'MODERATOR', secondFactor: true });
    await settle();

    expect(confirmations()).toBe(1);
  });

  it('explains the administration space in its own words', async () => {
    const { page } = await render('administration');

    expect(page.textContent).toContain(
      "L'administration demande un code à usage unique, envoyé à votre adresse e-mail.",
    );
  });

  it('stripsSpacesFromAPastedCode', async () => {
    const { sendCode, type, field, click } = await render();
    await sendCode();

    await type(' 482 913 ');

    expect(field().value).toBe('482913');
    await click('Valider');
    expect(
      http.expectOne({ method: 'POST', url: 'api/session/code/verification' }).request.body,
    ).toEqual({ code: '482913' });
  });

  it('asksForSixDigitsBeforeSending', async () => {
    const { sendCode, type, field, click, feedback } = await render();
    await sendCode();

    await type('4829');
    await click('Valider');

    http.expectNone('api/session/code/verification');
    expect(feedback()!.textContent).toContain('Saisissez les 6 chiffres du code.');
    expect(field().getAttribute('aria-invalid')).toBe('true');
    expect(field().getAttribute('aria-describedby')).toContain('code-feedback');
  });

  it('reportsWrongCodesWithRemainingAttempts', async () => {
    const { sendCode, type, click, settle, feedback } = await render();
    await sendCode();

    await type('000000');
    await click('Valider');
    http
      .expectOne('api/session/code/verification')
      .flush(
        { code: 'invalid-code', remainingAttempts: 4 },
        { status: 400, statusText: 'Bad Request' },
      );
    await settle();
    expect(feedback()!.textContent).toContain('Code incorrect. Il vous reste 4 essais.');

    await click('Valider');
    http
      .expectOne('api/session/code/verification')
      .flush(
        { code: 'invalid-code', remainingAttempts: 1 },
        { status: 400, statusText: 'Bad Request' },
      );
    await settle();
    expect(feedback()!.textContent).toContain('Code incorrect. Il vous reste 1 essai.');
  });

  it('offersANewCodeWhenTheCodeHasExpired', async () => {
    const { page, sendCode, type, click, settle, feedback, field } = await render();
    await sendCode();

    await type('482913');
    await click('Valider');
    http
      .expectOne('api/session/code/verification')
      .flush({ code: 'code-expired' }, { status: 400, statusText: 'Bad Request' });
    await settle();

    expect(feedback()!.textContent).toContain(
      "Ce code a expiré ou n'est plus valable. Demandez un nouveau code.",
    );
    await click('Demander un nouveau code');
    http.expectOne({ method: 'POST', url: 'api/session/code' }).flush({
      maskedEmail: 's•••@example.org',
      expiresAt: new Date(Date.now() + 5 * 60_000).toISOString(),
    });
    await settle();

    expect(feedback()).toBeNull();
    expect(field().value).toBe('');
    expect(document.activeElement).toBe(field());
    expect(page.textContent).toContain('Il expire dans 5 minutes.');
  });

  it('announces the end of the five minutes without taking the focus from the field', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'] });
    const { page, sendCode, settle, feedback, button, field } = await render();
    await sendCode();
    const expired = "Ce code a expiré ou n'est plus valable. Demandez un nouveau code.";
    expect(page.querySelector('[role=alert]')!.textContent?.trim()).toBe('');

    vi.advanceTimersByTime(5 * 60_000);
    await settle();

    expect(feedback()!.textContent).toContain(expired);
    expect(page.querySelector('[role=alert]')!.textContent?.trim()).toBe(expired);
    expect(document.activeElement).toBe(field());
    expect(button('Demander un nouveau code')).toBeDefined();
  });

  it('keeps a later message once the expiry has been announced', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'] });
    const { sendCode, settle, feedback, click } = await render();
    await sendCode();
    vi.advanceTimersByTime(5 * 60_000);
    await settle();

    await click('Demander un nouveau code');
    http.expectOne({ method: 'POST', url: 'api/session/code' }).flush(null, {
      status: 429,
      statusText: 'Too Many Requests',
      headers: { 'Retry-After': '600' },
    });
    await settle();
    vi.advanceTimersByTime(2_000);
    await settle();

    expect(feedback()!.textContent).toContain(
      'Trop de demandes de code. Réessayez dans 10 minutes.',
    );
  });

  it('marks the code field as required', async () => {
    const { sendCode, field } = await render();
    await sendCode();

    expect(field().getAttribute('aria-required')).toBe('true');
  });

  it('lets the page move the focus to its heading', async () => {
    const fixture = TestBed.createComponent(SecondFactorChallenge);
    fixture.componentRef.setInput('space', 'moderation');
    document.body.appendChild(fixture.nativeElement);
    await fixture.whenStable();

    fixture.componentInstance.focusHeading();

    expect(document.activeElement).toBe(fixture.nativeElement.querySelector('h1'));
  });

  it('waitsSixtySecondsBeforeOfferingToResend', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'] });
    const { page, sendCode, settle, button } = await render();
    await sendCode();

    expect(page.textContent).toContain('Pas reçu ? Renvoyer le code dans 1:00');
    expect(button('Renvoyer le code')).toBeUndefined();
    const countdown = [...page.querySelectorAll('p')].find((paragraph) =>
      paragraph.textContent?.includes('Pas reçu ?'),
    )!;
    expect(countdown.closest('[aria-live],[role=status]')).toBeNull();

    vi.advanceTimersByTime(18_000);
    await settle();
    expect(page.textContent).toContain('Renvoyer le code dans 0:42');

    vi.advanceTimersByTime(42_000);
    await settle();
    expect(button('Renvoyer le code')).toBeDefined();
    expect(button('Renvoyer le code')!.classList).toContain('btn-secondary');
  });

  it('reportsTooManyCodeRequests', async () => {
    const { click, settle, feedback } = await render();

    await click("M'envoyer un code");
    http.expectOne({ method: 'POST', url: 'api/session/code' }).flush(null, {
      status: 429,
      statusText: 'Too Many Requests',
      headers: { 'Retry-After': '45' },
    });
    await settle();

    expect(feedback()!.textContent).toContain(
      'Trop de demandes de code. Réessayez dans 45 secondes.',
    );
  });

  it('counts a day-long lock in hours', async () => {
    const { click, settle, feedback } = await render();

    await click("M'envoyer un code");
    http.expectOne({ method: 'POST', url: 'api/session/code' }).flush(null, {
      status: 429,
      statusText: 'Too Many Requests',
      headers: { 'Retry-After': '82620' },
    });
    await settle();

    expect(feedback()!.textContent).toContain(
      'Trop de demandes de code. Réessayez dans 23 heures.',
    );
  });

  it('focusesEachError', async () => {
    const { sendCode, type, click, settle, feedback } = await render();
    await sendCode();

    await type('12');
    await click('Valider');
    expect(document.activeElement).toBe(feedback());

    await type('000000');
    await click('Valider');
    http
      .expectOne('api/session/code/verification')
      .flush(
        { code: 'invalid-code', remainingAttempts: 3 },
        { status: 400, statusText: 'Bad Request' },
      );
    await settle();
    expect(document.activeElement).toBe(feedback());
    expect(feedback()!.getAttribute('tabindex')).toBe('-1');

    await click('Valider');
    http
      .expectOne('api/session/code/verification')
      .flush(null, { status: 500, statusText: 'Server Error' });
    await settle();
    expect(feedback()!.textContent).toContain(
      'Le service est momentanément indisponible. Réessayez dans quelques instants.',
    );
    expect(document.activeElement).toBe(feedback());
  });

  it('ignores a second click while the code is being checked', async () => {
    const { sendCode, type, click } = await render();
    await sendCode();
    await type('482913');

    await click('Valider');
    await click('Valider');

    expect(http.match('api/session/code/verification')).toHaveLength(1);
  });
});
