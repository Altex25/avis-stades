import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, map } from 'rxjs';

/** What a review rates from 1 to 5. */
export type Criterion =
  'ATMOSPHERE' | 'CATERING' | 'ACCESS' | 'COMFORT' | 'VALUE_FOR_MONEY' | 'REDUCED_MOBILITY';

/** Expense items of a trip. */
export type CostType = 'TRANSPORT' | 'TICKET' | 'LODGING' | 'FOOD' | 'OTHER';

/** Main means of transport of a trip. */
export type TransportMode =
  | 'CAR'
  | 'CARPOOL'
  | 'TRAIN'
  | 'SUPPORTER_COACH'
  | 'PLANE'
  | 'PUBLIC_TRANSPORT'
  | 'WALK_OR_BIKE'
  | 'OTHER';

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

/** Published review; `author` is null when the account no longer exists, `transport` when it is not given. */
export interface Review {
  id: string;
  author: string | null;
  visitedOn: string;
  publishedAt: string;
  rating: number | null;
  ratings: { criterion: Criterion; value: number }[];
  totalCost: number | null;
  transport: TransportMode | null;
  comment: string | null;
  demo: boolean;
  photos: ReviewPhoto[];
}

/**
 * Photo of a review; `description` is null when it is decorative. `thumbnail` is valid for an hour, and null when the
 * photos cannot be read.
 */
export interface ReviewPhoto {
  id: string;
  description: string | null;
  width: number;
  height: number;
  thumbnail: string | null;
}

/** Review to publish; `id` is created once by the browser, so that sending it again never publishes it twice. */
export interface NewReview {
  id: string;
  visitedOn: string;
  ratings: Partial<Record<Criterion, number>>;
  costs: Partial<Record<CostType, number>>;
  transport?: TransportMode;
  departureCity?: string;
  comment?: string;
  photos?: { description?: string; decorative?: boolean }[];
}

/** Why a review is reported. */
export type ReportReason = 'FAKE' | 'OFFENSIVE' | 'OFF_TOPIC' | 'PERSONAL_DATA' | 'OTHER';

/** Report to send; `details` are for the moderators only. */
export interface NewReport {
  reason: ReportReason;
  details?: string;
}

/** Part of the reviews of a stadium, from the newest. */
export interface ReviewPage {
  reviews: Review[];
  hasMore: boolean;
}

/** Routes of the API on the reviews of a stadium; unsubscribing cancels a request. */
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

  /** Reads one published review; a hidden or erased one answers 404. */
  review(stadiumId: string, reviewId: string): Observable<Review> {
    return this.http.get<Review>(`api/stadiums/${stadiumId}/reviews/${reviewId}`);
  }

  report(reviewId: string, report: NewReport): Observable<unknown> {
    return this.http.post(`api/reviews/${reviewId}/reports`, report);
  }

  /**
   * Publishes a review with its photos, in the order of `review.photos`; `created` is false when an earlier request had
   * already published it.
   */
  publish(
    stadiumId: string,
    review: NewReview,
    photos: Blob[] = [],
  ): Observable<{ created: boolean }> {
    let body: NewReview | FormData = review;
    if (photos.length > 0) {
      body = new FormData();
      body.append('review', new Blob([JSON.stringify(review)], { type: 'application/json' }));
      for (const photo of photos) {
        body.append('photos', photo, 'photo.jpg');
      }
    }
    return this.http
      .post(`api/stadiums/${stadiumId}/reviews`, body, { observe: 'response' })
      .pipe(map((response) => ({ created: response.status === 201 })));
  }
}
