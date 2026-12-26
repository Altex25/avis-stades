import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { ReviewPhoto } from './review-api';

/** Number of lists of photos created so far, so that each window has its own title. */
let instances = 0;

/** Thumbnails of the photos of a review; each one opens the whole photo above the page. */
@Component({
  selector: 'app-review-photos',
  template: `
    @if (photos().length > 0) {
      <ul role="list" class="mt-3 flex flex-wrap gap-2">
        @for (photo of photos(); track photo.id; let index = $index) {
          <li>
            <button
              type="button"
              (click)="open(index)"
              [attr.aria-label]="nameOf(photo, index)"
              class="block h-20 w-24 overflow-hidden rounded-md bg-slate-200 text-sm focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-blue-700 sm:w-30"
            >
              @if (photo.thumbnail && !unreadable().has(photo.id)) {
                <img
                  [src]="photo.thumbnail"
                  (error)="forget(photo.id)"
                  alt=""
                  loading="lazy"
                  [width]="photo.width"
                  [height]="photo.height"
                  class="size-full object-cover"
                />
              } @else {
                <span class="line-clamp-3 px-1 wrap-anywhere">{{
                  photo.description ?? 'Photo ' + (index + 1)
                }}</span>
              }
            </button>
          </li>
        }
      </ul>
      <dialog
        #dialog
        [attr.aria-labelledby]="titleId"
        (close)="shown.set(null)"
        class="m-auto max-h-[calc(100dvh-2rem)] w-[min(60rem,calc(100vw-2rem))] rounded-lg p-4 text-slate-900 shadow-xl backdrop:bg-slate-900/70"
      >
        <div class="flex items-center justify-between gap-4">
          <h2 [id]="titleId" class="font-semibold">
            Photo {{ (shown() ?? 0) + 1 }} sur {{ photos().length }}
          </h2>
          <button type="button" autofocus (click)="dialog.close()" class="btn-secondary">
            Fermer
          </button>
        </div>
        @if (current(); as photo) {
          @if (failed()) {
            <p role="alert" class="mt-3 text-red-800">La photo n'a pas pu être chargée.</p>
          } @else {
            <img
              [src]="fullPath() + '/' + photo.id"
              [alt]="photo.description ?? ''"
              [width]="photo.width"
              [height]="photo.height"
              (error)="failed.set(true)"
              class="mx-auto mt-3 h-auto max-h-[70dvh] w-auto max-w-full bg-slate-100"
            />
          }
          @if (photo.description) {
            <p [attr.aria-hidden]="failed() ? null : 'true'" class="mt-3 wrap-anywhere">
              {{ photo.description }}
            </p>
          }
        }
      </dialog>
    }
  `,
  host: { class: 'block' },
})
export class ReviewPhotos {
  readonly photos = input.required<ReviewPhoto[]>();
  /** Route of the API that leads to the whole photos, followed by the identifier of one. */
  readonly fullPath = input.required<string>();

  private readonly injector = inject(Injector);
  private readonly dialogElement = viewChild<ElementRef<HTMLDialogElement>>('dialog');

  protected readonly titleId = `photo-title-${++instances}`;
  protected readonly shown = signal<number | null>(null);
  /** Photos whose thumbnail could not be read: their description stands for it. */
  protected readonly unreadable = signal<ReadonlySet<string>>(new Set());
  protected readonly failed = signal(false);
  protected readonly current = computed(() => {
    const index = this.shown();
    return index === null ? undefined : this.photos()[index];
  });

  protected nameOf(photo: ReviewPhoto, index: number): string {
    return `Agrandir la photo ${index + 1}${photo.description ? ` : ${photo.description}` : ''}`;
  }

  protected forget(id: string): void {
    this.unreadable.update((photos) => new Set([...photos, id]));
  }

  protected open(index: number): void {
    this.failed.set(false);
    this.shown.set(index);
    afterNextRender(() => this.dialogElement()?.nativeElement.showModal(), {
      injector: this.injector,
    });
  }
}
