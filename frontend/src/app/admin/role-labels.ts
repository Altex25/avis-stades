import { AccountRole } from '../account/session';

const LABELS: Record<AccountRole, string> = {
  MEMBER: 'Membre',
  MODERATOR: 'Modérateur',
  ADMIN: 'Administrateur',
};

const DATE = new Intl.DateTimeFormat('fr-FR', {
  day: 'numeric',
  month: 'short',
  year: 'numeric',
  timeZone: 'Europe/Paris',
});

/** Name of a role, as a heading or a list item shows it. */
export function roleLabel(role: AccountRole): string {
  return LABELS[role];
}

/** Name of a role inside a sentence. */
export function roleLabelInSentence(role: AccountRole): string {
  return LABELS[role].toLowerCase();
}

/** Day of a date sent by the API, in Paris time, as in « 8 déc. 2026 ». */
export function formatDate(iso: string): string {
  return DATE.format(new Date(iso));
}
