import {
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { FormField } from '@angular/forms/signals';
import { PhotoFiles } from './photo-files';
import { ACCEPTED_TYPES, PhotoRefusal, PhotoShrinker } from '../photos/photo-shrinker';
import { LONGEST_DESCRIPTION, MOST_PHOTOS, ReviewFields } from './review-draft';
import { remainingText } from './review-labels';
import { visibleError } from './review-steps';

const UNREADABLE = "ce fichier n'est pas une image lisible.";

const REFUSALS: Partial<Record<PhotoRefusal['reason'], string>> = {
  'wrong-type': "ce format n'est pas accepté. Choisissez une photo JPEG, PNG ou WebP.",
  'too-heavy': 'cette photo dépasse 10 Mo.',
};

/** Photos of a review: chosen on the device, reduced there one after the other, then described by the author. */
@Component({
  selector: 'app-photos-field',
  imports: [FormField],
  template: `
    <section aria-labelledby="photos-title" class="mt-8">
      <h2 id="photos-title" class="text-lg font-semibold">Photos (facultatif)</h2>
      <p id="photos-hint" class="field-hint">
        3 photos au maximum, JPEG, PNG ou WebP, 10 Mo chacune. Leur position GPS est retirée avant
        l'envoi. Évitez les visages reconnaissables et les plaques d'immatriculation.
      </p>
      @for (photo of fields().photos; track photo; let index = $index) {
        <fieldset
          data-photo
          tabindex="-1"
          [id]="'photo-' + photo.id().value()"
          [attr.aria-describedby]="'photo-name-' + photo.id().value()"
          class="mt-4 rounded-lg border border-slate-200 p-4 focus:outline-2 focus:outline-offset-2 focus:outline-blue-700"
        >
          <legend class="px-1 font-medium">Photo {{ index + 1 }}</legend>
          <p
            [id]="'photo-name-' + photo.id().value()"
            class="mb-3 text-sm wrap-anywhere text-slate-700"
          >
            Fichier : {{ files().get(photo.id().value())?.name }}
          </p>
          <div class="grid gap-4 sm:grid-cols-[10rem_minmax(0,1fr)]">
            <img
              [src]="files().get(photo.id().value())?.preview"
              alt=""
              class="max-h-40 w-full rounded-md bg-slate-100 object-contain"
            />
            <div class="min-w-0">
              <label [for]="'photo-description-' + photo.id().value()" class="field-label"
                >Description (obligatoire, sauf si la photo est décorative)</label
              >
              <p [id]="'photo-hint-' + photo.id().value()" class="field-hint">
                Dites ce qu'on y voit, pour les personnes qui ne voient pas l'image.
                {{ remainingText(photo.description().value(), longestDescription) }}
              </p>
              <input
                type="text"
                [id]="'photo-description-' + photo.id().value()"
                [formField]="photo.description"
                [attr.aria-invalid]="visibleError(photo.description, attempted()) ? 'true' : null"
                [attr.aria-describedby]="describedBy(photo.id().value())"
                class="field-input"
              />
              <label class="mt-3 flex items-start gap-2">
                <input
                  type="checkbox"
                  [id]="'photo-decorative-' + photo.id().value()"
                  [formField]="photo.decorative"
                  [attr.aria-describedby]="
                    visibleError(photo.description, attempted())
                      ? 'photo-error-' + photo.id().value()
                      : null
                  "
                  class="mt-1 size-4"
                />
                Photo décorative, sans information utile
              </label>
              @if (visibleError(photo.description, attempted()); as message) {
                <p [id]="'photo-error-' + photo.id().value()" class="field-error">{{ message }}</p>
              }
              <button type="button" (click)="remove(photo.id().value())" class="btn-secondary mt-3">
                Retirer la photo {{ index + 1 }}
              </button>
            </div>
          </div>
        </fieldset>
      }
      @if (refusals().length > 0) {
        <div role="alert" class="mt-4 space-y-1 text-sm text-red-800">
          @for (refusal of refusals(); track $index) {
            <p class="wrap-anywhere">{{ refusal }}</p>
          }
        </div>
      }
      <div class="mt-4">
        @if (count() < mostPhotos) {
          <button
            #add
            type="button"
            id="add-photos"
            (click)="files().preparing() || picker.click()"
            [attr.aria-disabled]="files().preparing() ? 'true' : null"
            aria-describedby="photos-hint"
            class="btn-secondary"
          >
            Ajouter des photos
          </button>
        } @else {
          <p class="text-sm">Vous avez ajouté 3 photos, le maximum.</p>
        }
        <input
          #picker
          type="file"
          multiple
          hidden
          [accept]="acceptedTypes"
          (change)="choose(picker)"
        />
      </div>
      <p role="status" class="mt-2 text-sm text-slate-700">{{ files().progress() }}</p>
    </section>
  `,
})
export class PhotosField {
  readonly fields = input.required<ReviewFields>();
  readonly attempted = input.required<boolean>();
  readonly files = input.required<PhotoFiles>();

  private readonly shrinker = inject(PhotoShrinker);
  private readonly injector = inject(Injector);
  private destroyed = false;
  private readonly addButton = viewChild<ElementRef<HTMLElement>>('add');

  protected readonly mostPhotos = MOST_PHOTOS;
  protected readonly longestDescription = LONGEST_DESCRIPTION;
  protected readonly acceptedTypes = ACCEPTED_TYPES.join(',');
  protected readonly remainingText = remainingText;
  protected readonly visibleError = visibleError;
  protected readonly refusals = signal<string[]>([]);
  protected readonly count = computed(() => this.fields().photos().value().length);

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
  }

  protected describedBy(id: string): string {
    const photo = this.fields().photos[this.positionOf(id)];
    return photo && visibleError(photo.description, this.attempted())
      ? `photo-hint-${id} photo-error-${id}`
      : `photo-hint-${id}`;
  }

  /** Reduces the chosen files one after the other, as a phone has little memory, then leads to the first new one. */
  protected async choose(picker: HTMLInputElement): Promise<void> {
    const chosen = Array.from(picker.files ?? []);
    picker.value = '';
    if (chosen.length === 0 || this.files().preparing()) {
      return;
    }
    const refusals: string[] = [];
    const added: string[] = [];
    this.refusals.set([]);
    this.files().preparing.set(true);
    this.files().progress.set('Préparation des photos…');
    for (const file of chosen) {
      if (this.count() >= MOST_PHOTOS) {
        refusals.push(
          "Vous pouvez ajouter 3 photos au maximum : les suivantes n'ont pas été prises.",
        );
        break;
      }
      try {
        const photo = await this.shrinker.shrink(file);
        if (this.files().closed) {
          return;
        }
        const id = crypto.randomUUID();
        this.files().add(id, file.name, photo);
        this.fields()
          .photos()
          .value.update((photos) => [...photos, { id, description: '', decorative: false }]);
        added.push(id);
      } catch (error) {
        if (this.files().closed) {
          return;
        }
        const reason = error instanceof PhotoRefusal ? error.reason : 'unreadable';
        refusals.push(`${file.name} : ${REFUSALS[reason] ?? UNREADABLE}`);
      }
    }
    this.files().preparing.set(false);
    this.refusals.set(refusals);
    this.files().progress.set(
      added.length === 0
        ? ''
        : added.length === 1
          ? '1 photo ajoutée.'
          : `${added.length} photos ajoutées.`,
    );
    if (added.length > 0) {
      this.focusAfterRender(() => document.getElementById(`photo-description-${added[0]}`));
    }
  }

  protected remove(id: string): void {
    const position = this.positionOf(id);
    this.fields()
      .photos()
      .value.update((photos) => photos.filter((photo) => photo.id !== id));
    this.files().remove(id);
    this.refusals.set([]);
    this.files().progress.set('Photo retirée.');
    const next = this.fields().photos().value()[position];
    this.focusAfterRender(() =>
      next ? document.getElementById(`photo-${next.id}`) : this.addButton()?.nativeElement,
    );
  }

  private positionOf(id: string): number {
    return this.fields()
      .photos()
      .value()
      .findIndex((photo) => photo.id === id);
  }

  private focusAfterRender(target: () => HTMLElement | null | undefined): void {
    if (this.destroyed) {
      return;
    }
    afterNextRender(() => target()?.focus(), { injector: this.injector });
  }
}
