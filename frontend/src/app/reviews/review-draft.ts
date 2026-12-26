import { WritableSignal } from '@angular/core';
import { FieldTree, applyEach, form, required, validate } from '@angular/forms/signals';
import { CostType, Criterion, NewReview, TransportMode } from './review-api';
import { COST_ORDER, CRITERION_ORDER } from './review-labels';

/** Answer for a criterion: a rating, « Je ne sais pas », or nothing yet. */
export type RatingAnswer = '' | '1' | '2' | '3' | '4' | '5' | 'UNKNOWN';

/** What the author has typed so far, as it is shown in the fields. */
export interface ReviewDraft {
  visitedOn: string;
  transport: TransportMode | '';
  departureCity: string;
  costs: Record<CostType, string>;
  ratings: Record<Criterion, RatingAnswer>;
  comment: string;
  photos: PhotoDraft[];
}

/** What the author says about a photo; the photo itself is kept apart, under the same identifier. */
export interface PhotoDraft {
  id: string;
  description: string;
  decorative: boolean;
}

export type ReviewFields = FieldTree<ReviewDraft>;

export const EARLIEST_VISIT = '2000-01-01';
export const LONGEST_COMMENT = 2000;
export const LONGEST_DESCRIPTION = 150;
export const MOST_PHOTOS = 3;
const LONGEST_CITY = 100;
const HIGHEST_AMOUNT = 10_000;
const REFUSED = 'Cette valeur a été refusée, vérifiez-la et réessayez.';
const PHOTO_REFUSED = 'Cette photo a été refusée. Retirez-la ou choisissez-en une autre.';
const RATING_REQUIRED = 'Choisissez une note de 1 à 5.';

/** Message of each error of a field; for ratings and costs, the name stands for every criterion or item. */
const MESSAGES: Record<string, string> = {
  'visitedOn:required': 'Indiquez la date de votre visite.',
  'visitedOn:future': 'La date de la visite ne peut pas être dans le futur.',
  'visitedOn:too-old': 'Indiquez une date à partir du 1er janvier 2000.',
  'visitedOn:already-reviewed': 'Vous avez déjà donné votre avis sur ce stade pour cette date.',
  'departureCity:too-long': 'La ville ne peut pas dépasser 100 caractères.',
  'costs:required': 'Indiquez au moins un poste, ou 0 si rien ne vous a coûté.',
  'costs.:invalid': 'Indiquez un montant, par exemple 12,50.',
  'costs.:negative': 'Le montant ne peut pas être négatif.',
  'costs.:too-high': 'Le montant ne peut pas dépasser 10 000 €.',
  'ratings.REDUCED_MOBILITY:required': 'Choisissez une note de 1 à 5, ou « Je ne sais pas ».',
  'ratings.:required': RATING_REQUIRED,
  'ratings.:invalid': RATING_REQUIRED,
  'comment:too-long': 'Le commentaire ne peut pas dépasser 2 000 caractères.',
  'photos.:required': "Décrivez la photo, ou indiquez qu'elle est décorative.",
  'photos.:too-long': 'La description ne peut pas dépasser 150 caractères.',
  'photos.:invalid': PHOTO_REFUSED,
  'photos.:too-large': PHOTO_REFUSED,
};

const DAY_IN_PARIS = new Intl.DateTimeFormat('en-CA', { timeZone: 'Europe/Paris' });

export function emptyDraft(): ReviewDraft {
  return {
    visitedOn: '',
    transport: '',
    departureCity: '',
    costs: { TRANSPORT: '', TICKET: '', LODGING: '', FOOD: '', OTHER: '' },
    ratings: {
      ATMOSPHERE: '',
      CATERING: '',
      ACCESS: '',
      COMFORT: '',
      VALUE_FOR_MONEY: '',
      REDUCED_MOBILITY: '',
    },
    comment: '',
    photos: [],
  };
}

/** Current day in Paris, as `2026-12-25`, wherever the reader is: the server applies the same limit. */
export function todayInParis(): string {
  return DAY_IN_PARIS.format(new Date());
}

const AMOUNT = /^(-?)(\d{1,3}(?:\s\d{3})+|\d+)(?:(?:[.,]|\s*€\s*)(\d{1,2}))?\s*€?$/;

/**
 * Reads an amount as people write it: « 12,50 », « 12.50 », « 12€50 », « 1 200 € ». Spaces only separate thousands, so
 * that « 12 50 » is refused rather than read as 1,250. An empty field gives null.
 */
export function parseAmount(text: string): number | null | 'invalid' {
  if (text.trim() === '') {
    return null;
  }
  const [amount, sign, euros, cents] = AMOUNT.exec(text.trim()) ?? [];
  return amount ? Number(`${sign}${euros.replace(/\s/g, '')}.${cents ?? 0}`) : 'invalid';
}

function acceptedAmount(text: string): number | null {
  const amount = parseAmount(text);
  return typeof amount === 'number' && amount >= 0 ? amount : null;
}

/** Sum of the amounts that can be read, or null without any. */
export function totalCost(draft: ReviewDraft): number | null {
  const cents = COST_ORDER.map((type) => acceptedAmount(draft.costs[type]))
    .filter((amount) => amount !== null)
    .map((amount) => Math.round(amount * 100));
  return cents.length === 0 ? null : cents.reduce((sum, amount) => sum + amount, 0) / 100;
}

/** Average of the rated criteria, or null without any. */
export function overallRating(draft: ReviewDraft): number | null {
  const ratings = CRITERION_ORDER.map((criterion) => Number(draft.ratings[criterion])).filter(
    (rating) => rating > 0,
  );
  return ratings.length === 0
    ? null
    : ratings.reduce((sum, rating) => sum + rating, 0) / ratings.length;
}

/** Review to send, without what the author left out. */
export function toSubmission(id: string, draft: ReviewDraft): NewReview {
  const ratings: NewReview['ratings'] = {};
  for (const criterion of CRITERION_ORDER) {
    const rating = Number(draft.ratings[criterion]);
    if (rating > 0) {
      ratings[criterion] = rating;
    }
  }
  const costs: NewReview['costs'] = {};
  for (const type of COST_ORDER) {
    const amount = acceptedAmount(draft.costs[type]);
    if (amount !== null) {
      costs[type] = amount;
    }
  }
  const departureCity = draft.departureCity.trim();
  const comment = draft.comment.trim();
  return {
    id,
    visitedOn: draft.visitedOn,
    ratings,
    costs,
    ...(draft.transport && { transport: draft.transport }),
    ...(departureCity && { departureCity }),
    ...(comment && { comment }),
    ...(draft.photos.length > 0 && {
      photos: draft.photos.map(({ description, decorative }) =>
        decorative ? { decorative } : { description: description.trim() },
      ),
    }),
  };
}

/** Error of a field, whether it is found here or by the server, which uses the same names and codes. */
export function fieldError(name: string, code: string): { kind: string; message: string } {
  const message =
    MESSAGES[`${name}:${code}`] ?? MESSAGES[`${name.replace(/\..*/, '.')}:${code}`] ?? REFUSED;
  return { kind: code, message };
}

function amountError(name: string, text: string): { kind: string; message: string } | null {
  const amount = parseAmount(text);
  if (amount === null) {
    return null;
  }
  if (amount === 'invalid') {
    return fieldError(name, 'invalid');
  }
  if (amount < 0) {
    return fieldError(name, 'negative');
  }
  return amount > HIGHEST_AMOUNT ? fieldError(name, 'too-high') : null;
}

/** Form over a draft, with the rules that the server applies too. Call it where injection is possible. */
export function reviewFields(draft: WritableSignal<ReviewDraft>): ReviewFields {
  return form(draft, (path) => {
    required(path.visitedOn, fieldError('visitedOn', 'required'));
    validate(path.visitedOn, ({ value }) => {
      if (value() === '') {
        return null;
      }
      if (value() > todayInParis()) {
        return fieldError('visitedOn', 'future');
      }
      return value() < EARLIEST_VISIT ? fieldError('visitedOn', 'too-old') : null;
    });
    validate(path.departureCity, ({ value }) =>
      value().trim().length > LONGEST_CITY ? fieldError('departureCity', 'too-long') : null,
    );
    validate(path.costs, ({ value }) =>
      COST_ORDER.every((type) => value()[type].trim() === '')
        ? fieldError('costs', 'required')
        : null,
    );
    for (const type of COST_ORDER) {
      validate(path.costs[type], ({ value }) => amountError(`costs.${type}`, value()));
    }
    for (const criterion of CRITERION_ORDER) {
      required(path.ratings[criterion], fieldError(`ratings.${criterion}`, 'required'));
    }
    validate(path.comment, ({ value }) =>
      value().trim().length > LONGEST_COMMENT ? fieldError('comment', 'too-long') : null,
    );
    applyEach(path.photos, (photo) => {
      validate(photo.description, ({ value, valueOf }) => {
        if (valueOf(photo.decorative)) {
          return null;
        }
        const length = value().trim().length;
        if (length === 0) {
          return fieldError('photos.', 'required');
        }
        return length > LONGEST_DESCRIPTION ? fieldError('photos.', 'too-long') : null;
      });
    });
  });
}
