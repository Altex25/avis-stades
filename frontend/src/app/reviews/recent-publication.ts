import { Injectable } from '@angular/core';

/**
 * Remembers that a review has just been published, because the averages of its stadium are computed right after:
 * the page of the stadium reads them once more.
 */
@Injectable({ providedIn: 'root' })
export class RecentPublication {
  private stadiumId: string | null = null;

  record(stadiumId: string): void {
    this.stadiumId = stadiumId;
  }

  /** Whether a review of this stadium has just been published; true only once. */
  take(stadiumId: string): boolean {
    const recent = this.stadiumId === stadiumId;
    if (recent) {
      this.stadiumId = null;
    }
    return recent;
  }
}
