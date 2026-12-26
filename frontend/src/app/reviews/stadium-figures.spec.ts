import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { StadiumStatistics } from './review-api';
import { RecentPublication } from './recent-publication';
import { StadiumFigures } from './stadium-figures';

describe('StadiumFigures', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<StadiumFigures>;
  let page: HTMLElement;

  const statistics: StadiumStatistics = {
    reviewCount: 12,
    rating: 4.2,
    ratings: [
      { criterion: 'ATMOSPHERE', average: 4.2, count: 12 },
      { criterion: 'CATERING', average: 4, count: 12 },
      { criterion: 'ACCESS', average: null, count: 0 },
      { criterion: 'COMFORT', average: 3.1, count: 11 },
      { criterion: 'VALUE_FOR_MONEY', average: 3.6, count: 12 },
      { criterion: 'REDUCED_MOBILITY', average: 3.8, count: 9 },
    ],
    costs: {
      reviewCount: 10,
      total: 1058,
      items: [
        { type: 'TRANSPORT', average: 24 },
        { type: 'TICKET', average: 15 },
        { type: 'LODGING', average: 1005 },
        { type: 'FOOD', average: 11 },
        { type: 'OTHER', average: 0 },
      ],
    },
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(StadiumFigures);
    fixture.componentRef.setInput('stadiumId', 's1');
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
  const texts = (selector: string) => Array.from(page.querySelectorAll(selector)).map(text);

  async function answer(body: StadiumStatistics, stadium = 's1') {
    http.expectOne(`api/stadiums/${stadium}/statistics`).flush(body);
    await fixture.whenStable();
  }

  const accessibility = () =>
    Array.from(page.querySelectorAll('h2')).find((title) => text(title) === 'Accessibilité PMR')!
      .nextElementSibling;

  async function fail() {
    http
      .expectOne('api/stadiums/s1/statistics')
      .flush(null, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable();
  }

  const withAccessibility = (average: number | null, count: number): StadiumStatistics => ({
    ...statistics,
    ratings: [...statistics.ratings.slice(0, 5), { criterion: 'REDUCED_MOBILITY', average, count }],
  });

  it('shows the ratings before the accessibility', async () => {
    await answer(statistics);

    expect(texts('h2')).toEqual(['Notes', 'Accessibilité PMR', 'Coût moyen du déplacement']);
    expect(text(accessibility())).toBe('3,8 sur 5 9 avis sur 12 la renseignent.');
  });

  it('counts a single accessibility rating', async () => {
    await answer(withAccessibility(4, 1));

    expect(text(accessibility())).toBe('4,0 sur 5 1 avis sur 12 la renseigne.');
  });

  it('says when nobody rated the accessibility', async () => {
    await answer(withAccessibility(null, 0));

    expect(text(accessibility())).toBe('Aucun avis ne la renseigne encore.');
  });

  it('writes every rating in words', async () => {
    await answer(statistics);

    expect(page.textContent?.replace(/\s+/g, ' ')).toContain("4,2 sur 5 d'après 12 avis");
    expect(texts('li')).toEqual([
      'Ambiance 4,2 sur 5',
      'Restauration 4,0 sur 5',
      'Accès Pas encore noté',
      'Confort 3,1 sur 5',
      'Rapport qualité-prix 3,6 sur 5',
    ]);
    const bars = Array.from(page.querySelectorAll('li')).map((line) =>
      line.querySelector('[aria-hidden=true]'),
    );
    expect(bars.map((bar) => bar !== null)).toEqual([true, true, false, true, true]);
  });

  it('shows the average cost of a trip', async () => {
    await answer(statistics);

    expect(texts('thead th[scope=col]')).toEqual(['Poste', 'Montant']);
    expect(
      Array.from(page.querySelectorAll('tbody tr, tfoot tr')).map((line) => [
        text(line.querySelector('th[scope=row]')),
        text(line.querySelector('td')),
      ]),
    ).toEqual([
      ['Transport', '24 €'],
      ['Billet', '15 €'],
      ['Hébergement', '1 005 €'],
      ['Restauration', '11 €'],
      ['Autres', '0 €'],
      ['Total', '1 058 €'],
    ]);
    expect(page.textContent).toContain("Par supporter, d'après 10 avis ; montants arrondis.");
  });

  it('says when no review gives a cost', async () => {
    await answer({ ...statistics, costs: null });

    expect(page.querySelector('table')).toBeNull();
    expect(page.textContent).toContain("Aucun avis n'indique encore ses dépenses.");
  });

  it('shows nothing without review', async () => {
    await answer({ reviewCount: 0, rating: null, ratings: [], costs: null });

    expect(text(page)).toBe('');
  });

  it('announces the loading', async () => {
    expect(text(page.querySelector('[role=status]'))).toBe('Chargement des notes et des coûts…');
    await answer(statistics);
    expect(page.querySelector('[role=status]')).toBeNull();
  });

  it('reports a failure and tries again', async () => {
    await fail();
    const alert = page.querySelector('[role=alert]')!;
    expect(text(alert)).toBe("Les notes et les coûts n'ont pas pu être chargés.");
    const button = page.querySelector('button')!;
    expect(text(button)).toBe('Réessayer');
    expect(button.getAttribute('aria-describedby')).toBe(alert.id);

    button.focus();
    button.click();
    await fixture.whenStable();
    expect(page.querySelector('[role=alert]')).toBeNull();
    expect(document.activeElement).toBe(button);
    button.click();
    await fail();
    expect(page.querySelector('[role=alert]')).not.toBeNull();

    button.click();
    await fixture.whenStable();
    await answer(statistics);
    expect(text(document.activeElement)).toBe('Notes');
  });

  it('gives the focus to the page heading when there is nothing to show after a failure', async () => {
    const heading = document.createElement('h1');
    document.body.prepend(heading);
    await fail();

    page.querySelector('button')!.click();
    await fixture.whenStable();
    await answer({ reviewCount: 0, rating: null, ratings: [], costs: null });

    expect(document.activeElement).toBe(heading);
    heading.remove();
  });

  describe('after a publication', () => {
    beforeEach(() => {
      vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
      TestBed.inject(RecentPublication).record('s1');
    });

    afterEach(() => vi.useRealTimers());

    it('reads the averages again once, silently', async () => {
      await answer({ reviewCount: 0, rating: null, ratings: [], costs: null });
      expect(page.querySelector('h2')).toBeNull();
      vi.advanceTimersByTime(1999);
      http.expectNone('api/stadiums/s1/statistics');
      vi.advanceTimersByTime(1);
      await Promise.resolve();
      expect(page.querySelector('[role=status]')).toBeNull();
      const focused = document.activeElement;

      await answer(statistics);

      expect(texts('h2')[0]).toBe('Notes');
      expect(document.activeElement).toBe(focused);
      vi.advanceTimersByTime(60_000);
      http.expectNone('api/stadiums/s1/statistics');
    });

    it('keeps the first averages when the second reading fails', async () => {
      await answer(statistics);
      vi.advanceTimersByTime(2000);
      await fail();

      expect(texts('h2')[0]).toBe('Notes');
      expect(page.querySelector('[role=alert]')).toBeNull();
    });
  });

  it('reads the averages only once without publication', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
    TestBed.inject(RecentPublication).record('another');
    await answer(statistics);
    vi.advanceTimersByTime(60_000);
    vi.useRealTimers();

    http.expectNone('api/stadiums/s1/statistics');
  });

  it('ignores the answer of the previous stadium', async () => {
    const previous = http.expectOne('api/stadiums/s1/statistics');
    fixture.componentRef.setInput('stadiumId', 's2');
    await fixture.whenStable();

    expect(previous.cancelled).toBe(true);
    await answer({ ...statistics, reviewCount: 7 }, 's2');
    expect(page.textContent).toContain("d'après 7 avis");
  });
});
