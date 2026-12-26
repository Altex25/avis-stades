import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { Session } from '../account/session';
import { MyReview, MyReviewsPage } from './my-account-api';
import { MyReviews } from './my-reviews';

describe('MyReviews', () => {
  let http: HttpTestingController;
  let page: HTMLElement;
  let settle: () => Promise<void>;

  const review = (id: string, changes: Partial<MyReview> = {}): MyReview => ({
    id,
    author: 'ogcn_06',
    visitedOn: '2026-10-18',
    publishedAt: '2026-10-20T10:00:00Z',
    rating: 2.4,
    ratings: [{ criterion: 'ACCESS', value: 4 }],
    totalCost: 146,
    transport: 'TRAIN',
    comment: 'Belle <b>ambiance</b>',
    demo: false,
    photos: [],
    stadium: { slug: 'san-siro', name: 'San Siro' },
    departureCity: null,
    hidden: false,
    hiding: null,
    ...changes,
  });
  const many = (from: number, to: number) =>
    Array.from({ length: to - from }, (_, index) => review(`r${from + index}`));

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
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    document.body.innerHTML = '';
  });

  async function open(signedIn = true) {
    const loading = TestBed.inject(Session).load();
    http
      .expectOne('api/session')
      .flush(
        signedIn ? { pseudo: 'ogcn_06', role: 'MEMBER', secondFactor: false } : null,
        signedIn ? undefined : { status: 204, statusText: 'No Content' },
      );
    await loading;
    const fixture = TestBed.createComponent(MyReviews);
    page = fixture.nativeElement;
    document.body.append(page);
    settle = async () => {
      for (let round = 0; round < 4; round++) {
        await new Promise((resolve) => setTimeout(resolve));
        await fixture.whenStable();
      }
    };
    await settle();
  }

  async function answer(offset: number, content: Partial<MyReviewsPage>) {
    http
      .expectOne(`api/account/reviews?offset=${offset}`)
      .flush({ total: content.reviews?.length ?? 0, hasMore: false, reviews: [], ...content });
    await settle();
  }

  async function show(...reviews: MyReview[]) {
    await open();
    await answer(0, { reviews });
  }

  async function stillSignedInAs(pseudo: string | null = 'ogcn_06') {
    http
      .expectOne('api/session')
      .flush(
        pseudo ? { pseudo, role: 'MEMBER', secondFactor: false } : null,
        pseudo ? undefined : { status: 204, statusText: 'No Content' },
      );
    await settle();
  }

  async function showMore() {
    button("Voir plus d'avis").click();
    await settle();
    await stillSignedInAs();
  }

  const announced = () => new Promise((resolve) => setTimeout(resolve, 150)).then(settle);
  const text = (element: Element = page) => element.textContent!.replace(/\s+/g, ' ').trim();
  const button = (name: string, within: Element = page) =>
    [...within.querySelectorAll('button')].find((candidate) => text(candidate).startsWith(name))!;
  const items = () => [...page.querySelectorAll('[data-my-reviews] > li')];

  async function answerTheQuestion(index: number, confirmed: boolean) {
    button('Supprimer', items()[index]).click();
    await settle();
    button(confirmed ? 'Supprimer' : "Garder l'avis", page.querySelector('dialog')!).click();
    await settle();
  }

  async function remove(index: number) {
    await answerTheQuestion(index, true);
    await stillSignedInAs();
  }

  it('lists the reviews with their stadium, status and cost', async () => {
    await show(review('r1'), review('r2', { hidden: true, rating: null, totalCost: null }));

    expect(text()).toContain('2 avis');
    const [published, hidden] = items();
    expect(published.querySelector('h2 a')!.getAttribute('href')).toBe('/stades/san-siro');
    expect(text(published)).toContain('Publié');
    expect(text(published)).toContain('Visite du 18 octobre 2026, publié le 20 octobre 2026');
    expect(text(published)).toContain('2,4 sur 5');
    expect(text(published)).toMatch(/Déplacement : 146\s€/);
    expect(published.querySelector('[data-comment]')!.textContent).toBe('Belle <b>ambiance</b>');
    expect(text(published)).toContain('Accès : 4 sur 5');
    expect(text(hidden)).toContain('Masqué');
    expect(text(hidden)).not.toContain('2,4 sur 5');
    expect(text(hidden)).not.toContain('Déplacement');
    expect(text(button('Supprimer', published))).toBe(
      'Supprimer mon avis sur San Siro, visite du 18 octobre 2026',
    );
  });

  it('explains why a review is hidden', async () => {
    await show(
      review('r1', {
        hidden: true,
        hiding: {
          decidedAt: '2026-10-20T10:00:00Z',
          ground: 'OFFENSIVE',
          statement: 'Insulte <i>le personnel</i>.',
        },
      }),
    );

    expect(text(items()[0])).toContain(
      'Masqué par la modération le 20 octobre 2026. Motif : propos injurieux.',
    );
    expect(text(items()[0])).toContain('Insulte <i>le personnel</i>.');
  });

  it('copes with a hidden review without decision', async () => {
    await show(review('r1', { hidden: true }));

    expect(text(items()[0])).toContain('Masqué par la modération.');
  });

  it('shows the departure city as private', async () => {
    await show(review('r1', { departureCity: 'Lille' }), review('r2', { comment: null }));

    expect(text(items()[0])).toContain('Ville de départ : Lille (visible de vous seul)');
    expect(text(items()[1])).not.toContain('Ville de départ');
    expect(text(items()[1])).toContain('Sans commentaire');
  });

  it('reads the photos through the account', async () => {
    const photo = { id: 'p1', description: 'Tribune', width: 80, height: 60, thumbnail: null };
    await show(review('r1', { hidden: true, photos: [photo] }));

    button('Tribune').click();
    await settle();

    expect(page.querySelector('app-review-photos dialog img')!.getAttribute('src')).toBe(
      'api/account/reviews/r1/photos/p1',
    );
  });

  it('loads the next reviews after those shown', async () => {
    await open();
    await answer(0, { total: 25, hasMore: true, reviews: many(0, 20) });

    await showMore();
    await answer(20, { total: 25, reviews: many(20, 25) });

    expect(items()).toHaveLength(25);
    expect(document.activeElement?.id).toBe('my-review-r20');
    expect(button("Voir plus d'avis")).toBeUndefined();
  });

  it('invites to write a first review', async () => {
    await show();

    expect(text()).toContain("Vous n'avez aucun avis.");
    expect(page.querySelector('a[href="/"]')!.textContent).toContain('Trouver un stade');
  });

  it('invites a visitor to sign in', async () => {
    await open(false);

    expect(text()).toContain('Connectez-vous pour voir vos avis.');
    expect(page.querySelector('a[href="/connexion"]')).not.toBeNull();
  });

  it('offers to try again', async () => {
    await open();
    http
      .expectOne('api/account/reviews?offset=0')
      .flush(null, { status: 503, statusText: 'Unavailable' });
    await settle();
    expect(text(page.querySelector('[role=alert]')!)).toBe("Vos avis n'ont pas pu être chargés.");

    button('Réessayer').click();
    await answer(0, { reviews: [review('r1')] });

    expect(items()).toHaveLength(1);
  });

  it('asks before deleting', async () => {
    await show(review('r1'));

    await answerTheQuestion(0, false);

    expect(text(page.querySelector('dialog')!)).toContain(
      'Supprimer votre avis sur San Siro, visite du 18 octobre 2026 ?',
    );
    expect(text(page.querySelector('dialog')!)).toContain('Cette action est définitive.');
    expect(items()).toHaveLength(1);
  });

  it('removes the review and moves to the next one', async () => {
    await show(review('r1'), review('r2'), review('r3'));

    await remove(1);
    const request = http.expectOne('api/account/reviews/r2');
    expect(request.request.method).toBe('DELETE');
    request.flush(null, { status: 204, statusText: 'No Content' });
    await settle();

    expect(items()).toHaveLength(2);
    expect(text()).toContain('2 avis');
    expect(document.activeElement?.id).toBe('my-review-r3');
    expect(text(page.querySelector('[role=status]')!)).toBe('');
    await announced();
    expect(text(page.querySelector('[role=status]')!)).toBe(
      'Votre avis sur San Siro est supprimé.',
    );
  });

  it('shows the empty page after the last review', async () => {
    await show(review('r1'));

    await remove(0);
    http.expectOne('api/account/reviews/r1').flush(null);
    await settle();

    expect(document.activeElement?.id).toBe('my-reviews-empty');
  });

  it('treats a review already gone as deleted', async () => {
    await show(review('r1'), review('r2'));

    await remove(0);
    http.expectOne('api/account/reviews/r1').flush(null, { status: 404, statusText: 'Not Found' });
    await settle();

    expect(items()).toHaveLength(1);
    await announced();
    expect(text()).toContain('Votre avis sur San Siro est supprimé.');
  });

  it('keeps the review when the server fails', async () => {
    await show(review('r1'));

    await remove(0);
    http
      .expectOne('api/account/reviews/r1')
      .flush(null, { status: 503, statusText: 'Unavailable' });
    await settle();

    expect(items()).toHaveLength(1);
    expect(text(page.querySelector('[role=alert]')!)).toBe(
      "Votre avis n'a pas pu être supprimé. Réessayez dans quelques instants.",
    );

    expect(button('Supprimer', items()[0]).getAttribute('aria-describedby')).toBe(
      page.querySelector('[role=alert]')!.id,
    );
    expect(text(page.querySelector('[role=status]')!)).toBe('');
  });

  it('tells when the session has ended, without deleting', async () => {
    await show(review('r1'));

    await answerTheQuestion(0, true);
    await stillSignedInAs(null);

    http.expectNone('api/account/reviews/r1');
    const invitation = document.getElementById('my-reviews-visitor')!;
    expect(text(invitation)).toBe(
      "Votre session a expiré, votre avis n'a pas été supprimé. Connectez-vous pour voir vos avis.",
    );
    expect(document.activeElement).toBe(invitation);
  });

  it('shows the reviews of another account that has signed in, without deleting', async () => {
    await show(review('r1'));

    await answerTheQuestion(0, true);
    await stillSignedInAs('Sophie');
    http.expectNone('api/account/reviews/r1');
    await answer(0, { reviews: [review('s1', { author: 'Sophie' })] });

    expect(document.getElementById('my-review-r1')).toBeNull();
    expect(document.getElementById('my-review-s1')).not.toBeNull();
    expect(text()).toContain('Vous êtes maintenant connecté sous le pseudo Sophie.');
    expect(text()).not.toContain('est supprimé');
  });

  it('never mixes the reviews of two accounts', async () => {
    await open();
    await answer(0, { total: 25, hasMore: true, reviews: many(0, 20) });

    button("Voir plus d'avis").click();
    await settle();
    await stillSignedInAs('Sophie');
    await answer(0, { reviews: [review('s1', { author: 'Sophie' })] });

    expect(items()).toHaveLength(1);
  });

  it('waits for a deletion before reading more', async () => {
    await open();
    await answer(0, { total: 21, hasMore: true, reviews: many(0, 20) });
    await remove(0);

    const more = button("Voir plus d'avis");
    expect(more.getAttribute('aria-disabled')).toBe('true');
    expect(text(page.querySelector('[role=status]')!)).toBe('Suppression en cours…');
    more.click();
    await settle();

    http.expectNone('api/session');
    http.expectOne('api/account/reviews/r0').flush(null);
    await settle();
  });

  it('ignores a second click while deleting', async () => {
    await show(review('r1'), review('r2'));

    await remove(0);
    expect(button('Supprimer', items()[1]).getAttribute('aria-disabled')).toBe('true');
    button('Supprimer', items()[1]).click();
    await settle();

    expect(page.querySelector('dialog')!.open).toBe(false);
    http.expectOne('api/account/reviews/r1').flush(null);
    await settle();
  });

  it('keeps the list complete after a deletion', async () => {
    await open();
    await answer(0, { total: 21, hasMore: true, reviews: many(0, 20) });
    await remove(0);
    http.expectOne('api/account/reviews/r0').flush(null);
    await settle();

    await showMore();
    await answer(19, { total: 20, reviews: many(20, 21) });

    expect(items()).toHaveLength(20);
  });

  it('reads the following reviews once all those shown are deleted', async () => {
    await open();
    await answer(0, { total: 2, hasMore: true, reviews: [review('r1')] });
    await remove(0);
    http.expectOne('api/account/reviews/r1').flush(null);
    await settle();

    await answer(0, { total: 1, reviews: [review('r2')] });

    expect(document.activeElement?.id).toBe('my-review-r2');
  });
});
