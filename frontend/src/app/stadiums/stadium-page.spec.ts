import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TitleStrategy, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../app.routes';
import { PageTitleStrategy } from '../shell/page-title-strategy';
import { StadiumDetails } from './stadium-api';

describe('StadiumPage', () => {
  let http: HttpTestingController;
  let fixture: RouterTestingHarness['fixture'];

  const bollaert: StadiumDetails = {
    id: '1',
    slug: 'stade-bollaert-delelis',
    name: 'Stade Bollaert-Delelis',
    city: 'Lens',
    country: 'France',
    clubs: ['RC Lens'],
    capacity: 38223,
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(routes, withComponentInputBinding()),
        { provide: TitleStrategy, useClass: PageTitleStrategy },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const text = (element: Element | null | undefined) =>
    element?.textContent?.replace(/\s+/g, ' ').trim();

  async function open(slug: string, body: StadiumDetails | null, status = 200) {
    const harness = await RouterTestingHarness.create();
    const navigation = harness.navigateByUrl(`/stades/${slug}`);
    await new Promise((resolve) => setTimeout(resolve));
    const request = http.expectOne(`api/stadiums/${slug}`);
    request.flush(body, status === 200 ? {} : { status, statusText: 'Error' });
    await navigation;
    fixture = harness.fixture;
    await fixture.whenStable();
    return harness.fixture.nativeElement as HTMLElement;
  }

  const description = (page: HTMLElement) => text(page.querySelector('h1')!.nextElementSibling);

  const statistics = (id: string) => http.expectOne(`api/stadiums/${id}/statistics`);
  const reviews = (id: string) => http.expectOne(`api/stadiums/${id}/reviews?page=0`);

  async function openWithoutReview(stadium: StadiumDetails) {
    const page = await open(stadium.slug, stadium);
    statistics(stadium.id).flush({ reviewCount: 0, rating: null, ratings: [], costs: null });
    reviews(stadium.id).flush({ reviews: [], hasMore: false });
    await fixture.whenStable();
    return page;
  }

  function expectWayBack(page: HTMLElement) {
    const back = Array.from(page.querySelectorAll('a')).find((link) =>
      link.textContent?.includes('Tous les stades'),
    )!;
    expect(back.getAttribute('href')).toBe('/');
    expect(back.classList).toContain('btn-secondary');
    expect(back.querySelector('[aria-hidden=true]')!.textContent?.trim()).toBe('←');
  }

  it('invites to give a review', async () => {
    const page = await openWithoutReview(bollaert);

    const link = Array.from(page.querySelectorAll('a')).find(
      (candidate) => text(candidate) === 'Donner mon avis',
    )!;
    expect(link.getAttribute('href')).toBe('/stades/stade-bollaert-delelis/avis');
    expect(link.classList).toContain('btn-primary');
  });

  it('does not invite to review an unknown stadium', async () => {
    const page = await open('stade-inconnu', null, 404);

    expect(page.textContent).not.toContain('Donner mon avis');
  });

  it('shows the stadium', async () => {
    const page = await openWithoutReview(bollaert);

    expect(document.title).toBe('Stade Bollaert-Delelis · Avis Stades');
    expect(Array.from(page.querySelectorAll('h1')).map(text)).toEqual(['Stade Bollaert-Delelis']);
    expect(description(page)).toBe('Lens, France · RC Lens · 38 223 places');
    expect(page.textContent).toContain("Pas encore d'avis sur ce stade.");
    expect(Array.from(page.querySelectorAll('h2')).map(text)).toEqual(['Avis']);
    expectWayBack(page);
  });

  it('names several clubs', async () => {
    const page = await openWithoutReview({ ...bollaert, clubs: ['AC Milan', 'Inter Milan'] });

    expect(description(page)).toBe('Lens, France · AC Milan, Inter Milan · 38 223 places');
  });

  it('omits what is unknown', async () => {
    const page = await openWithoutReview({ ...bollaert, clubs: [], capacity: null });

    expect(description(page)).toBe('Lens, France');
  });

  it('loads the figures and the reviews at the same time', async () => {
    const page = await open('stade-bollaert-delelis', bollaert);

    expect(Array.from(page.querySelectorAll('[role=status]')).map(text)).toEqual([
      'Chargement des notes et des coûts…',
      'Chargement des avis…',
    ]);
    statistics('1');
    reviews('1');
  });

  it('shows the reviews when the figures fail, and the reverse', async () => {
    const page = await open('stade-bollaert-delelis', bollaert);
    statistics('1').flush(null, { status: 503, statusText: 'Unavailable' });
    reviews('1').flush({ reviews: [], hasMore: false });
    await fixture.whenStable();
    expect(text(page.querySelector('[role=alert]'))).toContain('Les notes et les coûts');
    expect(page.textContent).toContain("Pas encore d'avis sur ce stade.");

    page.querySelector('button')!.click();
    await fixture.whenStable();
    statistics('1').flush({ reviewCount: 1, rating: 4, ratings: [], costs: null });
    await fixture.whenStable();
    expect(page.querySelector('[role=alert]')).toBeNull();
    expect(page.textContent).toContain('Accessibilité PMR');
  });

  it('says when the stadium is unknown', async () => {
    const page = await open('inconnu', null, 404);

    expect(document.title).toBe('Stade introuvable · Avis Stades');
    expect(text(page.querySelector('h1'))).toBe('Stade introuvable');
    expect(page.textContent).toContain("Ce stade n'est pas référencé.");
    expectWayBack(page);
  });

  it('reports a failure', async () => {
    const page = await open('stade-bollaert-delelis', null, 503);

    expect(document.title).toBe('Stade indisponible · Avis Stades');
    expect(text(page.querySelector('h1'))).toBe('Stade indisponible');
    expect(text(page.querySelector('[role=alert]'))).toBe(
      'Le service est momentanément indisponible. Réessayez dans quelques instants.',
    );
    expectWayBack(page);
  });
});
