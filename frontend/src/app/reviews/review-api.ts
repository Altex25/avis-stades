import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** What a review rates from 1 to 5. */
export type Criterion =
  'ATMOSPHERE' | 'CATERING' | 'ACCESS' | 'COMFORT' | 'VALUE_FOR_MONEY' | 'REDUCED_MOBILITY';

/** Expense items of a trip. */
export type CostType = 'TRANSPORT' | 'TICKET' | 'LODGING' | 'FOOD' | 'OTHER';

/** Average of a criterion, null when none of the `count` reviews rates it. */
export interface CriterionAverage {
  criterion: Criterion;
  average: number | null;
  count: number;
}

/** Averages of the published reviews of a stadium; `costs` is null when no review gives any. */
export interface StadiumStatistics {
  reviewCount: number;
  rating: number | null;
  ratings: CriterionAverage[];
  costs: {
    reviewCount: number;
    total: number;
    items: { type: CostType; average: number }[];
  } | null;
}

/** Published review; `author` is null when the account no longer exists. */
export interface Review {
  id: string;
  author: string | null;
  visitedOn: string;
  publishedAt: string;
  rating: number | null;
  ratings: { criterion: Criterion; value: number }[];
  totalCost: number | null;
  comment: string | null;
  demo: boolean;
}

/** Part of the reviews of a stadium, from the newest. */
export interface ReviewPage {
  reviews: Review[];
  hasMore: boolean;
}

/** Public routes of the API on the reviews of a stadium; unsubscribing cancels a request. */
@Injectable({ providedIn: 'root' })
export class ReviewApi {
  private readonly http = inject(HttpClient);

  statistics(stadiumId: string): Observable<StadiumStatistics> {
    return this.http.get<StadiumStatistics>(`api/stadiums/${stadiumId}/statistics`);
  }

  /** Reads a page of reviews; the first one is 0. */
  reviews(stadiumId: string, page: number): Observable<ReviewPage> {
    return this.http.get<ReviewPage>(`api/stadiums/${stadiumId}/reviews`, { params: { page } });
  }
}
