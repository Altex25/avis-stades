import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { leaveGuard } from '../shell/leave-guard';
import { ShellNotice } from '../shell/shell-notice';
import { AdminReview } from './admin-api';
import { ReviewRemoval } from './review-removal';

@Component({ template: '<h1>Autre page</h1>' })
class OtherPage {}

describe('ReviewRemoval', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;
  let page: HTMLElement;

  const shown = (changes: Partial<AdminReview> = {}, hidden = false): AdminReview => ({
    review: {
      id: 'r1',
      author: 'Marc62',
      visitedOn: '2026-11-09',
      publishedAt: '2026-11-12T10:00:00Z',
      rating: 1.5,
      ratings: [{ criterion: 'ACCESS', value: 2 }],
      totalCost: 42.5,
      transport: 'TRAIN',
      comment: 'Le personnel est <b>nul</b>.',
      demo: false,
      photos: [{ id: 'p1', description: 'Tribune', width: 80, height: 60, thumbnail: null }],
      hidden,
    },
    stadium: { slug: 'san-siro', name: 'San Siro' },
    own: false,
    pendingReports: 0,
    ...changes,
  });

  beforeEach(() => {
    HTMLDialogElement.prototype.showModal = function () {
      this.open = true;
    };
    HTMLDialogElement.prototype.close = function (value?: string) {
      this.open = false;
      this.returnValue = value ?? this.returnValue;
      this.dispatchEvent(new Event('close'));
    };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(
          [
            { path: 'stades/:slug', component: OtherPage },
            { path: 'ailleurs', component: OtherPage },
            {
              path: 'administration/avis/:reviewId/suppression',
              component: ReviewRemoval,
              canDeactivate: [leaveGuard],
            },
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
    element?.textContent?.replace(/\s+/g, ' ').trim() ?? '';

  async function settle() {
    for (let round = 0; round < 4; round++) {
      await new Promise((resolve) => setTimeout(resolve));
      await harness.fixture.whenStable();
    }
  }

  async function open(answer: AdminReview | null = shown(), status = 200) {
    harness = await RouterTestingHarness.create();
    page = harness.fixture.nativeElement;
    document.body.append(page);
    await harness.navigateByUrl('/administration/avis/r1/suppression');
    http
      .expectOne('api/admin/reviews/r1')
      .flush(answer, status === 200 ? {} : { status, statusText: 'Error' });
    await settle();
  }

  const byId = <E extends HTMLElement = HTMLElement>(id: string) =>
    page.querySelector<E>(`[id="${id}"]`)!;
  const button = (name: string, within: Element = page) =>
    [...within.querySelectorAll('button')].find((candidate) => text(candidate) === name)!;
  const dialog = (name: string) => byId(`${name}-title`).closest('dialog') as HTMLDialogElement;
  const url = () => TestBed.inject(Router).url;

  async function fill(ground = 'OFFENSIVE', statement = 'Insulte le personnel.') {
    const select = byId<HTMLSelectElement>('removal-ground');
    select.value = ground;
    select.dispatchEvent(new Event('change'));
    const field = byId<HTMLTextAreaElement>('removal-statement');
    field.value = statement;
    field.dispatchEvent(new Event('input'));
    await settle();
  }

  async function submit() {
    button('Supprimer définitivement').click();
    await settle();
  }

  async function confirm(answer = 'Supprimer') {
    await submit();
    button(answer, dialog('delete')).click();
    await settle();
  }

  const deleting = () => http.expectOne('api/admin/reviews/r1/deletion');

  it('shows the whole review', async () => {
    await open(shown({}, true));

    expect(text(page)).toContain('Avis de Marc62 sur San Siro');
    expect(text(page)).toContain('Avis masqué');
    expect(text(page)).toContain('Le personnel est <b>nul</b>.');
    expect(text(page)).toContain('Accès : 2 sur 5');
    expect(page.querySelector('a[href="/stades/san-siro"]')!.textContent).toContain(
      'Fiche du stade',
    );
    button('Tribune').click();
    await settle();
    expect(page.querySelector('app-review-photos dialog img')!.getAttribute('src')).toBe(
      'api/admin/reviews/r1/photos/p1',
    );
  });

  it.each([
    [2, false, true],
    [0, false, false],
    [2, true, false],
  ])(
    'reminds that hiding can be undone (%s reports, hidden: %s)',
    async (pendingReports, hidden, reminded) => {
      await open(shown({ pendingReports }, hidden));

      expect(text(page).includes('Le masquer depuis la modération suffit souvent')).toBe(reminded);
      expect(page.querySelector('a[href="/moderation/avis/r1"]') !== null).toBe(reminded);
    },
  );

  it('links each error to its field', async () => {
    await open();
    await fill('', ' ');
    await submit();

    expect(dialog('delete').open).toBe(false);
    expect([...page.querySelectorAll('.error-summary li')].map(text)).toEqual([
      'Motif : Choisissez un motif.',
      'Explication : Expliquez votre décision.',
    ]);
    expect(document.activeElement?.classList).toContain('error-summary');
    expect(byId('removal-ground').getAttribute('aria-invalid')).toBe('true');
    expect(byId('removal-statement').getAttribute('aria-describedby')).toContain(
      'removal-statement-error',
    );

    await fill('FAKE', 'a'.repeat(1001));
    expect(text(byId('removal-statement-error'))).toBe(
      "L'explication ne peut pas dépasser 1 000 caractères.",
    );
  });

  it('shows the errors of the server', async () => {
    await open();
    await fill();
    await confirm();
    deleting().flush(
      { errors: [{ field: 'statement', code: 'invalid' }] },
      { status: 400, statusText: 'Bad Request' },
    );
    await settle();

    expect(text(byId('removal-statement-error'))).toBe(
      'Cette valeur a été refusée, vérifiez-la et réessayez.',
    );
  });

  it('asks before deleting', async () => {
    await open();
    await fill();
    await submit();

    expect(text(dialog('delete'))).toContain(
      "Supprimer l'avis de Marc62 sur San Siro, visite du 9 novembre 2026 ?",
    );
    expect(text(dialog('delete'))).toContain('Cette action est définitive.');
    button("Garder l'avis", dialog('delete')).click();
    await settle();
    http.expectNone('api/admin/reviews/r1/deletion');
  });

  it('announces the deletion on the stadium page', async () => {
    await open();
    await fill();
    await confirm();
    const request = deleting();
    expect(request.request.body).toEqual({
      ground: 'OFFENSIVE',
      statement: 'Insulte le personnel.',
    });
    expect(text(page.querySelector('form [role=status]'))).toBe('Suppression en cours…');
    request.flush(null, { status: 204, statusText: 'No Content' });
    await settle();

    expect(url()).toBe('/stades/san-siro');
    expect(TestBed.inject(ShellNotice).message()).toBe(
      "L'avis est supprimé. Son auteur est prévenu.",
    );
  });

  it('explains a review already gone', async () => {
    await open(null, 404);

    expect(text(page.querySelector('[role=alert]'))).toBe(
      "Cet avis n'existe plus : il a été supprimé.",
    );
  });

  it('explains a review deleted meanwhile, and lets the page go', async () => {
    await open();
    await fill();
    await confirm();
    deleting().flush(null, { status: 404, statusText: 'Not Found' });
    await settle();

    const alert = page.querySelector<HTMLElement>('[role=alert]')!;
    expect(text(alert)).toBe("Cet avis n'existe plus : il a été supprimé.");
    expect(document.activeElement).toBe(alert);
    await harness.navigateByUrl('/ailleurs');
    expect(url()).toBe('/ailleurs');
  });

  it("leads to one's own reviews", async () => {
    await open(shown({ own: true }));

    expect(text(page)).toContain("C'est votre avis : supprimez-le depuis « Mes avis ».");
    expect(page.querySelector('a[href="/mon-compte/avis"]')).not.toBeNull();
    expect(page.querySelector('form')).toBeNull();
  });

  it.each([
    [503, "L'avis n'a pas pu être supprimé."],
    [403, 'Votre session a expiré ou a perdu ses droits.'],
    [401, 'Votre code est à confirmer de nouveau.'],
  ])('keeps what was typed when the deletion is refused (%s)', async (status, message) => {
    await open();
    await fill();
    await confirm();
    deleting().flush(null, { status, statusText: 'Refused' });
    await settle();

    const alert = page.querySelector<HTMLElement>('[role=alert]')!;
    expect(text(alert)).toContain(message);
    expect(document.activeElement).toBe(alert);
    expect(byId<HTMLTextAreaElement>('removal-statement').value).toBe('Insulte le personnel.');
  });

  it('asks before leaving what was typed', async () => {
    await open();
    await fill();

    const leaving = TestBed.inject(Router).navigateByUrl('/ailleurs');
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(dialog('leave').open).toBe(true);
    button('Continuer', dialog('leave')).click();
    expect(await leaving).toBe(false);
  });

  it('ignores a second click while deleting', async () => {
    await open();
    await fill();
    await confirm();
    await submit();

    expect(dialog('delete').open).toBe(false);
    deleting().flush(null, { status: 503, statusText: 'Unavailable' });
    await settle();
  });

  it('names the form for those who read by headings', async () => {
    await open();

    expect([...page.querySelectorAll('h2')].map(text)).toContain('Supprimer cet avis');
  });

  it('stays until the answer to a deletion already sent', async () => {
    await open();
    await fill();
    await confirm();

    expect(await TestBed.inject(Router).navigateByUrl('/ailleurs')).toBe(false);
    expect(dialog('leave').open).toBe(false);
    deleting().flush(null, { status: 204, statusText: 'No Content' });
    await settle();
    expect(url()).toBe('/stades/san-siro');
  });

  it('shows a way out of a review that no longer exists', async () => {
    await open(null, 404);
    expect(page.querySelector('a[href="/administration"]')).not.toBeNull();
  });

  it('leads back to the stadium of a review deleted meanwhile', async () => {
    await open();
    await fill();
    await confirm();
    deleting().flush(null, { status: 404, statusText: 'Not Found' });
    await settle();

    expect(page.querySelector('a[href="/stades/san-siro"]')).not.toBeNull();
  });

  it("leads to one's own reviews when the server says so", async () => {
    await open();
    await fill();
    await confirm();
    deleting().flush({ code: 'own-review' }, { status: 409, statusText: 'Conflict' });
    await settle();

    expect(page.querySelector('a[href="/mon-compte/avis"]')).not.toBeNull();
  });
});
