import { reasonLabel } from '../reviews/review-labels';
import { Decision, ReasonCount } from './moderation-api';

const DAY = new Intl.DateTimeFormat('en-US', {
  year: 'numeric',
  month: 'numeric',
  day: 'numeric',
  timeZone: 'Europe/Paris',
});
const ONE_DAY = 86_400_000;

/** Rank of the day of an instant in Paris, so that two days can be subtracted. */
function dayNumber(instant: Date): number {
  const parts = Object.fromEntries(
    DAY.formatToParts(instant).map(({ type, value }) => [type, Number(value)]),
  );
  return Date.UTC(parts['year'], parts['month'] - 1, parts['day']) / ONE_DAY;
}

/** How long ago something happened, in days of Paris. */
export function sinceText(instant: string, now = new Date()): string {
  const days = dayNumber(now) - dayNumber(new Date(instant));
  if (days <= 0) {
    return "aujourd'hui";
  }
  return days === 1 ? 'hier' : `il y a ${days} jours`;
}

/** « Gardé », « Masqué · propos injurieux », « Rétabli » or « Supprimé · propos injurieux ». */
export function outcomeText({ outcome, ground }: Pick<Decision, 'outcome' | 'ground'>): string {
  switch (outcome) {
    case 'KEPT':
      return 'Gardé';
    case 'HIDDEN':
      return ground ? `Masqué · ${reasonLabel(ground).toLowerCase()}` : 'Masqué';
    case 'RESTORED':
      return 'Rétabli';
    case 'DELETED':
      return ground ? `Supprimé · ${reasonLabel(ground).toLowerCase()}` : 'Supprimé';
  }
}

/** Reasons with how many times each was given: « Propos injurieux × 3, Hors sujet × 1 ». */
export function reasonsText(reasons: ReasonCount[]): string {
  return reasons.map(({ reason, count }) => `${reasonLabel(reason)} × ${count}`).join(', ');
}
