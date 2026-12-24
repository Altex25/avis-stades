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
    harness.detectChanges();
    return harness.fixture.nativeElement as HTMLElement;
  }

  const facts = (page: HTMLElement) =>
    Array.from(page.querySelectorAll('dt')).map((term) => [
      text(term),
      text(term.nextElementSibling),
    ]);

  function expectWayBack(page: HTMLElement) {
    const back = Array.from(page.querySelectorAll('a')).find((link) =>
      link.textContent?.includes('Tous les stades'),
    )!;
    expect(back.getAttribute('href')).toBe('/');
    expect(back.classList).toContain('btn-secondary');
    expect(back.querySelector('[aria-hidden=true]')!.textContent?.trim()).toBe('←');
  }

  it('shows the stadium', async () => {
    const page = await open('stade-bollaert-delelis', bollaert);

    expect(document.title).toBe('Stade Bollaert-Delelis · Avis Stades');
    expect(Array.from(page.querySelectorAll('h1')).map(text)).toEqual(['Stade Bollaert-Delelis']);
    expect(facts(page)).toEqual([
      ['Ville', 'Lens'],
      ['Pays', 'France'],
      ['Club résident', 'RC Lens'],
      ['Capacité', '38 223 places'],
    ]);
    expect(page.textContent).toContain("Pas encore d'avis sur ce stade.");
    expectWayBack(page);
  });

  it('names several clubs', async () => {
    const page = await open('san-siro', { ...bollaert, clubs: ['AC Milan', 'Inter Milan'] });

    expect(facts(page)).toContainEqual(['Clubs résidents', 'AC Milan, Inter Milan']);
  });

  it('omits what is unknown', async () => {
    const page = await open('stade', { ...bollaert, clubs: [], capacity: null });

    expect(facts(page).map(([term]) => term)).toEqual(['Ville', 'Pays']);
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
