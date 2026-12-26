import { FieldState, FieldTree } from '@angular/forms/signals';
import { ReviewFields } from './review-draft';
import { COST_ORDER, CRITERION_ORDER, costLabel, criterionLabel } from './review-labels';

/** Step of the form, as it is named in the address. */
export type Step = 'visite' | 'couts' | 'notes' | 'commentaire' | 'relecture';

export interface StepDescription {
  id: Step;
  name: string;
  heading: string;
}

export const STEPS: StepDescription[] = [
  { id: 'visite', name: 'Visite', heading: 'Quand y êtes-vous allé ?' },
  { id: 'couts', name: 'Coûts', heading: 'Combien avez-vous dépensé ?' },
  { id: 'notes', name: 'Notes', heading: "Comment s'est passée votre visite ?" },
  { id: 'commentaire', name: 'Commentaire et photos', heading: 'Racontez votre visite' },
  { id: 'relecture', name: 'Relecture', heading: 'Relisez votre avis' },
];

/** Field of a step: its name for the server, its label, and the element that receives the focus. */
export interface StepField {
  name: string;
  label: string;
  target: string;
  state: (() => FieldState<unknown>) & FieldTree<unknown>;
}

/** Error listed above a step, with the element it leads to. */
export interface StepError {
  label: string;
  message: string;
  target: string;
}

/** Fields of a step, in the order of the page. */
export function fieldsOf(step: Step, fields: ReviewFields): StepField[] {
  switch (step) {
    case 'visite':
      return [
        field('visitedOn', 'Date de la visite', 'visitedOn', fields.visitedOn),
        field('transport', 'Mode de transport principal', 'transport', fields.transport),
        field('departureCity', 'Ville de départ', 'departureCity', fields.departureCity),
      ];
    case 'couts':
      return [
        field('costs', 'Coûts', `cost-${COST_ORDER[0]}`, fields.costs),
        ...COST_ORDER.map((type) =>
          field(`costs.${type}`, costLabel(type), `cost-${type}`, fields.costs[type]),
        ),
      ];
    case 'notes':
      return CRITERION_ORDER.map((criterion) =>
        field(
          `ratings.${criterion}`,
          criterionLabel(criterion),
          `rating-${criterion}-1`,
          fields.ratings[criterion],
        ),
      );
    case 'commentaire':
      return [
        field('comment', 'Commentaire', 'comment', fields.comment),
        field('photos', 'Photos', 'add-photos', fields.photos),
        ...fields
          .photos()
          .value()
          .map(({ id, decorative }, index) =>
            field(
              `photos.${index}`,
              `Photo ${index + 1}`,
              `photo-${decorative ? 'decorative' : 'description'}-${id}`,
              fields.photos[index].description,
            ),
          ),
      ];
    case 'relecture':
      return [];
  }
}

function field(name: string, label: string, target: string, state: unknown): StepField {
  return { name, label, target, state: state as StepField['state'] };
}

/** Errors of a step, one per field. */
export function errorsOf(step: Step, fields: ReviewFields): StepError[] {
  return fieldsOf(step, fields).flatMap(({ label, target, state }) => {
    const [error] = state().errors();
    return error ? [{ label, target, message: error.message ?? 'Vérifiez cette valeur.' }] : [];
  });
}

/**
 * Error to show under a field: all of them once the author has tried to go on, and before that only those of a field
 * already filled in and left.
 */
export function visibleError(state: () => FieldState<unknown>, attempted: boolean): string | null {
  const [error] = state().errors();
  if (!error || !(attempted || (state().touched() && error.kind !== 'required'))) {
    return null;
  }
  return error.message ?? 'Vérifiez cette valeur.';
}
