import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Location } from '@angular/common';
import { provideLocationMocks } from '@angular/common/testing';
import { Router, TitleStrategy, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Session } from '../account/session';
import { routes } from '../app.routes';
import { PageTitleStrategy } from '../shell/page-title-strategy';
import { ShellNotice } from '../shell/shell-notice';

describe('ReportForm', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;
  let page: HTMLElement;

  const STADIUM = '/stades/san-siro';
  const FORM = `${STADIUM}/avis/r1/signalement`;
  const sanSiro = {
    id: 's1',
    slug: 'san-siro',
    name: 'San Siro',
    city: 'Milan',
    country: 'Italie',
    clubs: [],
    capacity: null,
    photo: null,
  };
  const review = {
    id: 'r1',
    author: 'ogcn_06',
    visitedOn: '2026-11-09',
    publishedAt: '2026-11-12T10:00:00Z',
    rating: 4.3,
    ratings: [],
    totalCost: 82,
    transport: null,
    comment: '<b>Copié</b> ailleurs',
    demo: false,
    photos: [],
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(routes, withComponentInputBinding()),
        provideLocationMocks(),
        { provide: TitleStrategy, useClass: PageTitleStrategy },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    harness.fixture.nativeElement.remove();
  });

  const text = (element: Element | null | undefined) =>
    element?.textContent?.replace(/\s+/g, ' ').trim();

  async function pause() {
    for (let round = 0; round < 4; round++) {
      await new Promise((resolve) => setTimeout(resolve));
    }
  }

  async function settle() {
    for (let round = 0; round < 3; round++) {
      await new Promise((resolve) => setTimeout(resolve));
      await harness.fixture.whenStable();
    }
  }

  const session = (pseudo: string | null) =>
    http
      .expectOne('api/session')
      .flush(
        pseudo && { pseudo, role: 'MEMBER', secondFactor: false },
        pseudo ? {} : { status: 204, statusText: 'No Content' },
      );
  const reading = () => http.expectOne('api/stadiums/s1/reviews/r1');

  async function start(pseudo: string | null = 'Julien') {
    void TestBed.inject(Session).load();
    session(pseudo);
    harness = await RouterTestingHarness.create();
    TestBed.inject(Router).setUpLocationChangeListener();
    page = harness.fixture.nativeElement as HTMLElement;
    document.body.append(page);
  }

  async function goToForm() {
    const navigation = harness.navigateByUrl(FORM);
    await pause();
    http.expectOne('api/stadiums/san-siro').flush(sanSiro);
    await navigation;
    await pause();
  }

  async function open(shown: object = review, pseudo = 'Julien') {
    await start(pseudo);
    await goToForm();
    reading().flush(shown);
    await settle();
  }

  const button = (name: string) =>
    Array.from(page.querySelectorAll('button')).find((candidate) => text(candidate) === name)!;
  const link = (name: string) =>
    Array.from(page.querySelectorAll('a')).find((candidate) => text(candidate) === name)!;
  const byId = <E extends HTMLElement = HTMLTextAreaElement>(id: string) =>
    page.querySelector<E>(`[id="${id}"]`)!;
  const url = () => TestBed.inject(Router).url;
  const summaryErrors = () =>
    Array.from(page.querySelectorAll('section.error-summary li a')).map(text);
  const outcome = () => page.querySelector<HTMLElement>('[data-outcome]');
  const refusal = () => page.querySelector<HTMLElement>('[data-refusal]');
  const submission = () => http.expectOne({ method: 'POST', url: 'api/reviews/r1/reports' });
  const SEND = 'Envoyer le signalement';

  async function choose(reason: string) {
    byId(`reason-${reason}`).click();
    await settle();
  }

  async function write(details: string) {
    byId('details').value = details;
    byId('details').dispatchEvent(new Event('input'));
    await settle();
  }

  async function click(name: string) {
    button(name).click();
    await pause();
  }

  /** Sends the form, and answers the reading of the session that comes first. */
  async function sendForm(name = SEND) {
    await click(name);
    session('Julien');
    await pause();
  }

  async function arriveOnStadium() {
    await pause();
    http
      .expectOne('api/stadiums/s1/statistics')
      .flush({ reviewCount: 0, rating: null, ratings: [], costs: null });
    http.expectOne('api/stadiums/s1/reviews?page=0').flush({ reviews: [], hasMore: false });
    await settle();
  }

  it('recalls the review', async () => {
    await open();

    expect(document.title).toBe('Signaler un avis · Avis Stades');
    expect(text(page.querySelector('h1'))).toBe('Signaler un avis');
    expect(text(page)).toContain('San Siro');
    const recalled = text(byId('reported-review'))!;
    for (const part of [
      "L'avis concerné",
      'ogcn_06',
      '4,3 sur 5',
      'Visite du 9 novembre 2026',
      '<b>Copié</b> ailleurs',
    ]) {
      expect(recalled).toContain(part);
    }
    expect(page.querySelector('b')).toBeNull();
    expect(text(page)).toContain(
      "Votre pseudo ne sera pas communiqué à l'auteur de l'avis. L'avis reste visible jusqu'à la décision de la modération.",
    );
    expect(text(page)).toContain(
      'En envoyant ce signalement, vous déclarez de bonne foi que ces informations sont exactes.',
    );
    expect(link('Annuler').getAttribute('href')).toBe(STADIUM);
  });

  it('says when the review has no comment and no author any more', async () => {
    await open({ ...review, author: null, comment: null, rating: null });

    expect(text(byId('reported-review'))).toContain('Compte supprimé');
    expect(text(byId('reported-review'))).toContain('Aucun commentaire');
  });

  it('offers the five reasons, none of them chosen', async () => {
    await open();

    const group = page.querySelector('fieldset')!;
    expect(text(group.querySelector('legend'))).toBe(
      'Pourquoi signalez-vous cet avis ? (obligatoire)',
    );
    expect(text(byId('details-hint'))).toBe(
      "N'y donnez pas de données personnelles : elles sont conservées, sans lien avec vous, même si vous supprimez votre compte.",
    );
    const reasons = Array.from(group.querySelectorAll<HTMLInputElement>('input[type=radio]'));
    expect(reasons.map((reason) => text(reason.labels![0]))).toEqual([
      'Faux avis',
      'Propos injurieux',
      'Hors sujet',
      'Données personnelles',
      'Autre',
    ]);
    expect(reasons.some((reason) => reason.checked)).toBe(false);
  });

  it('sends a report and returns to the stadium', async () => {
    await open();
    await choose('OFF_TOPIC');
    await write('  Parle de basket ');

    button(SEND).click();
    button(SEND).click();
    await pause();
    session('Julien');
    await pause();
    expect(text(page.querySelector('[role=status]'))).toBe('Envoi en cours…');
    const request = submission();
    expect(request.request.body).toEqual({ reason: 'OFF_TOPIC', details: 'Parle de basket' });
    request.flush(null, { status: 201, statusText: 'Created' });
    await arriveOnStadium();

    expect(url()).toBe(STADIUM);
    expect(TestBed.inject(ShellNotice).message()).toBe(
      'Votre signalement est transmis à la modération. Un e-mail vous le confirme.',
    );
  });

  it('sends a listed reason without details', async () => {
    await open();
    await choose('FAKE');
    await sendForm();

    const request = submission();
    expect(request.request.body).toEqual({ reason: 'FAKE' });
    request.flush(null, { status: 201, statusText: 'Created' });
    await arriveOnStadium();
  });

  it('links each error to its field', async () => {
    await open();
    await click(SEND);
    await settle();

    expect(document.activeElement).toBe(page.querySelector('section.error-summary'));
    expect(summaryErrors()).toEqual(['Motif : Choisissez un motif.']);
    page.querySelector<HTMLAnchorElement>('section.error-summary a')!.click();
    expect(document.activeElement).toBe(byId('reason-FAKE'));
    expect(page.querySelector('fieldset')!.getAttribute('aria-describedby')).toBe('reason-error');
    expect(text(byId('reason-error'))).toBe('Choisissez un motif.');

    expect(text(byId('details').labels![0])).toBe('Précisions (facultatif)');
    await write('   ');
    await choose('OTHER');
    expect(text(byId('details').labels![0])).toBe('Précisions (obligatoire)');
    await click(SEND);
    await settle();
    expect(summaryErrors()).toEqual(['Précisions : Précisez votre motif.']);
    expect(byId('details').getAttribute('aria-invalid')).toBe('true');
    expect(byId('details').getAttribute('aria-describedby')).toContain('details-error');

    await write('a'.repeat(1001));
    await choose('FAKE');
    expect(byId('details').value).toHaveLength(1001);
    await click(SEND);
    await settle();
    expect(summaryErrors()).toEqual([
      'Précisions : Les précisions ne peuvent pas dépasser 1 000 caractères.',
    ]);
    expect(text(byId('details-count'))).toBe('1 caractère en trop');
  });

  it('shows the errors found by the server', async () => {
    await open();
    await choose('FAKE');
    await write('x');
    await sendForm();
    submission().flush(
      { errors: [{ field: 'details', code: 'invalid' }] },
      { status: 400, statusText: 'Bad Request' },
    );
    await settle();

    expect(summaryErrors()).toEqual([
      'Précisions : Cette valeur a été refusée, vérifiez-la et réessayez.',
    ]);
  });

  function expectNoForm(message: string) {
    expect(text(outcome())).toBe(message);
    expect(page.querySelector('form')).toBeNull();
    expect(link('Retour au stade').getAttribute('href')).toBe(STADIUM);
  }

  it('explains that the review is gone', async () => {
    await start();
    await goToForm();
    expect(text(page.querySelector('[role=status]'))).toBe("Chargement de l'avis…");
    reading().flush(null, { status: 404, statusText: 'Not Found' });
    await settle();

    expectNoForm("Cet avis n'est plus publié.");
  });

  it.each([
    [404, null, "Cet avis n'est plus publié."],
    [
      409,
      { code: 'already-reported' },
      "Vous avez déjà signalé cet avis. La modération va l'examiner.",
    ],
    [409, { code: 'own-review' }, "C'est votre avis : vous ne pouvez pas le signaler."],
  ])('explains meanwhile a refusal %i that no retry can change', async (status, body, message) => {
    await open();
    await choose('FAKE');
    await sendForm();
    submission().flush(body, { status, statusText: 'Refused' });
    await settle();

    expectNoForm(message);
    expect(document.activeElement).toBe(outcome());
  });

  it("refuses one's own review", async () => {
    await open({ ...review, author: 'JULIEN' });

    expectNoForm("C'est votre avis : vous ne pouvez pas le signaler.");
  });

  it('tries to read the review again after a failure', async () => {
    await start();
    await goToForm();
    reading().flush(null, { status: 503, statusText: 'Unavailable' });
    await settle();

    expect(text(page.querySelector('[role=alert]'))).toBe("L'avis n'a pas pu être chargé.");
    await click('Réessayer');
    reading().flush(review);
    await settle();
    expect(page.querySelector('form')).not.toBeNull();
    expect(document.activeElement).toBe(page.querySelector('h1'));
  });

  it('keeps the entry after a failure', async () => {
    await open();
    await choose('FAKE');
    await write('Copié');
    await sendForm();
    submission().flush(null, { status: 503, statusText: 'Unavailable' });
    await settle();

    expect(text(refusal())).toBe(
      "Votre signalement n'a pas pu être envoyé. Votre saisie est conservée : réessayez dans quelques instants.",
    );
    expect(document.activeElement).toBe(refusal());
    expect(byId('details').value).toBe('Copié');
    await sendForm('Réessayer');
    submission().flush(null, { status: 201, statusText: 'Created' });
    await arriveOnStadium();
  });

  it('asks to wait after too many reports', async () => {
    await open();
    await choose('FAKE');
    await sendForm();
    submission().flush(null, { status: 429, statusText: 'Too Many Requests' });
    await settle();

    expect(text(refusal())).toBe(
      'Vous avez envoyé beaucoup de signalements en peu de temps. Réessayez dans une heure.',
    );
  });

  it('asks to sign in again', async () => {
    await open();
    await choose('FAKE');
    await click(SEND);
    session(null);
    await settle();

    expect(text(refusal())).toContain(
      'Votre session a expiré. Votre saisie est conservée : connectez-vous dans un nouvel onglet, puis réessayez.',
    );
    expect(document.activeElement).toBe(refusal());
    const signIn = refusal()!.querySelector('a')!;
    expect(text(signIn)).toBe('Se connecter (nouvel onglet)');
    expect(signIn.target).toBe('_blank');
    await sendForm('Réessayer');
    submission().flush(null, { status: 201, statusText: 'Created' });
    await arriveOnStadium();
    expect(TestBed.inject(Session).user()?.pseudo).toBe('Julien');
  });

  it('asks to sign in again when the session ends just before the report', async () => {
    await open();
    await choose('FAKE');
    await sendForm();
    submission().flush(null, { status: 403, statusText: 'Forbidden' });
    await pause();
    session(null);
    await settle();

    expect(text(refusal())).toContain('Votre session a expiré.');
  });

  it('does not take a network failure for the end of the session', async () => {
    await open();
    await choose('FAKE');
    await click(SEND);
    http.expectOne('api/session').error(new ProgressEvent('error'));
    await settle();

    expect(text(refusal())).toContain("Votre signalement n'a pas pu être envoyé.");
  });

  it('leaves the user where they went while the report was on its way', async () => {
    await open();
    await choose('FAKE');
    await sendForm();
    const request = submission();
    await harness.navigateByUrl('/conditions-utilisation');

    request.flush(null, { status: 201, statusText: 'Created' });
    await settle();

    expect(url()).toBe('/conditions-utilisation');
    expect(TestBed.inject(ShellNotice).message()).toContain('Votre signalement est transmis');
  });

  it('stays quiet when the report fails after the page is left', async () => {
    await open();
    await choose('FAKE');
    await sendForm();
    const request = submission();
    await harness.navigateByUrl('/conditions-utilisation');

    request.flush(null, { status: 503, statusText: 'Unavailable' });
    await settle();

    expect(url()).toBe('/conditions-utilisation');
  });

  it.each([400, 404])('explains a review that cannot be found (%i)', async (status) => {
    await start();
    await goToForm();
    reading().flush(null, { status, statusText: 'Error' });
    await settle();

    expectNoForm("Cet avis n'est plus publié.");
  });

  it('leaves no form behind', async () => {
    await start();
    await harness.navigateByUrl('/conditions-utilisation');
    await goToForm();
    reading().flush(review);
    await settle();
    await choose('FAKE');
    await sendForm();
    submission().flush(null, { status: 201, statusText: 'Created' });
    await arriveOnStadium();

    TestBed.inject(Location).back();
    await settle();

    expect(url()).toBe('/conditions-utilisation');
  });

  it('sends a visitor to sign in first', async () => {
    await start(null);
    const navigation = harness.navigateByUrl(FORM);
    await navigation;

    expect(url()).toBe(`/connexion?retour=${encodeURIComponent(FORM)}`);
  });
});
