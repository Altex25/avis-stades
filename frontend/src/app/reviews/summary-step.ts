import { Component, computed, input, output } from '@angular/core';
import { PhotoFiles } from './photo-files';
import { ReviewDraft, parseAmount, totalCost } from './review-draft';
import {
  COST_ORDER,
  CRITERION_ORDER,
  costLabel,
  criterionLabel,
  dayText,
  euros,
  transportLabel,
} from './review-labels';
import { Step } from './review-steps';

interface Part {
  step: Step;
  name: string;
  what: string;
  lines: { label: string; value: string }[];
}

/** Last step of a review: everything that will be published, with a way back to each part. */
@Component({
  selector: 'app-summary-step',
  template: `
    @for (part of parts(); track part.step) {
      <section class="border-t border-slate-200 py-4">
        <div class="flex items-center justify-between gap-4">
          <h2 class="text-lg font-semibold">{{ part.name }}</h2>
          <button type="button" (click)="edit.emit(part.step)" class="btn-secondary">
            Modifier<span class="sr-only"> {{ part.what }}</span>
          </button>
        </div>
        <dl class="mt-2">
          @for (line of part.lines; track line.label) {
            <div class="flex justify-between gap-4 py-1">
              <dt class="text-slate-700">{{ line.label }}</dt>
              <dd class="text-right font-medium wrap-anywhere">{{ line.value }}</dd>
            </div>
          }
        </dl>
        @if (part.step === 'commentaire') {
          <p class="whitespace-pre-line wrap-anywhere text-slate-700">{{ comment() }}</p>
          @if (draft().photos.length > 0) {
            <h3 class="mt-3 font-medium">Photos</h3>
            <ul role="list" class="mt-2 space-y-2">
              @for (photo of draft().photos; track photo.id) {
                <li data-photo-line class="flex items-center gap-3">
                  <img
                    [src]="files().get(photo.id)?.preview"
                    alt=""
                    class="h-16 w-20 shrink-0 rounded-md bg-slate-100 object-cover"
                  />
                  <span class="min-w-0 wrap-anywhere text-slate-700">{{
                    photo.decorative ? 'Décorative' : photo.description.trim()
                  }}</span>
                </li>
              }
            </ul>
          }
        }
      </section>
    }
    <p class="rounded-md bg-slate-100 p-3">
      Votre avis sera publié tout de suite sous le pseudo
      <span class="font-semibold wrap-anywhere">{{ pseudo() }}</span>. Vous ne pourrez plus le
      modifier, mais vous pourrez le supprimer depuis « Mon compte ».
    </p>
  `,
})
export class SummaryStep {
  readonly draft = input.required<ReviewDraft>();
  readonly pseudo = input.required<string>();
  readonly files = input.required<PhotoFiles>();
  readonly edit = output<Step>();

  protected readonly comment = computed(() => this.draft().comment.trim() || 'Aucun commentaire');

  protected readonly parts = computed<Part[]>(() => {
    const draft = this.draft();
    const city = draft.departureCity.trim();
    return [
      {
        step: 'visite',
        name: 'Visite',
        what: 'la visite',
        lines: [
          { label: 'Date', value: dayText(draft.visitedOn) },
          {
            label: 'Transport',
            value: draft.transport ? transportLabel(draft.transport) : 'Non renseigné',
          },
          { label: 'Ville de départ', value: city ? `${city} (non affichée)` : 'Non renseignée' },
        ],
      },
      {
        step: 'couts',
        name: 'Coûts',
        what: 'les coûts',
        lines: [
          ...COST_ORDER.flatMap((type) => {
            const amount = parseAmount(draft.costs[type]);
            return typeof amount === 'number'
              ? [{ label: costLabel(type), value: euros(amount) }]
              : [];
          }),
          { label: 'Total', value: euros(totalCost(draft) ?? 0) },
        ],
      },
      {
        step: 'notes',
        name: 'Notes',
        what: 'les notes',
        lines: CRITERION_ORDER.map((criterion) => ({
          label: criterionLabel(criterion),
          value:
            draft.ratings[criterion] === 'UNKNOWN'
              ? 'Je ne sais pas'
              : `${draft.ratings[criterion]} sur 5`,
        })),
      },
      {
        step: 'commentaire',
        name: 'Commentaire et photos',
        what: 'le commentaire et les photos',
        lines: draft.photos.length === 0 ? [{ label: 'Photos', value: 'Aucune' }] : [],
      },
    ];
  });
}
