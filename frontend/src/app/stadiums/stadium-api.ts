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

/** Stadium as shown on its page; `capacity` is null when unknown. */
export interface StadiumDetails extends StadiumSummary {
  capacity: number | null;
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
