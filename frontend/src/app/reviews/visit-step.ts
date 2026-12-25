import { Component, computed, input } from '@angular/core';
import { FormField } from '@angular/forms/signals';
import { ReviewFields, todayInParis } from './review-draft';
import { TRANSPORT_ORDER, transportLabel } from './review-labels';
import { visibleError } from './review-steps';

/** First step of a review: when, how and from where the author came. */
@Component({
  selector: 'app-visit-step',
  imports: [FormField],
  template: `
    <div>
      <label for="visitedOn" class="field-label">Date de la visite (obligatoire)</label>
      <input
        id="visitedOn"
        type="date"
        min="2000-01-01"
        [attr.max]="today"
        [formField]="fields().visitedOn"
        [attr.aria-invalid]="dateError() ? 'true' : null"
        [attr.aria-describedby]="dateError() ? 'visitedOn-error' : null"
        class="field-input"
      />
      @if (dateError(); as message) {
        <p id="visitedOn-error" class="field-error">{{ message }}</p>
      }
    </div>
    <div>
      <label for="transport" class="field-label">Mode de transport principal (facultatif)</label>
      <select id="transport" [formField]="fields().transport" class="field-input bg-white">
        <option value="">Non renseigné</option>
        @for (mode of modes; track mode) {
          <option [value]="mode">{{ transportLabel(mode) }}</option>
        }
      </select>
    </div>
    <div>
      <label for="departureCity" class="field-label">Ville de départ (facultatif)</label>
      <p id="departureCity-hint" class="field-hint">
        Elle ne sera pas affichée avec votre avis. Elle servira à estimer l'empreinte carbone des
        déplacements.
      </p>
      <input
        id="departureCity"
        type="text"
        autocomplete="address-level2"
        [formField]="fields().departureCity"
        [attr.aria-invalid]="cityError() ? 'true' : null"
        [attr.aria-describedby]="
          cityError() ? 'departureCity-hint departureCity-error' : 'departureCity-hint'
        "
        class="field-input"
      />
      @if (cityError(); as message) {
        <p id="departureCity-error" class="field-error">{{ message }}</p>
      }
    </div>
  `,
  host: { class: 'block space-y-5' },
})
export class VisitStep {
  readonly fields = input.required<ReviewFields>();
  readonly attempted = input.required<boolean>();

  protected readonly today = todayInParis();
  protected readonly modes = TRANSPORT_ORDER;
  protected readonly transportLabel = transportLabel;
  protected readonly dateError = computed(() =>
    visibleError(this.fields().visitedOn, this.attempted()),
  );
  protected readonly cityError = computed(() =>
    visibleError(this.fields().departureCity, this.attempted()),
  );
}
