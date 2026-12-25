import { Component, computed, input } from '@angular/core';
import { FormField } from '@angular/forms/signals';
import { RatingAnswer, ReviewFields } from './review-draft';
import { CRITERION_ORDER, criterionLabel } from './review-labels';
import { visibleError } from './review-steps';

interface Choice {
  value: RatingAnswer;
  label: string;
  meaning?: string;
}

const SCALE: Choice[] = [
  { value: '1', label: '1', meaning: 'très décevant' },
  { value: '2', label: '2' },
  { value: '3', label: '3' },
  { value: '4', label: '4' },
  { value: '5', label: '5', meaning: 'excellent' },
];

/** Third step of a review: one group of native radio buttons per criterion, none of them chosen beforehand. */
@Component({
  selector: 'app-ratings-step',
  imports: [FormField],
  template: `
    <p id="ratings-hint" class="text-slate-700">
      Une réponse est obligatoire pour chaque critère. 1 = très décevant, 5 = excellent.
    </p>
    @for (group of groups(); track group.criterion) {
      <fieldset
        class="mt-4 border-t border-slate-200 pt-4"
        [attr.aria-describedby]="
          group.error ? 'ratings-hint rating-' + group.criterion + '-error' : 'ratings-hint'
        "
      >
        <legend class="float-left font-medium">{{ group.label }}</legend>
        <div class="clear-both flex flex-wrap gap-2 pt-2">
          @for (choice of group.choices; track choice.value) {
            <label class="relative">
              <input
                type="radio"
                [id]="'rating-' + group.criterion + '-' + choice.value"
                [value]="choice.value"
                [attr.aria-label]="choice.meaning ? choice.label + ', ' + choice.meaning : null"
                [formField]="fields().ratings[group.criterion]"
                class="peer absolute inset-0 size-full cursor-pointer opacity-0"
              />
              <span
                class="flex h-11 min-w-11 items-center justify-center rounded-md border border-slate-500 px-3 font-semibold peer-checked:border-slate-900 peer-checked:bg-slate-900 peer-checked:text-white peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-blue-700 forced-colors:peer-checked:bg-[Highlight] forced-colors:peer-checked:text-[HighlightText] forced-colors:peer-checked:forced-color-adjust-none"
                >{{ choice.label }}</span
              >
            </label>
          }
        </div>
        @if (group.error; as message) {
          <p [id]="'rating-' + group.criterion + '-error'" class="field-error">{{ message }}</p>
        }
      </fieldset>
    }
  `,
})
export class RatingsStep {
  readonly fields = input.required<ReviewFields>();
  readonly attempted = input.required<boolean>();

  protected readonly groups = computed(() =>
    CRITERION_ORDER.map((criterion) => ({
      criterion,
      label: criterionLabel(criterion),
      choices:
        criterion === 'REDUCED_MOBILITY'
          ? [...SCALE, { value: 'UNKNOWN', label: 'Je ne sais pas' } as Choice]
          : SCALE,
      error: visibleError(this.fields().ratings[criterion], this.attempted()),
    })),
  );
}
