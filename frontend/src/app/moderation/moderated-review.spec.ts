import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Session } from '../account/session';
import { ShellNotice } from '../shell/shell-notice';
import { ReviewFile } from './moderation-api';
import { ModeratedReview } from './moderated-review';

@Component({ template: '<h1>Autre page</h1>' })
class OtherPage {}

describe('ModeratedReview', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;
  let page: HTMLElement;

  const file = (changes: Partial<ReviewFile> = {}): ReviewFile => ({
    review: {
      id: 'r1',
      author: 'Marc62',
      visitedOn: '2026-11-09',
      publishedAt: '2026-11-12T10:00:00Z',
      rating: 1.5,
      ratings: [
        { criterion: 'ATMOSPHERE', value: 1 },
        { criterion: 'ACCESS', value: 2 },
      ],
      totalCost: 42.5,
      transport: 'TRAIN',
      comment: 'Le personnel est <b>nul</b>.',
      demo: false,
      photos: [],
      hidden: false,
    },
    stadium: 'San Siro',
    own: false,
    pendingReports: 4,
    reasons: [
      { reason: 'OFFENSIVE', count: 3, details: ['Attaque le personnel', 'Insultes'] },
      { reason: 'OFF_TOPIC', count: 1, details: [] },
    ],
    decisions: [],
    ...changes,
  });

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(
          [
            { path: 'moderation', component: OtherPage },
            { path: 'ailleurs', component: OtherPage },
            { path: 'moderation/avis/:reviewId', component: ModeratedReview },
          ],
          withComponentInputBinding(),
        ),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    page.remove();
  });

  const text = (element: Element | null | undefined) =>
    element?.textContent?.replace(/\s+/g, ' ').trim();

  async function settle() {
    for (let round = 0; round < 3; round++) {
      await new Promise((resolve) => setTimeout(resolve));
      await harness.fixture.whenStable();
    }
  }

  const reading = () => http.expectOne('api/moderation/reviews/r1');
  const deciding = () =>
    http.expectOne({ method: 'POST', url: 'api/moderation/reviews/r1/decisions' });

  async function open(shown: ReviewFile | null = file(), status = 200) {
    harness = await RouterTestingHarness.create();
    page = harness.fixture.nativeElement;
    document.body.append(page);
    await harness.navigateByUrl('/moderation/avis/r1');
    reading().flush(shown, status === 200 ? {} : { status, statusText: 'Error' });
    await settle();
  }

  const button = (name: string) =>
    Array.from(page.querySelectorAll('button')).find((candidate) => text(candidate) === name)!;
  const byId = <E extends HTMLElement = HTMLElement>(id: string) =>
    page.querySelector<E>(`[id="${id}"]`)!;
  const refusal = () => page.querySelector<HTMLElement>('[data-refusal]');
  const errors = () => Array.from(page.querySelectorAll('section.error-summary li a')).map(text);
  const url = () => TestBed.inject(Router).url;

  async function click(name: string) {
    button(name).click();
    await new Promise((resolve) => setTimeout(resolve));
    await new Promise((resolve) => setTimeout(resolve));
  }

  async function write(statement: string) {
    const field = byId<HTMLTextAreaElement>('statement');
    field.value = statement;
    field.dispatchEvent(new Event('input'));
    await settle();
  }

  async function accept() {
    deciding().flush(null, { status: 204, statusText: 'No Content' });
    await settle();
  }

  it('shows the whole review and its reports', async () => {
    await open();

    expect(Array.from(page.querySelectorAll('h2')).map(text)).toEqual([
      'Avis de Marc62 sur San Siro',
      '4 signalements en cours',
      'Votre décision',
    ]);
    for (const part of [
      '1,5 sur 5',
      'Visite du 9 novembre 2026',
      'Le personnel est <b>nul</b>.',
      'Ambiance : 1 sur 5',
      'Déplacement : 42,50',
      'Transport : train',
      'Propos injurieux × 3',
      '« Attaque le personnel »',
      'Hors sujet × 1',
    ]) {
      expect(text(page)).toContain(part);
    }
    expect(page.querySelector('b')).toBeNull();
    expect(byId<HTMLSelectElement>('ground').value).toBe('OFFENSIVE');
    expect(text(byId('statement-hint'))).toBe(
      "Envoyée à l'auteur si vous masquez ou rétablissez l'avis. N'y dites pas qui a signalé.",
    );
    expect(button("Rétablir l'avis")).toBeUndefined();
    expect(text(page)).not.toContain('Avis de démonstration');
    expect(text(page.querySelector('label[for=statement]'))).toBe(
      'Motivation (obligatoire pour masquer, facultative pour garder)',
    );
  });

  it('shows the photos to the moderators', async () => {
    const photo = { id: 'p1', description: 'La tribune', width: 8, height: 6, thumbnail: null };
    await open(file({ review: { ...file().review, photos: [photo] } }));

    const thumbnail = page.querySelector('app-review-photos button')!;
    expect(thumbnail.getAttribute('aria-label')).toBe('Agrandir la photo 1 : La tribune');
  });

  it('tells a demo review', async () => {
    await open(file({ review: { ...file().review, demo: true, transport: null } }));

    expect(text(page)).toContain('Avis de démonstration');
    expect(text(page)).not.toContain('Transport');
  });

  it('reads well without author nor comment, and with a single report', async () => {
    const { review } = file();
    await open(
      file({ review: { ...review, author: null, comment: null, rating: null }, pendingReports: 1 }),
    );

    expect(text(page.querySelector('h2'))).toBe("Avis d'un compte supprimé sur San Siro");
    expect(text(page)).toContain('Sans commentaire');
    expect(text(page)).toContain('1 signalement en cours');
  });

  it('keeps a review in one click', async () => {
    await open();
    button("Garder l'avis").click();
    await click("Garder l'avis");

    const request = deciding();
    expect(request.request.body).toEqual({
      outcome: 'KEPT',
      pendingReports: 4,
      lastDecision: null,
    });
    request.flush(null, { status: 204, statusText: 'No Content' });
    await settle();

    expect(url()).toBe('/moderation');
    expect(TestBed.inject(ShellNotice).message()).toBe(
      "L'avis reste en ligne. Les personnes qui l'ont signalé sont prévenues.",
    );
  });

  it('asks why before hiding', async () => {
    await open();
    await click("Masquer l'avis");
    await settle();

    expect(errors()).toEqual(['Motivation : Expliquez votre décision.']);
    expect(document.activeElement).toBe(page.querySelector('section.error-summary'));
    page.querySelector<HTMLAnchorElement>('section.error-summary a')!.click();
    expect(document.activeElement).toBe(byId('statement'));
    expect(byId('statement').getAttribute('aria-invalid')).toBe('true');
    expect(byId('statement').getAttribute('aria-describedby')).toContain('statement-error');

    await write(' Insulte le personnel. ');
    byId<HTMLSelectElement>('ground').value = 'PERSONAL_DATA';
    byId('ground').dispatchEvent(new Event('change'));
    byId('ground').dispatchEvent(new Event('input'));
    await click("Masquer l'avis");
    const request = deciding();
    expect(request.request.body).toEqual({
      outcome: 'HIDDEN',
      ground: 'PERSONAL_DATA',
      statement: 'Insulte le personnel.',
      pendingReports: 4,
      lastDecision: null,
    });
    request.flush(null, { status: 204, statusText: 'No Content' });
    await settle();
    expect(TestBed.inject(ShellNotice).message()).toBe(
      "L'avis est masqué. Son auteur et les personnes qui l'ont signalé sont prévenus.",
    );
  });

  it('limits the statement', async () => {
    await open();
    await write('a'.repeat(1001));
    await click("Garder l'avis");
    await settle();

    expect(errors()).toEqual(['Motivation : La motivation ne peut pas dépasser 1 000 caractères.']);
  });

  const hidden = () =>
    file({
      review: { ...file().review, hidden: true },
      pendingReports: 0,
      reasons: [],
      decisions: [
        {
          id: 'd1',
          reviewId: 'r1',
          stadium: 'San Siro',
          outcome: 'HIDDEN',
          ground: 'FAKE',
          statement: 'Jamais venu',
          moderator: 'Sophie',
          erased: false,
          decidedAt: '2026-12-26T09:15:00Z',
        },
      ],
    });

  it('restores a hidden review', async () => {
    await open(hidden());

    expect(text(page)).toContain('Cet avis est masqué depuis le 26 décembre 2026.');
    expect(Array.from(page.querySelectorAll('h2')).map(text)).toContain('Décisions précédentes');
    expect(text(page)).toContain('Masqué · faux avis');
    expect(text(page)).toContain('Jamais venu');
    expect(button("Masquer l'avis")).toBeUndefined();
    expect(byId('ground')).toBeNull();
    expect(text(page.querySelector('label[for=statement]'))).toBe('Motivation (obligatoire)');

    await click("Rétablir l'avis");
    await settle();
    expect(errors()).toEqual(['Motivation : Expliquez votre décision.']);
    await write('Billet fourni');
    await click("Rétablir l'avis");
    const request = deciding();
    expect(request.request.body).toEqual({
      outcome: 'RESTORED',
      statement: 'Billet fourni',
      pendingReports: 0,
      lastDecision: 'd1',
    });
    request.flush(null, { status: 204, statusText: 'No Content' });
    await settle();
    expect(TestBed.inject(ShellNotice).message()).toBe(
      "L'avis est de nouveau en ligne. Son auteur est prévenu.",
    );
  });

  it('offers no decision when there is nothing to decide', async () => {
    await open(file({ pendingReports: 0, reasons: [] }));

    expect(text(page)).toContain("Aucun signalement en cours : il n'y a rien à décider.");
    expect(page.querySelector('textarea')).toBeNull();
  });

  it("lets nobody decide about one's own review", async () => {
    await open(file({ own: true }));

    expect(text(page)).toContain("C'est votre avis : un autre membre de l'équipe doit décider.");
    expect(page.querySelector('textarea')).toBeNull();
  });

  it('shows what changed and keeps the statement', async () => {
    await open();
    await write('Insulte le personnel.');
    await click("Masquer l'avis");
    deciding().flush({ code: 'outdated' }, { status: 409, statusText: 'Conflict' });
    await new Promise((resolve) => setTimeout(resolve));
    reading().flush(file({ pendingReports: 5 }));
    await settle();

    expect(text(refusal())).toBe(
      'La situation a changé pendant votre lecture. Relisez les signalements et les décisions ci-dessous avant de décider.',
    );
    expect(document.activeElement).toBe(refusal());
    expect(text(page)).toContain('5 signalements en cours');
    expect(byId<HTMLTextAreaElement>('statement').value).toBe('Insulte le personnel.');

    await click("Masquer l'avis");
    const request = deciding();
    expect(request.request.body.pendingReports).toBe(5);
    request.flush(null, { status: 204, statusText: 'No Content' });
    await settle();
  });

  it('shows the decision of a colleague', async () => {
    await open();
    await write('Insulte le personnel.');
    await click("Masquer l'avis");
    deciding().flush({ code: 'outdated' }, { status: 409, statusText: 'Conflict' });
    await new Promise((resolve) => setTimeout(resolve));
    reading().flush(hidden());
    await settle();

    expect(text(refusal())).toContain('La situation a changé');
    expect(text(page)).toContain('par Sophie');
    expect(button("Rétablir l'avis")).toBeDefined();
  });

  it('explains that the review no longer exists', async () => {
    await open(null, 404);
    expect(text(page)).toContain("Cet avis n'existe plus : il a été supprimé.");
    expect(page.querySelector('textarea')).toBeNull();
  });

  it('explains meanwhile that the review no longer exists', async () => {
    await open();
    await click("Garder l'avis");
    deciding().flush(null, { status: 404, statusText: 'Not Found' });
    await settle();

    expect(text(document.activeElement)).toBe("Cet avis n'existe plus : il a été supprimé.");
    expect(page.querySelector('textarea')).toBeNull();
  });

  it('keeps the statement after a failure', async () => {
    await open();
    await write('Insulte le personnel.');
    await click("Masquer l'avis");
    deciding().flush(null, { status: 503, statusText: 'Unavailable' });
    await settle();

    expect(text(refusal())).toBe(
      "Votre décision n'a pas pu être enregistrée. Votre motivation est conservée : réessayez dans quelques instants.",
    );
    expect(document.activeElement).toBe(refusal());
    await click("Masquer l'avis");
    await accept();
    expect(url()).toBe('/moderation');
  });

  it.each([401, 403])('asks to sign in again after a refusal %i', async (status) => {
    await open();
    await write('Insulte le personnel.');
    await click("Masquer l'avis");
    deciding().flush(null, { status, statusText: 'Refused' });
    await settle();

    expect(text(refusal())).toContain(
      'Votre session a expiré. Votre motivation est conservée : connectez-vous dans un nouvel onglet, puis réessayez.',
    );
    const link = refusal()!.querySelector('a')!;
    expect(text(link)).toBe('Se connecter (nouvel onglet)');
    expect(link.getAttribute('href')).toBe('connexion?retour=/moderation');
    expect(byId<HTMLTextAreaElement>('statement').value).toBe('Insulte le personnel.');
  });

  it('shows the errors found by the server', async () => {
    await open();
    await write('x');
    await click("Masquer l'avis");
    deciding().flush(
      { errors: [{ field: 'statement', code: 'invalid' }] },
      { status: 400, statusText: 'Bad Request' },
    );
    await settle();

    expect(errors()).toEqual([
      'Motivation : Cette valeur a été refusée, vérifiez-la et réessayez.',
    ]);
  });

  it('leaves the moderator where they went meanwhile', async () => {
    await open();
    await click("Garder l'avis");
    const request = deciding();
    await harness.navigateByUrl('/ailleurs');
    request.flush(null, { status: 204, statusText: 'No Content' });
    await settle();

    expect(url()).toBe('/ailleurs');
    expect(TestBed.inject(ShellNotice).message()).toContain("L'avis reste en ligne.");
  });

  it('tries to read the review again after a failure', async () => {
    await open(null, 503);
    expect(text(page.querySelector('[role=alert]'))).toBe("L'avis n'a pas pu être chargé.");

    await click('Réessayer');
    reading().flush(file());
    await settle();
    expect(document.activeElement).toBe(page.querySelector('h2'));
  });

  it.each([
    ['ADMIN', false, true],
    ['ADMIN', true, false],
    ['MODERATOR', false, false],
  ])('offers the deletion to administrators (%s, own: %s)', async (role, own, offered) => {
    const loading = TestBed.inject(Session).load();
    http.expectOne('api/session').flush({ pseudo: 'Karim', role, secondFactor: true });
    await loading;
    await open(file({ own }));

    const link = page.querySelector('a[href="/administration/avis/r1/suppression"]');
    expect(text(link)).toBe(offered ? 'Supprimer définitivement…' : undefined);
  });
});
