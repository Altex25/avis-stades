import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  TestRequest,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { StadiumSummary } from '../stadiums/stadium-api';
import { Home } from './home';

@Component({ template: '' })
class SlowPage {}

describe('Home', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;

  const bollaert: StadiumSummary = {
    id: '1',
    slug: 'stade-bollaert-delelis',
    name: 'Stade Bollaert-Delelis',
    city: 'Lens',
    country: 'France',
    clubs: ['RC Lens'],
  };
  const sanSiro: StadiumSummary = {
    id: '2',
    slug: 'san-siro',
    name: 'San Siro',
    city: 'Milan',
    country: 'Italie',
    clubs: ['AC Milan', 'Inter Milan'],
  };
  const stadeDeFrance: StadiumSummary = {
    id: '3',
    slug: 'stade-de-france',
    name: 'Stade de France',
    city: 'Saint-Denis',
    country: 'France',
    clubs: [],
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([
          { path: '', component: Home },
          {
            path: 'lent',
            component: SlowPage,
            resolve: { slow: () => new Promise((resolve) => setTimeout(resolve, 300)) },
          },
        ]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
    http.verify();
  });

  const page = () => harness.routeNativeElement as HTMLElement;
  const text = (element: Element | null | undefined) =>
    element?.textContent?.replace(/\s+/g, ' ').trim();
  const status = () => text(page().querySelector('[role=status]'));
  const field = () => page().querySelector<HTMLInputElement>('input[type=search]')!;
  const lines = () =>
    Array.from(page().querySelectorAll('li')).map((line) =>
      Array.from(line.children).map(text).join(' '),
    );

  async function settle(milliseconds = 0) {
    await vi.advanceTimersByTimeAsync(milliseconds);
    harness.detectChanges();
  }

  async function open(url = '/') {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    await settle();
  }

  function sent(query: string | null): TestRequest {
    return http.expectOne(
      (request) => request.url === 'api/stadiums' && request.params.get('q') === query,
    );
  }

  async function answer(request: TestRequest, stadiums: StadiumSummary[]) {
    request.flush(stadiums);
    await settle();
  }

  async function type(value: string, milliseconds = 250) {
    field().value = value;
    field().dispatchEvent(new Event('input'));
    await settle(milliseconds);
  }

  it('lists the catalogue on arrival', async () => {
    await open();
    expect(status()).toBe('Chargement des stades…');
    await answer(sent(null), [bollaert, sanSiro]);

    expect(Array.from(page().querySelectorAll('h1')).map(text)).toEqual(['Trouver un stade']);
    expect(status()).toBe('2 stades référencés.');
    expect(lines()[0]).toBe('Stade Bollaert-Delelis Lens, France · RC Lens');
    expect(page().querySelector('li a')!.getAttribute('href')).toBe(
      '/stades/stade-bollaert-delelis',
    );
  });

  it('labels the search field and links its hint', async () => {
    await open();
    await answer(sent(null), []);

    expect(text(page().querySelector(`label[for=${field().id}]`))).toBe(
      'Stade, ville, pays ou club',
    );
    expect(text(page().querySelector(`#${field().getAttribute('aria-describedby')}`))).toBe(
      'Au moins 2 caractères.',
    );
    expect(field().closest('search')).not.toBeNull();
    expect(status()).toBe("Aucun stade n'est encore référencé.");
  });

  it('shows both clubs of a shared stadium', async () => {
    await open();
    await answer(sent(null), [sanSiro]);

    expect(lines()).toEqual(['San Siro Milan, Italie · AC Milan, Inter Milan']);
    expect(status()).toBe('1 stade référencé.');
  });

  it('omits what is unknown', async () => {
    await open();
    await answer(sent(null), [stadeDeFrance]);

    expect(lines()).toEqual(['Stade de France Saint-Denis, France']);
  });

  it('searches 250 ms after the last keystroke and keeps the search in the address', async () => {
    await open();
    await answer(sent(null), [bollaert, sanSiro]);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate');

    await type('ma', 100);
    await type(' madrid ', 249);
    http.expectNone((request) => request.params.has('q'));
    await settle(1);
    await answer(sent('madrid'), [bollaert]);

    expect(TestBed.inject(Router).url).toBe('/?q=madrid');
    expect(navigate).toHaveBeenCalledTimes(1);
    expect(navigate.mock.calls[0][1]).toMatchObject({ replaceUrl: true, scroll: 'manual' });
    expect(field().value).toBe(' madrid ');
  });

  it('waits for two characters and comes back to the catalogue', async () => {
    await open();
    await answer(sent(null), [bollaert, sanSiro]);

    await type('m');
    http.expectNone(() => true);
    await type('milan');
    await answer(sent('milan'), [sanSiro]);
    await type('');
    await answer(sent(null), [bollaert, sanSiro]);

    expect(status()).toBe('2 stades référencés.');
    expect(TestBed.inject(Router).url).toBe('/');
  });

  it('keeps the previous list while searching', async () => {
    await open();
    await answer(sent(null), [bollaert, sanSiro]);

    await type('milan');

    expect(lines()).toHaveLength(2);
    expect(status()).toBe('2 stades référencés.');
    await answer(sent('milan'), [sanSiro]);
    expect(lines()).toHaveLength(1);
  });

  it('ignores the answer to an older search', async () => {
    await open();
    await answer(sent(null), [bollaert, sanSiro]);

    await type('lens');
    const older = sent('lens');
    await type('milan');
    await answer(sent('milan'), [sanSiro]);

    expect(older.cancelled).toBe(true);
    expect(status()).toBe('1 stade trouvé pour « milan ».');
  });

  it('searches again after a failure', async () => {
    await open();
    await answer(sent(null), [bollaert]);

    await type('lens');
    sent('lens').flush('', { status: 503, statusText: 'Service Unavailable' });
    await settle();
    expect(status()).toBe(
      "Les stades n'ont pas pu être chargés. Réessayez dans quelques instants.",
    );
    expect(lines()).toEqual([]);

    await type('milan');
    await answer(sent('milan'), [sanSiro]);
    expect(status()).toBe('1 stade trouvé pour « milan ».');
  });

  it('tries the same search again after a failure', async () => {
    await open();
    await answer(sent(null), [bollaert]);
    await type('lens');
    sent('lens').flush('', { status: 503, statusText: 'Service Unavailable' });
    await settle();

    const retry = page().querySelector<HTMLButtonElement>('button')!;
    expect(text(retry)).toBe('Réessayer');
    expect(retry.closest('[role=status]')).toBeNull();
    retry.click();
    await settle();
    expect(status()).toBe('Chargement des stades…');
    expect(document.activeElement).toBe(field());
    await answer(sent('lens'), [bollaert]);

    expect(status()).toBe('1 stade trouvé pour « lens ».');
    expect(page().querySelector('button')).toBeNull();
  });

  it('announces a second failure in a row', async () => {
    await open();
    sent(null).flush('', { status: 503, statusText: 'Service Unavailable' });
    await settle();

    await type('milan');
    expect(status()).toBe('Chargement des stades…');
    sent('milan').flush('', { status: 503, statusText: 'Service Unavailable' });
    await settle();
    expect(status()).toContain("n'ont pas pu être chargés");
  });

  it('does not cancel the opening of a stadium with a pending search', async () => {
    await open();
    await answer(sent(null), [bollaert]);
    const router = TestBed.inject(Router);

    await type('lens', 100);
    const opening = router.navigateByUrl('/lent');
    await settle(400);
    await opening;

    expect(router.url).toBe('/lent');
  });

  it('announces the number of results', async () => {
    await open('/?q=stade');
    await answer(sent('stade'), [bollaert, sanSiro, stadeDeFrance]);
    expect(status()).toBe('3 stades trouvés pour « stade ».');

    await type('xyz');
    await answer(sent('xyz'), []);
    expect(status()).toBe(
      "Aucun stade ne correspond à « xyz ». Vérifiez l'orthographe. Le stade n'est peut-être pas encore référencé.",
    );
    expect(page().querySelector('ul')).toBeNull();
  });

  it('restores the search of the address', async () => {
    await open('/?q=lens');
    await answer(sent('lens'), [bollaert]);

    expect(field().value).toBe('lens');
    expect(status()).toBe('1 stade trouvé pour « lens ».');
  });

  it('accepts any search in a shared link', async () => {
    await open('/?q=m');
    await answer(sent(null), [bollaert]);
    expect(status()).toBe('1 stade référencé.');

    await harness.navigateByUrl(`/?q=${'a'.repeat(150)}`);
    await settle();
    await answer(sent('a'.repeat(100)), []);

    await harness.navigateByUrl(`/?q=${'a'.repeat(99)}${encodeURIComponent('🏟️')}`);
    await settle();
    await answer(sent('a'.repeat(99)), []);
    await type('lens');
    await answer(sent('lens'), [bollaert]);
    expect(status()).toBe('1 stade trouvé pour « lens ».');
  });

  it('announces a loading failure', async () => {
    await open();
    sent(null).flush('', { status: 503, statusText: 'Service Unavailable' });
    await settle();

    expect(status()).toBe(
      "Les stades n'ont pas pu être chargés. Réessayez dans quelques instants.",
    );
  });

  it('does not reload the page on Enter', async () => {
    await open();
    await answer(sent(null), []);
    const submit = new Event('submit', { cancelable: true });

    field().form!.dispatchEvent(submit);

    expect(submit.defaultPrevented).toBe(true);
  });
});
