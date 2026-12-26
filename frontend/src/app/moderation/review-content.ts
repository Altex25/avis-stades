import { Component, input } from '@angular/core';
import { Review } from '../reviews/review-api';
import {
  criterionLabel,
  dayText,
  euros,
  instantText,
  ratingText,
  transportLabel,
} from '../reviews/review-labels';
import { ReviewPhotos } from '../reviews/review-photos';

/** Everything that a review says, for the team that decides about it. */
@Component({
  selector: 'app-review-content',
  imports: [ReviewPhotos],
  template: `
    @if (review(); as shown) {
      @if (shown.demo) {
        <p class="mt-2 text-sm font-medium">Avis de démonstration</p>
      }
      <p class="mt-2 text-sm text-slate-600">
        Visite du {{ dayText(shown.visitedOn) }}, publié le
        {{ instantText(shown.publishedAt) }}
      </p>
      <p class="mt-3 rounded-lg bg-slate-100 p-4 whitespace-pre-line wrap-anywhere">
        {{ shown.comment ?? 'Sans commentaire' }}
      </p>
      <app-review-photos [photos]="shown.photos" [fullPath]="photosPath()" />
      @if (shown.rating !== null) {
        <p class="mt-3 font-medium">{{ ratingText(shown.rating) }}</p>
      }
      <ul role="list" class="mt-1 grid gap-x-6 gap-y-1 text-sm sm:grid-cols-2">
        @for (rating of shown.ratings; track rating.criterion) {
          <li>{{ criterionLabel(rating.criterion) }} : {{ rating.value }} sur 5</li>
        }
      </ul>
      @if (shown.totalCost !== null) {
        <p class="mt-2 text-sm">Déplacement : {{ euros(shown.totalCost) }}</p>
      }
      @if (shown.transport; as transport) {
        <p class="mt-2 text-sm">Transport : {{ transportLabel(transport).toLowerCase() }}</p>
      }
    }
  `,
  host: { class: 'block' },
})
export class ReviewContent {
  readonly review = input.required<Review>();
  /** Route of the API that leads to the whole photos. */
  readonly photosPath = input.required<string>();

  protected readonly criterionLabel = criterionLabel;
  protected readonly dayText = dayText;
  protected readonly euros = euros;
  protected readonly instantText = instantText;
  protected readonly ratingText = ratingText;
  protected readonly transportLabel = transportLabel;
}
