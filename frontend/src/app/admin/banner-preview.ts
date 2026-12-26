import { Component, computed, input } from '@angular/core';
import { PhotoCredit } from '../stadiums/photo-credit';
import { PhotoFraming, PhotoLicence } from '../stadiums/stadium-api';
import { framingClass } from '../stadiums/stadium-banner';

const FRAMES = [
  { caption: 'Sur téléphone', shape: 'aspect-[375/250] w-60', text: 'text-base' },
  { caption: 'Sur ordinateur', shape: 'aspect-[1440/280] w-full max-w-2xl', text: 'text-lg' },
];

/**
 * How the banner of a stadium will cut its photo, on a phone and on a wide screen. The frames only imitate the page:
 * nothing in them can be reached with the keyboard or read by a screen reader.
 */
@Component({
  selector: 'app-banner-preview',
  imports: [PhotoCredit],
  template: `
    @for (frame of frames; track frame.caption) {
      <figure class="mt-3">
        <figcaption class="text-sm font-medium">{{ frame.caption }}</figcaption>
        <div
          inert
          [class]="
            'on-photo relative mt-1 overflow-hidden rounded-md bg-slate-800 text-white ' +
            frame.shape
          "
        >
          <img
            [src]="address()"
            alt=""
            [class]="'absolute inset-0 size-full object-cover ' + framing()"
          />
          <div class="absolute inset-0 bg-slate-900/60"></div>
          <p [class]="'absolute inset-x-3 top-1/4 truncate font-bold ' + frame.text">
            {{ name() }}
          </p>
          @if (credit(); as shown) {
            <p class="absolute inset-x-3 bottom-1 truncate text-right text-[0.625rem]">
              <app-photo-credit [photo]="shown" />
            </p>
          }
        </div>
      </figure>
    }
  `,
})
export class BannerPreview {
  readonly address = input.required<string>();
  readonly name = input.required<string>();
  readonly framingChosen = input.required<PhotoFraming>();
  /** Credit, once its author and its licence are known. */
  readonly credit = input.required<{
    author: string;
    licence: PhotoLicence;
    source: string | null;
  } | null>();

  protected readonly frames = FRAMES;
  protected readonly framing = computed(() => framingClass(this.framingChosen()));
}
