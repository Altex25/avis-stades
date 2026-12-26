import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { Decision } from './moderation-api';
import { ModerationJournal } from './moderation-journal';

describe('ModerationJournal', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ModerationJournal>;
  let page: HTMLElement;

  const decision = (id: string, changes: Partial<Decision> = {}): Decision => ({
    id,
    reviewId: 'r1',
    stadium: 'San Siro',
    outcome: 'HIDDEN',
    ground: 'OFFENSIVE',
    statement: 'Insulte <b>le personnel</b>.',
    moderator: 'Sophie',
    erased: false,
    decidedAt: '2026-12-26T09:15:00Z',
    ...changes,
  });

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ModerationJournal);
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
  const items = () => Array.from(page.querySelectorAll('ul[data-journal] > li'));

  async function answer(decisions: Decision[], hasMore = false, number = 0) {
    http.expectOne(`api/moderation/decisions?page=${number}`).flush({ hasMore, decisions });
    await settle();
  }

  it('lists the decisions with their reasons', async () => {
    await answer([
      decision('d1'),
      decision('d2', { outcome: 'KEPT', ground: null, statement: null, moderator: null }),
      decision('d3', { statement: null, erased: true, reviewId: null }),
    ]);

    expect(text(items()[0].querySelector('h2'))).toBe('San Siro');
    for (const part of [
      'Masqué · propos injurieux',
      '26 décembre 2026',
      'Insulte <b>le personnel</b>.',
      'par Sophie',
    ]) {
      expect(text(items()[0])).toContain(part);
    }
    expect(page.querySelector('b')).toBeNull();
    expect(items()[0].querySelector('a')!.getAttribute('href')).toBe('/moderation/avis/r1');
    expect(text(items()[0].querySelector('a'))).toBe("Voir l'avis sur San Siro");
    expect(text(items()[1])).toContain('Gardé');
    expect(text(items()[1])).toContain('Sans motivation');
    expect(text(items()[1])).toContain('par un compte supprimé');
    expect(text(items()[2])).toContain("Motivation effacée avec l'avis");
    expect(items()[2].querySelector('a')).toBeNull();
    const links = Array.from(page.querySelectorAll('nav a'));
    expect(links.map(text)).toEqual(['À traiter', 'Traités']);
    expect(links.map((link) => link.getAttribute('aria-current'))).toEqual([null, 'page']);
  });

  it('says that nothing was decided yet', async () => {
    await answer([]);

    expect(text(page)).toContain("Aucune décision pour l'instant.");
  });

  it('shows more decisions', async () => {
    await answer([decision('d1')], true);
    const button = page.querySelector('button')!;
    expect(text(button)).toBe('Voir plus de décisions');
    button.click();
    await answer([decision('d2', { stadium: 'Anfield' })], false, 1);

    expect(items()).toHaveLength(2);
    expect(text(document.activeElement)).toBe('Anfield');
  });
});
