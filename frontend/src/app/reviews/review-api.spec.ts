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
});
