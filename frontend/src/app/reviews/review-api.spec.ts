import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ReviewApi } from './review-api';

describe('ReviewApi', () => {
  let api: ReviewApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(ReviewApi);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('reads the averages of a stadium', () => {
    let count = 0;
    api.statistics('s1').subscribe((statistics) => (count = statistics.reviewCount));

    http.expectOne('api/stadiums/s1/statistics').flush({ reviewCount: 3 });

    expect(count).toBe(3);
  });

  it('reads the reviews of a stadium page by page', () => {
    let hasMore = false;
    api.reviews('s1', 2).subscribe((page) => (hasMore = page.hasMore));

    http.expectOne('api/stadiums/s1/reviews?page=2').flush({ reviews: [], hasMore: true });

    expect(hasMore).toBe(true);
  });

  it('reads one review, and sends a report', () => {
    let author: string | null = null;
    let sent = false;
    api.review('s1', 'r1').subscribe((review) => (author = review.author));
    api.report('r1', { reason: 'FAKE' }).subscribe(() => (sent = true));

    http.expectOne('api/stadiums/s1/reviews/r1').flush({ author: 'ogcn_06' });
    const request = http.expectOne({ method: 'POST', url: 'api/reviews/r1/reports' });
    expect(request.request.body).toEqual({ reason: 'FAKE' });
    request.flush(null, { status: 201, statusText: 'Created' });

    expect(author).toBe('ogcn_06');
    expect(sent).toBe(true);
  });

  it.each([
    [201, true],
    [200, false],
  ])('tells whether a review sent is new (%i)', (status, created) => {
    const review = { id: 'r1', visitedOn: '2026-11-09', ratings: {}, costs: { TICKET: 0 } };
    let outcome: { created: boolean } | undefined;
    api.publish('s1', review).subscribe((answer) => (outcome = answer));

    const request = http.expectOne({ method: 'POST', url: 'api/stadiums/s1/reviews' });
    expect(request.request.body).toEqual(review);
    expect(request.request.body).not.toBeInstanceOf(FormData);
    request.flush({ id: 'r1' }, { status, statusText: 'OK' });

    expect(outcome).toEqual({ created });
  });
});
