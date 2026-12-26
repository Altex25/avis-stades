import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { ReportReason, Review } from '../reviews/review-api';

/** What the team decides about a review. */
export type DecisionOutcome = 'KEPT' | 'HIDDEN' | 'RESTORED' | 'DELETED';

/** What a moderator may decide: only administrators delete a review, from their own space. */
export type ModeratorOutcome = Exclude<DecisionOutcome, 'DELETED'>;

export interface ReasonCount {
  reason: ReportReason;
  count: number;
}

/** Review waiting for a decision; `excerpt` is null without comment. */
export interface ReportedReview {
  id: string;
  stadium: string;
  excerpt: string | null;
  firstReportedAt: string;
  reasons: ReasonCount[];
}

/** Part of the reviews waiting for a decision, from the oldest report. */
export interface QueuePage {
  total: number;
  hasMore: boolean;
  reviews: ReportedReview[];
}

/**
 * Decision taken in the past. `reviewId` and `statement` are null once the review is erased, `moderator` once the
 * account no longer exists.
 */
export interface Decision {
  id: string;
  reviewId: string | null;
  stadium: string;
  outcome: DecisionOutcome;
  ground: ReportReason | null;
  statement: string | null;
  moderator: string | null;
  erased: boolean;
  decidedAt: string;
}

export interface JournalPage {
  hasMore: boolean;
  decisions: Decision[];
}

/** Everything needed to decide about a review; `own` when the moderator wrote it. */
export interface ReviewFile {
  review: Review & { hidden: boolean };
  stadium: string;
  own: boolean;
  pendingReports: number;
  reasons: (ReasonCount & { details: string[] })[];
  decisions: Decision[];
}

/** Decision to send; `pendingReports` and `lastDecision` tell the server what the moderator has read. */
export interface NewDecision {
  outcome: ModeratorOutcome;
  ground?: ReportReason;
  statement?: string;
  pendingReports: number;
  lastDecision: string | null;
}

/** Routes of the API reserved to moderators. */
@Injectable({ providedIn: 'root' })
export class ModerationApi {
  private readonly http = inject(HttpClient);

  queue(page: number): Observable<QueuePage> {
    return this.http.get<QueuePage>('api/moderation/queue', { params: { page } });
  }

  decisions(page: number): Observable<JournalPage> {
    return this.http.get<JournalPage>('api/moderation/decisions', { params: { page } });
  }

  review(id: string): Observable<ReviewFile> {
    return this.http.get<ReviewFile>(`api/moderation/reviews/${id}`);
  }

  decide(id: string, decision: NewDecision): Observable<unknown> {
    return this.http.post(`api/moderation/reviews/${id}/decisions`, decision);
  }
}
