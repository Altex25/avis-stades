import { signal } from '@angular/core';
import { Observable, firstValueFrom } from 'rxjs';

/**
 * List read page after page. Something that shifts the pages meanwhile never shows an item twice, and a failure keeps
 * what is already shown.
 */
export class PagedList<T extends { id: string }> {
  private nextPage = 0;
  private reading = false;

  /** Items shown so far, or null until the first page arrives. */
  readonly items = signal<T[] | null>(null);
  readonly hasMore = signal(false);
  readonly loading = signal(true);
  readonly failed = signal(false);
  /** Whether an attempt has already failed. */
  readonly retryable = signal(false);

  /**
   * @param read reads a page, the first one being 0
   * @param focus told where to move the focus once the button that was pressed is gone or new items are shown: to an
   * item, or to the message of an empty list when there is none
   */
  constructor(
    private readonly read: (page: number) => Observable<{ hasMore: boolean; items: T[] }>,
    private readonly focus: (item: T | null) => void,
  ) {}

  /** Reads the next page, or again the one that failed; ignored while a page is on its way. */
  async next(): Promise<void> {
    if (this.reading) {
      return;
    }
    this.reading = true;
    this.loading.set(true);
    this.failed.set(false);
    try {
      const { hasMore, items } = await firstValueFrom(this.read(this.nextPage));
      this.append(items, hasMore);
    } catch {
      this.failed.set(true);
      this.retryable.set(true);
    } finally {
      this.loading.set(false);
      this.reading = false;
    }
  }

  /** Takes an item away; returns the one that takes its place, or else the last one left. */
  remove(id: string): T | null {
    const before = this.items() ?? [];
    const left = before.filter((item) => item.id !== id);
    this.items.set(left);
    return left[before.findIndex((item) => item.id === id)] ?? left.at(-1) ?? null;
  }

  private append(items: T[], hasMore: boolean): void {
    const before = this.items();
    const known = new Set(before?.map((item) => item.id));
    const fresh = items.filter((item) => !known.has(item.id));
    const shown = [...(before ?? []), ...fresh];
    const requested = before !== null || this.retryable();
    this.nextPage++;
    this.items.set(shown);
    this.hasMore.set(hasMore);
    this.retryable.set(false);
    if (requested && (fresh.length > 0 || !hasMore)) {
      this.focus(fresh[0] ?? shown.at(-1) ?? null);
    }
  }
}
