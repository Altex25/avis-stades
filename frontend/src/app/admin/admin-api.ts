import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Observable, firstValueFrom } from 'rxjs';
import { AccountRole, Session } from '../account/session';
import { ReportReason, Review } from '../reviews/review-api';
import { StadiumPhoto, StadiumSummary } from '../stadiums/stadium-api';

/** Account as administrators see it, with a masked address. */
export interface AdminAccount {
  id: string;
  pseudo: string;
  maskedEmail: string;
  role: AccountRole;
  registeredAt: string;
  roleChangedAt: string | null;
}

/** Entry of the role-change log; a pseudo is missing once its account is deleted. */
export interface RoleChange {
  changedAt: string;
  authorPseudo: string | null;
  accountPseudo: string | null;
  previousRole: AccountRole;
  newRole: AccountRole;
}

/** Stadiums found, with the progress of the photos in the whole catalogue. */
export interface AdminStadiumList {
  total: number;
  withPhoto: number;
  stadiums: (StadiumSummary & { hasPhoto: boolean })[];
}

/** Change of a stadium photo; the pseudo is missing once its account is deleted. */
export interface StadiumPhotoChange {
  action: 'ADDED' | 'REPLACED' | 'EDITED' | 'REMOVED';
  changedAt: string;
  authorPseudo: string | null;
}

/** Stadium as administrators edit it. */
export interface AdminStadium {
  slug: string;
  name: string;
  city: string;
  country: string;
  photo: StadiumPhoto | null;
  lastChange: StadiumPhotoChange | null;
}

/** Who took a stadium photo, how it may be used and how the banner cuts it. */
export type StadiumPhotoCredit = Pick<StadiumPhoto, 'author' | 'licence' | 'source' | 'framing'>;

/** Review that an administrator may delete, reported or not. */
export interface AdminReview {
  review: Review & { hidden: boolean };
  stadium: { slug: string; name: string };
  /** Whether the administrator wrote it, and so deletes it as an author. */
  own: boolean;
  pendingReports: number;
}

/** Why a review is deleted, for its author. */
export interface ReviewDeletion {
  ground: ReportReason;
  statement: string;
}

/** Code of an API problem detail, if any. */
export function problemCode(error: unknown): string | undefined {
  return error instanceof HttpErrorResponse ? error.error?.code : undefined;
}

/** What to do about a refused action that keeps the entry, or the general failure of this action. */
export function refusalText(error: unknown, general: string): string {
  switch (error instanceof HttpErrorResponse ? error.status : 0) {
    case 403:
      return 'Votre session a expiré ou a perdu ses droits. Votre saisie est conservée : connectez-vous dans un nouvel onglet, puis réessayez.';
    case 401:
      return 'Votre code est à confirmer de nouveau. Votre saisie est conservée : ouvrez « Administration » dans un nouvel onglet, saisissez le code, puis réessayez.';
    default:
      return general;
  }
}

/**
 * Administration routes of the API. A refusal means that the role of this session changed: the session is read
 * again so that the space and the header links follow the new role, then the error is passed on. Changes of a stadium
 * photo only pass the error on, as following the new role would close the page and lose what was typed.
 */
@Injectable({ providedIn: 'root' })
export class AdminApi {
  private readonly http = inject(HttpClient);
  private readonly session = inject(Session);

  search(query: string): Promise<AdminAccount[]> {
    return this.request(this.http.get<AdminAccount[]>('api/admin/accounts', { params: { query } }));
  }

  account(id: string): Promise<AdminAccount> {
    return this.request(
      this.http.get<AdminAccount>(`api/admin/accounts/${encodeURIComponent(id)}`),
    );
  }

  team(): Promise<AdminAccount[]> {
    return this.request(this.http.get<AdminAccount[]>('api/admin/team'));
  }

  roleChanges(): Promise<RoleChange[]> {
    return this.request(this.http.get<RoleChange[]>('api/admin/role-changes'));
  }

  changeRole(id: string, role: AccountRole): Promise<AdminAccount> {
    return this.request(
      this.http.put<AdminAccount>(`api/admin/accounts/${encodeURIComponent(id)}/role`, { role }),
    );
  }

  /** Stadiums matching the search, or the whole catalogue when it is empty. */
  stadiums(query: string): Promise<AdminStadiumList> {
    return this.request(
      this.http.get<AdminStadiumList>('api/admin/stadiums', { params: query ? { q: query } : {} }),
    );
  }

  stadium(slug: string): Promise<AdminStadium> {
    return this.request(this.http.get<AdminStadium>(this.stadiumAddress(slug)));
  }

  /** Saves the credit of a stadium photo, with a new photo or for the current one. */
  savePhoto(slug: string, credit: StadiumPhotoCredit, photo: Blob | null): Promise<AdminStadium> {
    const body = new FormData();
    body.append('credit', new Blob([JSON.stringify(credit)], { type: 'application/json' }));
    if (photo) {
      body.append('photo', photo, 'photo.jpg');
    }
    return firstValueFrom(this.http.put<AdminStadium>(`${this.stadiumAddress(slug)}/photo`, body));
  }

  removePhoto(slug: string): Promise<AdminStadium> {
    return firstValueFrom(this.http.delete<AdminStadium>(`${this.stadiumAddress(slug)}/photo`));
  }

  review(id: string): Promise<AdminReview> {
    return this.request(this.http.get<AdminReview>(`api/admin/reviews/${encodeURIComponent(id)}`));
  }

  async deleteReview(id: string, reasons: ReviewDeletion): Promise<void> {
    await firstValueFrom(
      this.http.post(`api/admin/reviews/${encodeURIComponent(id)}/deletion`, reasons),
    );
  }

  private stadiumAddress(slug: string): string {
    return `api/admin/stadiums/${encodeURIComponent(slug)}`;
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
