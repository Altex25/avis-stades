import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, firstValueFrom } from 'rxjs';

/** Stadium as shown in a list; `clubs` is empty when no club plays there. */
export interface StadiumSummary {
  id: string;
  slug: string;
  name: string;
  city: string;
  country: string;
  clubs: string[];
}

/** Right to publish a stadium photo. */
export type PhotoLicence =
  | 'ASSOCIATION'
  | 'PERMISSION'
  | 'PUBLIC_DOMAIN'
  | 'CC0'
  | 'CC_BY_2_0'
  | 'CC_BY_3_0'
  | 'CC_BY_4_0'
  | 'CC_BY_SA_2_0'
  | 'CC_BY_SA_3_0'
  | 'CC_BY_SA_4_0';

/** Part of a photo that stays visible when a banner cuts it. */
export type PhotoFraming = 'TOP' | 'MIDDLE' | 'BOTTOM';

/** Photo of a stadium with its credit; its addresses last an hour, and are null when no storage is set up. */
export interface StadiumPhoto {
  small: string | null;
  large: string | null;
  framing: PhotoFraming;
  author: string;
  licence: PhotoLicence;
  source: string | null;
}

/** Stadium as shown on its page; `capacity` is null when unknown, `photo` when it has none. */
export interface StadiumDetails extends StadiumSummary {
  capacity: number | null;
  photo: StadiumPhoto | null;
}

/** Public routes of the API on the stadium catalogue. */
@Injectable({ providedIn: 'root' })
export class StadiumApi {
  private readonly http = inject(HttpClient);

  /** Stadiums matching the search, or the whole catalogue when it is empty; unsubscribing cancels the request. */
  search(query: string): Observable<StadiumSummary[]> {
    return this.http.get<StadiumSummary[]>('api/stadiums', { params: query ? { q: query } : {} });
  }

  stadium(slug: string): Promise<StadiumDetails> {
    return firstValueFrom(
      this.http.get<StadiumDetails>(`api/stadiums/${encodeURIComponent(slug)}`),
    );
  }
}
