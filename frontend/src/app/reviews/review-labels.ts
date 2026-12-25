import { CostType, Criterion, ReportReason, Review, TransportMode } from './review-api';

const CRITERIA: Record<Criterion, string> = {
  ATMOSPHERE: 'Ambiance',
  CATERING: 'Restauration',
  ACCESS: 'Accès',
  COMFORT: 'Confort',
  VALUE_FOR_MONEY: 'Rapport qualité-prix',
  REDUCED_MOBILITY: 'Accessibilité PMR',
};

const COSTS: Record<CostType, string> = {
  TRANSPORT: 'Transport',
  TICKET: 'Billet',
  LODGING: 'Hébergement',
  FOOD: 'Restauration',
  OTHER: 'Autres',
};

const TRANSPORTS: Record<TransportMode, string> = {
  CAR: 'Voiture',
  CARPOOL: 'Covoiturage',
  TRAIN: 'Train',
  SUPPORTER_COACH: 'Car de supporters',
  PLANE: 'Avion',
  PUBLIC_TRANSPORT: 'Transports en commun',
  WALK_OR_BIKE: 'À pied ou à vélo',
  OTHER: 'Autre',
};

const REASONS: Record<ReportReason, string> = {
  FAKE: 'Faux avis',
  OFFENSIVE: 'Propos injurieux',
  OFF_TOPIC: 'Hors sujet',
  PERSONAL_DATA: 'Données personnelles',
  OTHER: 'Autre',
};

/** Values in display order. */
export const CRITERION_ORDER = Object.keys(CRITERIA) as Criterion[];
export const COST_ORDER = Object.keys(COSTS) as CostType[];
export const TRANSPORT_ORDER = Object.keys(TRANSPORTS) as TransportMode[];

export const REASON_ORDER = Object.keys(REASONS) as ReportReason[];

const COUNT = new Intl.NumberFormat('fr-FR');
const AVERAGE = new Intl.NumberFormat('fr-FR', {
  minimumFractionDigits: 1,
  maximumFractionDigits: 1,
});
const EUROS = new Intl.NumberFormat('fr-FR', {
  style: 'currency',
  currency: 'EUR',
  maximumFractionDigits: 0,
});
const EUROS_AND_CENTS = new Intl.NumberFormat('fr-FR', { style: 'currency', currency: 'EUR' });
const DAY = new Intl.DateTimeFormat('fr-FR', { dateStyle: 'long', timeZone: 'UTC' });
const INSTANT = new Intl.DateTimeFormat('fr-FR', { dateStyle: 'long', timeZone: 'Europe/Paris' });

export function criterionLabel(criterion: Criterion): string {
  return CRITERIA[criterion];
}

export function costLabel(type: CostType): string {
  return COSTS[type];
}

export function transportLabel(mode: TransportMode): string {
  return TRANSPORTS[mode];
}

export function reasonLabel(reason: ReportReason): string {
  return REASONS[reason];
}

/** Whether this user wrote the review: a pseudo belongs to one account, whatever its case. */
export function isOwnReview(review: Review, user: { pseudo: string } | null): boolean {
  return user !== null && review.author?.toLowerCase() === user.pseudo.toLowerCase();
}

/** How many characters are left in a text, or how many are too many. */
export function remainingText(text: string, longest: number): string {
  const left = longest - text.trim().length;
  const many = Math.abs(left) > 1 ? 's' : '';
  return left < 0
    ? `${COUNT.format(-left)} caractère${many} en trop`
    : `${COUNT.format(left)} caractère${many} restant${many}`;
}

/** Average written in full, always with one decimal: « 4,0 sur 5 ». */
export function ratingText(average: number): string {
  return `${AVERAGE.format(average)} sur 5`;
}

/** Amount in euros, with cents only when there are some. */
export function euros(amount: number): string {
  return (Number.isInteger(amount) ? EUROS : EUROS_AND_CENTS).format(amount);
}

/** Day given without time by the API, the same whatever the time zone of the reader. */
export function dayText(date: string): string {
  return DAY.format(new Date(date));
}

/** Day of an instant, in Paris. */
export function instantText(instant: string): string {
  return INSTANT.format(new Date(instant));
}
