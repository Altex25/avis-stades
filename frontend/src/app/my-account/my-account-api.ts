import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Observable, firstValueFrom } from 'rxjs';
import { AccountRole, Session } from '../account/session';
import { ReportReason, Review } from '../reviews/review-api';

/** Account of the signed-in user, as its holder sees it. */
export interface MyAccount {
  pseudo: string;
  email: string;
  role: AccountRole;
  registeredAt: string;
}

/** Review as its author sees it, published or hidden. */
export interface MyReview extends Review {
  stadium: { slug: string; name: string };
  /** City that nobody else sees. */
  departureCity: string | null;
  hidden: boolean;
  /** Why the review is hidden, when the moderation said so. */
  hiding: { decidedAt: string; ground: ReportReason; statement: string | null } | null;
}

export interface MyReviewsPage {
  total: number;
  hasMore: boolean;
  reviews: MyReview[];
}

/**
 * Routes of the API on the account of the signed-in user. A refusal means that the session has ended, for instance
 * because the account was deleted from another browser: the session is read again so that the pages invite to sign
 * in, then the error is passed on.
 */
@Injectable({ providedIn: 'root' })
export class MyAccountApi {
  private readonly http = inject(HttpClient);
  private readonly session = inject(Session);

  account(): Promise<MyAccount> {
    return this.request(this.http.get<MyAccount>('api/account'));
  }

  /** Deletes the account, confirmed by its current password; the server ends the session. */
  async delete(password: string): Promise<void> {
    await this.request(this.http.post('api/account/deletion', { password }));
  }

  /** Reads the reviews of the user that follow those already shown. */
  reviews(offset: number): Promise<MyReviewsPage> {
    return this.request(
      this.http.get<MyReviewsPage>('api/account/reviews', { params: { offset } }),
    );
  }

  async deleteReview(id: string): Promise<void> {
    await this.request(this.http.delete(`api/account/reviews/${id}`));
  }

  private async request<T>(call: Observable<T>): Promise<T> {
    try {
      return await firstValueFrom(call);
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 403) {
        await this.session.load();
      }
      throw error;
    }
  }
}
