import { CostType, Criterion, TransportMode } from './review-api';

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

/** Values in display order. */
export const CRITERION_ORDER = Object.keys(CRITERIA) as Criterion[];
export const COST_ORDER = Object.keys(COSTS) as CostType[];
export const TRANSPORT_ORDER = Object.keys(TRANSPORTS) as TransportMode[];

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
