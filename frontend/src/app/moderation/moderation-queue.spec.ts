import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ReportedReview } from './moderation-api';
import { ModerationQueue } from './moderation-queue';

describe('ModerationQueue', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ModerationQueue>;
  let page: HTMLElement;

  const reported = (id: string, changes: Partial<ReportedReview> = {}): ReportedReview => ({
    id,
    stadium: 'San Siro',
    excerpt: 'Jamais venu, mais nul.',
    firstReportedAt: new Date(Date.now() - 2 * 86_400_000).toISOString(),
    reasons: [
      { reason: 'OFFENSIVE', count: 3 },
      { reason: 'OFF_TOPIC', count: 1 },
    ],
    ...changes,
  });

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ModerationQueue);
    page = fixture.nativeElement;
    document.body.append(page);
    await fixture.whenStable();
  });

  afterEach(() => {
    page.remove();
    http.verify();
  });

  async function settle() {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  const text = (element: Element | null | undefined) =>
    element?.textContent?.replace(/\s+/g, ' ').trim();
  const items = () => Array.from(page.querySelectorAll('ul[data-queue] > li'));
  const button = () => page.querySelector('button');

  async function answer(reviews: ReportedReview[], total: number, hasMore = false, number = 0) {
    http.expectOne(`api/moderation/queue?page=${number}`).flush({ total, hasMore, reviews });
    await settle();
  }

  it('lists the reported reviews in the order of the server', async () => {
    await answer([reported('r1'), reported('r2', { stadium: 'Anfield', excerpt: null })], 2);

    expect(items().map((item) => text(item.querySelector('h2')))).toEqual(['San Siro', 'Anfield']);
    expect(text(items()[0])).toContain('Jamais venu, mais nul.');
    expect(text(items()[0])).toContain('Propos injurieux × 3, Hors sujet × 1');
    expect(text(items()[0])).toContain('Signalé il y a 2 jours');
    expect(text(items()[1])).toContain('Sans commentaire');
    const link = items()[0].querySelector('a')!;
    expect(text(link)).toBe("Examiner l'avis sur San Siro");
    expect(link.getAttribute('href')).toBe('/moderation/avis/r1');
  });

  it('counts what waits in the navigation', async () => {
    await answer([reported('r1')], 3);

    const links = Array.from(page.querySelectorAll('nav a'));
    expect(links.map(text)).toEqual(['À traiter (3)', 'Traités']);
    expect(links.map((link) => link.getAttribute('href'))).toEqual([
      '/moderation',
      '/moderation/traites',
    ]);
    expect(links.map((link) => link.getAttribute('aria-current'))).toEqual(['page', null]);
  });

  it('says that nothing waits', async () => {
    await answer([], 0);

    expect(text(page)).toContain('Aucun avis à traiter.');
    expect(items()).toHaveLength(0);
  });

  it('shows more reviews and moves the focus to the first new one', async () => {
    await answer([reported('r1')], 2, true);
    expect(text(button())).toBe("Voir plus d'avis");
    button()!.click();
    await answer([reported('r1'), reported('r2', { stadium: 'Anfield' })], 2, false, 1);

    expect(items()).toHaveLength(2);
    expect(text(document.activeElement)).toBe('Anfield');
    expect(button()).toBeNull();
  });

  it('reports a failure and tries again', async () => {
    http
      .expectOne('api/moderation/queue?page=0')
      .flush(null, { status: 503, statusText: 'Unavailable' });
    await settle();

    expect(text(page.querySelector('[role=alert]'))).toBe("La liste n'a pas pu être chargée.");
    button()!.click();
    await answer([reported('r1')], 1);
    expect(items()).toHaveLength(1);
    expect(document.activeElement).toBe(items()[0].querySelector('h2'));
  });

  it('moves the focus to the message when nothing waits after a failure', async () => {
    http.expectOne('api/moderation/queue?page=0').flush(null, { status: 503, statusText: 'No' });
    await settle();
    button()!.click();
    await answer([], 0);

    expect(text(document.activeElement)).toBe('Aucun avis à traiter.');
  });

  it('reads each page once, however many times the button is pressed', async () => {
    await answer([reported('r1')], 3, true);
    button()!.click();
    button()!.click();
    await answer([reported('r2')], 3, true, 1);
    button()!.click();
    await answer([reported('r3')], 3, false, 2);

    expect(items()).toHaveLength(3);
  });

  it('keeps the focus on the button when the next page fails', async () => {
    await answer([reported('r1')], 2, true);
    const more = button()!;
    more.focus();
    more.click();
    http.expectOne('api/moderation/queue?page=1').flush(null, { status: 503, statusText: 'No' });
    await settle();

    expect(document.activeElement).toBe(more);
    expect(text(more)).toBe('Réessayer');
    expect(text(page.querySelector('[role=alert]'))).toBe("La suite n'a pas pu être chargée.");
    expect(items()).toHaveLength(1);
    more.click();
    await answer([reported('r2')], 2, false, 1);
    expect(items()).toHaveLength(2);
    expect(document.activeElement).toBe(items()[1].querySelector('h2'));
  });

  it('moves the focus to the last review when nothing new comes', async () => {
    await answer([reported('r1'), reported('r2')], 3, true);
    button()!.focus();
    button()!.click();
    await answer([reported('r2')], 2, false, 1);

    expect(document.activeElement).toBe(items()[1].querySelector('h2'));
  });
});
