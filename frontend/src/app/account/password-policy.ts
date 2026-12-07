/** Password rule shown to users, identical to the one enforced by the API (CNIL recommendation of 2022). */
export const PASSWORD_RULE =
  'Au moins 12 caractères mêlant majuscules, minuscules, chiffres et caractères spéciaux, ou 14 caractères mêlant majuscules, minuscules et chiffres, ou une phrase de passe de 20 caractères. 70 caractères au plus environ (72 octets).';

/** Message for a password longer than the 72 bytes that bcrypt takes into account. */
export const PASSWORD_TOO_LONG =
  'Mot de passe trop long : 72 octets au plus, soit environ 70 caractères (un caractère accentué compte double).';

/** One of the accepted password shapes; a password is strong when it matches at least one of them. */
export interface PasswordForm {
  label: string;
  matches: (password: string) => boolean;
}

const upper = (password: string) => /\p{Lu}/u.test(password);
const lower = (password: string) => /\p{Ll}/u.test(password);
const digit = (password: string) => /\p{Nd}/u.test(password);
const special = (password: string) => /[^\p{L}\p{Nd}]/u.test(password);
const length = (password: string) => Array.from(password).length;

/** Accepted password shapes, in the order shown to users. */
export const PASSWORD_FORMS: readonly PasswordForm[] = [
  {
    label: '12 caractères avec majuscule, minuscule, chiffre et caractère spécial',
    matches: (p) => length(p) >= 12 && upper(p) && lower(p) && digit(p) && special(p),
  },
  {
    label: '14 caractères avec majuscule, minuscule et chiffre',
    matches: (p) => length(p) >= 14 && upper(p) && lower(p) && digit(p),
  },
  {
    label: 'Une phrase de passe de 20 caractères, dont 8 différents',
    matches: (p) => length(p) >= 20 && new Set(Array.from(p)).size >= 8,
  },
];

/** Tells whether a password exceeds the 72 bytes, in UTF-8, accepted by the API. */
export function isTooLongPassword(password: string): boolean {
  return new TextEncoder().encode(password).length > 72;
}

/** Tells whether a password follows the rule enforced by the API. */
export function isStrongPassword(password: string): boolean {
  return !isTooLongPassword(password) && PASSWORD_FORMS.some((shape) => shape.matches(password));
}
