import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AdminStadiumList } from './admin-api';
import { StadiumList } from './stadium-list';

describe('StadiumList', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;
  let page: HTMLElement;

  const lens = {
    id: '1',
    slug: 'stade-bollaert-delelis',
    name: 'Stade Bollaert-Delelis',
    city: 'Lens',
    country: 'France',
    clubs: ['RC Lens'],
    hasPhoto: true,
  };
  const milan = {
    ...lens,
    id: '2',
    slug: 'san-siro',
    name: 'San Siro',
    city: 'Milan',
    country: 'Italie',
    hasPhoto: false,
  };
  const list = (stadiums = [lens, milan], withPhoto = 12): AdminStadiumList => ({
    total: 99,
    withPhoto,
    stadiums,
  });

  beforeEach(async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'] });
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'administration/stades', component: StadiumList }]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
    page = harness.fixture.nativeElement;
  });

  afterEach(() => {
    vi.useRealTimers();
    http.verify();
  });

  const text = (element: Element | null | undefined) =>
    element?.textContent?.replace(/\s+/g, ' ').trim();
  const stable = async () => {
    for (let turn = 0; turn < 3; turn++) {
      await new Promise((resolve) => setTimeout(resolve));
    }
    await harness.fixture.whenStable();
  };
  const items = () => Array.from(page.querySelectorAll('[data-stadiums] li')).map(text);
  const request = () => http.expectOne((r) => r.url === 'api/admin/stadiums');

  async function open(address = '/administration/stades', body = list()) {
    await harness.navigateByUrl(address);
    request().flush(body);
    await stable();
  }

  async function type(value: string) {
    const field = page.querySelector<HTMLInputElement>('input[type=search]')!;
    field.value = value;
    field.dispatchEvent(new Event('input'));
    vi.advanceTimersByTime(250);
    await stable();
  }

  it('lists the stadiums with and without a photo', async () => {
    await open();

    expect(items()).toEqual([
      'Stade Bollaert-DelelisLens, France Avec photo Modifier Stade Bollaert-Delelis',
      'San SiroMilan, Italie Sans photo Modifier San Siro',
    ]);
    expect(page.querySelector('[data-stadiums] a')!.getAttribute('href')).toBe(
      '/administration/stades/stade-bollaert-delelis',
    );
    expect(text(page.querySelector('[role=status]'))).toBe('2 stades affichés.');
    expect(text(page.querySelector('nav [aria-current=page]'))).toBe('Stades');
  });

  for (const [withPhoto, sentence] of [
    [0, "Aucun stade n'a encore de photo."],
    [1, '1 stade sur 99 a une photo.'],
    [12, '12 stades sur 99 ont une photo.'],
  ] as const) {
    it(`counts them: ${sentence}`, async () => {
      await open(undefined, list(undefined, withPhoto));

      expect(page.textContent).toContain(sentence);
    });
  }

  it('keeps only the stadiums without a photo', async () => {
    await open();

    page.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    await stable();

    expect(items()).toHaveLength(1);
    expect(items()[0]).toContain('San Siro');
    expect(text(page.querySelector('[role=status]'))).toBe('1 stade affiché.');
    expect(TestBed.inject(Router).url).toBe('/administration/stades?sansPhoto=1');
  });

  it('finds the search and the filter again in the address', async () => {
    await harness.navigateByUrl('/administration/stades?q=milan&sansPhoto=1');
    const search = request();
    expect(search.request.params.get('q')).toBe('milan');
    search.flush(list());
    await stable();

    expect(page.querySelector<HTMLInputElement>('input[type=search]')!.value).toBe('milan');
    expect(page.querySelector<HTMLInputElement>('input[type=checkbox]')!.checked).toBe(true);
    expect(items()).toHaveLength(1);
  });

  it('searches after a pause and ignores a late answer', async () => {
    await open();
    await type('len');
    const late = request();
    await type('milan');
    const last = request();
    last.flush(list([milan]));
    late.flush(list([lens, milan]));
    await stable();

    expect(items()).toHaveLength(1);
    expect(TestBed.inject(Router).url).toBe('/administration/stades?q=milan');
  });

  it('says that no stadium matches', async () => {
    await open('/administration/stades?q=xyz', list([]));

    expect(text(page.querySelector('[role=status]'))).toBe('Aucun stade ne correspond.');
  });

  it('offers to retry after a failure', async () => {
    await harness.navigateByUrl('/administration/stades');
    request().flush(null, { status: 503, statusText: 'Unavailable' });
    await stable();
    expect(text(page.querySelector('[role=alert]'))).toBe("Les stades n'ont pas pu être chargés.");

    page.querySelector<HTMLButtonElement>('app-load-status button')!.click();
    await stable();
    request().flush(list());
    await stable();

    expect(items()).toHaveLength(2);
    expect(page.querySelector('[role=alert]')).toBeNull();
  });
});
