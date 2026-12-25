import { Component, input } from '@angular/core';
import { instantText } from '../reviews/review-labels';
import { Decision } from './moderation-api';
import { outcomeText } from './moderation-labels';

/** What was decided, when, why and by whom. */
@Component({
  selector: 'app-decision-entry',
  template: `
    <p>
      <span class="font-medium">{{ outcomeText(decision()) }}</span>
      <span class="text-sm text-slate-600">
        le {{ instantText(decision().decidedAt) }}, par
        {{ decision().moderator ?? 'un compte supprimé' }}</span
      >
    </p>
    @if (decision().statement; as statement) {
      <p class="whitespace-pre-line wrap-anywhere text-slate-700">{{ statement }}</p>
    } @else {
      <p class="text-slate-600">
        {{ decision().erased ? "Motivation effacée avec l'avis" : 'Sans motivation' }}
      </p>
    }
  `,
  host: { class: 'block' },
})
export class DecisionEntry {
  readonly decision = input.required<Decision>();

  protected readonly outcomeText = outcomeText;
  protected readonly instantText = instantText;
}
