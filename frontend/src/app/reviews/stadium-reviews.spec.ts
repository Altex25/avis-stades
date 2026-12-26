import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { Session } from '../account/session';
import { Review } from './review-api';
import { StadiumReviews } from './stadium-reviews';

describe('StadiumReviews', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<StadiumReviews>;
  let page: HTMLElement;

  const review = (id: string, changes: Partial<Review> = {}): Review => ({
    id,
    author: `Auteur ${id}`,
    visitedOn: '2026-11-09',
    publishedAt: '2026-11-12T10:00:00Z',
    rating: 4.3,
    ratings: [
      { criterion: 'ATMOSPHERE', value: 5 },
      { criterion: 'REDUCED_MOBILITY', value: 4 },
    ],
    totalCost: 82,
    transport: null,
    comment: 'Belle ambiance.',
    demo: false,
    photos: [],
    ...changes,
  });

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(StadiumReviews);
    fixture.componentRef.setInput('stadiumId', 's1');
    fixture.componentRef.setInput('slug', 'san-siro');
    page = fixture.nativeElement;
    document.body.append(page);
    await fixture.whenStable();
  });

  afterEach(() => {
    page.remove();
    http.verify();
  });

  const text = (element: Element | null | undefined) =>
    element?.textContent?.replace(/\s+/g, ' ').trim();
  const authors = () => Array.from(page.querySelectorAll('h3')).map(text);
  const items = () => Array.from(page.querySelectorAll('ul[data-reviews] > li'));
  const button = () => page.querySelector('button');

  async function answer(reviews: Review[], hasMore = false, number = 0, stadium = 's1') {
    http.expectOne(`api/stadiums/${stadium}/reviews?page=${number}`).flush({ reviews, hasMore });
    await fixture.whenStable();
  }

  async function fail(number = 0) {
    http
      .expectOne(`api/stadiums/s1/reviews?page=${number}`)
      .flush(null, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable();
  }

  async function click() {
    button()!.focus();
    button()!.click();
    await fixture.whenStable();
  }

  it('lists the reviews from the newest', async () => {
    await answer([
      review('1'),
      review('2', { author: null, totalCost: 82.5, demo: true }),
      review('3', { totalCost: null, comment: null }),
    ]);

    expect(text(page.querySelector('h2'))).toBe('Avis');
    expect(page.textContent).toContain('Du plus récent au plus ancien');
    expect(authors()).toEqual(['Auteur 1', 'Compte supprimé', 'Auteur 3']);
    const [first, second, third] = items().map(text);
    expect(first).toContain('4,3 sur 5');
    expect(first).toContain('Visite du 9 novembre 2026, publié le 12 novembre 2026');
    expect(first).toContain('Déplacement : 82 €');
    expect(first).toContain('Belle ambiance.');
    expect(first).not.toContain('Avis de démonstration');
    expect(second).toContain('Déplacement : 82,50 €');
    expect(second).toContain('Avis de démonstration');
    expect(third).not.toContain('Déplacement');
    expect(items()[2].querySelector('[data-comment]')).toBeNull();
    expect(button()).toBeNull();
  });

  it('shows the photos of a review', async () => {
    const photo = { id: 'p1', description: 'La tribune', width: 8, height: 6, thumbnail: null };
    await answer([review('1', { photos: [photo] }), review('2')]);

    expect(page.querySelectorAll('app-review-photos li')).toHaveLength(1);
    expect(items()[0].querySelector('button')!.getAttribute('aria-label')).toBe(
      'Agrandir la photo 1 : La tribune',
    );
  });

  it('details the ratings on demand', async () => {
    await answer([review('1')]);

    const details = page.querySelector('details')!;
    expect(details.open).toBe(false);
    expect(text(details.querySelector('summary'))).toBe('Détail des notes');
    expect(Array.from(details.querySelectorAll('li')).map(text)).toEqual([
      'Ambiance : 5 sur 5',
      'Accessibilité PMR : 4 sur 5',
    ]);
  });

  it('shows a comment as plain text', async () => {
    await answer([review('1', { comment: '<img src=x onerror=alert(1)>' })]);

    expect(text(page.querySelector('[data-comment]'))).toBe('<img src=x onerror=alert(1)>');
    expect(page.querySelector('img')).toBeNull();
  });

  it('tells how the author travelled', async () => {
    await answer([review('1', { transport: 'SUPPORTER_COACH' }), review('2')]);

    expect(text(items()[0])).toContain('Transport : car de supporters');
    expect(text(items()[1])).not.toContain('Transport');
  });

  describe('reporting', () => {
    const reports = () => Array.from(page.querySelectorAll('a')).map((link) => text(link));

    async function signIn(pseudo: string | null, role = 'MEMBER') {
      const loading = TestBed.inject(Session).load();
      http
        .expectOne('api/session')
        .flush(
          pseudo && { pseudo, role, secondFactor: false },
          pseudo ? {} : { status: 204, statusText: 'No Content' },
        );
      await loading;
      await fixture.whenStable();
    }

    it("offers to report each review but one's own", async () => {
      await answer([
        review('1', { author: 'ogcn_06' }),
        review('2', { author: 'Julien' }),
        review('3', { author: null }),
      ]);
      expect(reports()).toEqual([]);

      await signIn('JULIEN');

      expect(reports()).toEqual([
        "Signaler l'avis de ogcn_06",
        "Signaler l'avis d'un compte supprimé",
      ]);
      const link = page.querySelector('a')!;
      expect(link.getAttribute('href')).toBe('/stades/san-siro/avis/1/signalement');
      expect(link.classList).toContain('btn-secondary');
    });

    it('offers the deletion to administrators only', async () => {
      await answer([review('1', { author: 'ogcn_06' }), review('2', { author: 'Karim' })]);
      await signIn('Sophie', 'MODERATOR');
      expect(reports().join()).not.toContain('Supprimer');

      await signIn('karim', 'ADMIN');

      expect(reports()).toEqual([
        "Signaler l'avis de ogcn_06",
        "Supprimer l'avis de ogcn_06, visite du 9 novembre 2026",
      ]);
      expect(page.querySelectorAll('a')[1].getAttribute('href')).toBe(
        '/administration/avis/1/suppression',
      );
    });

    it('offers it to a visitor too', async () => {
      await answer([review('1', { author: 'ogcn_06' })]);
      await signIn(null);

      expect(reports()).toEqual(["Signaler l'avis de ogcn_06"]);
    });
  });

  it('invites to give the first review', async () => {
    await answer([]);

    expect(text(page.querySelector('h2'))).toBe('Avis');
    expect(text(page)).toContain(
      "Pas encore d'avis sur ce stade. Vous y êtes allé ? Donnez le premier.",
    );
    const link = page.querySelector('a')!;
    expect(text(link)).toBe('Donnez le premier');
    expect(link.getAttribute('href')).toBe('/stades/san-siro/avis');
    expect(page.textContent).not.toContain('Du plus récent');
  });

  it('shows more reviews and moves the focus to the first new one', async () => {
    await answer([review('1'), review('2')], true);
    expect(text(button())).toBe("Voir plus d'avis");

    await click();
    expect(button()!.getAttribute('aria-disabled')).toBe('true');
    expect(document.activeElement).toBe(button());
    await click();
    await answer([review('3'), review('4')], false, 1);

    expect(authors()).toEqual(['Auteur 1', 'Auteur 2', 'Auteur 3', 'Auteur 4']);
    expect(text(document.activeElement)).toBe('Auteur 3');
    expect(button()).toBeNull();
  });

  it('shows a repeated review only once', async () => {
    await answer([review('1'), review('2')], true);

    await click();
    await answer([review('2'), review('3')], true, 1);
    expect(authors()).toEqual(['Auteur 1', 'Auteur 2', 'Auteur 3']);
    expect(text(document.activeElement)).toBe('Auteur 3');

    await click();
    await answer([review('3')], false, 2);
    expect(authors()).toHaveLength(3);
    expect(text(document.activeElement)).toBe('Avis');
  });

  it('keeps the list when the next page fails', async () => {
    await answer([review('1')], true);

    await click();
    await fail(1);
    const alert = page.querySelector('[role=alert]')!;
    expect(text(alert)).toBe("Les avis suivants n'ont pas pu être chargés.");
    expect(authors()).toEqual(['Auteur 1']);
    expect(text(button())).toBe('Réessayer');
    expect(button()!.getAttribute('aria-describedby')).toBe(alert.id);
    expect(document.activeElement).toBe(button());

    await click();
    expect(page.querySelector('[role=alert]')).toBeNull();
    await answer([review('2')], false, 1);
    expect(authors()).toEqual(['Auteur 1', 'Auteur 2']);
  });

  it('announces the loading, reports a failure and tries again', async () => {
    expect(text(page.querySelector('[role=status]'))).toBe('Chargement des avis…');
    await fail();
    expect(text(page.querySelector('[role=alert]'))).toBe("Les avis n'ont pas pu être chargés.");
    expect(text(button())).toBe('Réessayer');

    await click();
    await answer([review('1')]);

    expect(text(document.activeElement)).toBe('Avis');
    expect(authors()).toEqual(['Auteur 1']);
  });

  it('ignores the answer of the previous stadium', async () => {
    const previous = http.expectOne('api/stadiums/s1/reviews?page=0');
    fixture.componentRef.setInput('stadiumId', 's2');
    await fixture.whenStable();

    expect(previous.cancelled).toBe(true);
    await answer([review('9')], false, 0, 's2');
    expect(authors()).toEqual(['Auteur 9']);
  });
});
