import { Component, computed, input } from '@angular/core';
import { FormField } from '@angular/forms/signals';
import { CostType } from './review-api';
import { ReviewFields, totalCost } from './review-draft';
import { COST_ORDER, costLabel, euros } from './review-labels';
import { visibleError } from './review-steps';

const HELP: Record<CostType, string> = {
  TRANSPORT: 'Train, essence, péage, car de supporters',
  TICKET: 'Votre place au stade',
  LODGING: 'Si vous avez dormi sur place',
  FOOD: 'Au stade et sur la route',
  OTHER: 'Écharpe, parking, consigne…',
};

/** Second step of a review: what the trip cost, item by item, with the total as it is typed. */
@Component({
  selector: 'app-costs-step',
  imports: [FormField],
  template: `
    <div
      role="group"
      aria-labelledby="step-title"
      aria-describedby="costs-hint costs-total"
      class="space-y-4"
    >
      <p id="costs-hint" class="text-slate-700">
        Indiquez le montant en euros pour vous seul, aller-retour, par exemple 12,50. Remplissez au
        moins un poste et laissez vides ceux que vous n'avez pas payés ; si rien ne vous a coûté,
        écrivez 0.
      </p>
      @if (groupError(); as message) {
        <p id="costs-error" class="field-error">{{ message }}</p>
      }
      @for (item of items(); track item.type) {
        <div>
          <label [for]="item.id" class="field-label">{{ item.label }}</label>
          <p [id]="item.id + '-hint'" class="field-hint">{{ item.help }}</p>
          <div class="mt-1 flex items-center gap-2">
            <input
              [id]="item.id"
              type="text"
              inputmode="decimal"
              autocomplete="off"
              [formField]="fields().costs[item.type]"
              [attr.aria-invalid]="item.error ? 'true' : null"
              [attr.aria-describedby]="item.describedBy"
              class="field-input mt-0"
            />
            <span aria-hidden="true" class="text-slate-700">€</span>
          </div>
          @if (item.ownError; as message) {
            <p [id]="item.id + '-error'" class="field-error">{{ message }}</p>
          }
        </div>
      }
      <p
        id="costs-total"
        class="flex justify-between rounded-md bg-slate-100 px-3 py-3 font-semibold"
      >
        <span class="font-medium">Total :</span>&ngsp;<span>{{ total() }}</span>
      </p>
    </div>
  `,
})
export class CostsStep {
  readonly fields = input.required<ReviewFields>();
  readonly attempted = input.required<boolean>();

  protected readonly total = computed(() => euros(totalCost(this.fields()().value()) ?? 0));
  protected readonly groupError = computed(() =>
    visibleError(this.fields().costs, this.attempted()),
  );
  protected readonly items = computed(() =>
    COST_ORDER.map((type, index) => {
      const id = `cost-${type}`;
      const ownError = visibleError(this.fields().costs[type], this.attempted());
      const groupError = index === 0 ? this.groupError() : null;
      return {
        type,
        id,
        label: costLabel(type),
        help: HELP[type],
        ownError,
        error: ownError ?? groupError,
        describedBy: [
          `${id}-hint`,
          ownError ? `${id}-error` : null,
          groupError ? 'costs-error' : null,
        ]
          .filter((other) => other)
          .join(' '),
      };
    }),
  );
}
