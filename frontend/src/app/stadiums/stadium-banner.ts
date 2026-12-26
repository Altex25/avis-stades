import { Component, computed, input, linkedSignal } from '@angular/core';
import { PhotoCredit } from './photo-credit';
import { PhotoFraming, StadiumPhoto } from './stadium-api';

const FRAMINGS: Record<PhotoFraming, string> = {
  TOP: 'object-top',
  MIDDLE: 'object-center',
  BOTTOM: 'object-bottom',
};

/** Class that keeps the right part of a photo visible when its frame cuts it. */
export function framingClass(framing: PhotoFraming): string {
  return FRAMINGS[framing];
}

/**
 * Photo of a stadium across the whole page, behind its heading and its buttons. It is decorative: the heading already
 * names the stadium. A dark veil keeps the white text readable on any photo, and a dark background does so while the
 * photo loads or when it cannot be shown.
 */
@Component({
  selector: 'app-stadium-banner',
  imports: [PhotoCredit],
  template: `
    <div class="full-width on-photo relative -mt-4 bg-slate-800 text-white">
      @if (addresses(); as shown) {
        <picture>
          <source media="(min-width: 768px)" [srcset]="shown.large" />
          <img
            [src]="shown.small"
            alt=""
            (error)="addresses.set(null)"
            [class]="'absolute inset-0 size-full object-cover ' + framing()"
          />
        </picture>
        <div class="absolute inset-0 bg-slate-900/60"></div>
      }
      <div class="relative mx-auto max-w-[65rem] px-4 pt-4 pb-2 md:pt-10 md:pb-3">
        <ng-content />
        <p class="mt-3 text-right text-xs wrap-anywhere"><app-photo-credit [photo]="photo()" /></p>
      </div>
    </div>
  `,
})
export class StadiumBanner {
  readonly photo = input.required<StadiumPhoto>();

  /** Addresses of the photo, forgotten when it cannot be loaded. */
  protected readonly addresses = linkedSignal<{ small: string; large: string } | null>(() => {
    const { small, large } = this.photo();
    return small && large ? { small, large } : null;
  });
  protected readonly framing = computed(() => framingClass(this.photo().framing));
}
