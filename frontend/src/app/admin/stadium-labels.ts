import { PhotoRefusal } from '../photos/photo-shrinker';
import { StadiumPhotoChange } from './admin-api';

const DAY = new Intl.DateTimeFormat('fr-FR', { dateStyle: 'long', timeZone: 'Europe/Paris' });

const ACTIONS: Record<StadiumPhotoChange['action'], string> = {
  ADDED: 'Ajoutée',
  REPLACED: 'Remplacée',
  EDITED: 'Crédit ou cadrage modifié',
  REMOVED: 'Retirée',
};

/** « Ajoutée le 26 décembre 2026 par karim_admin. », in Paris time. */
export function changeText(change: StadiumPhotoChange): string {
  const day = DAY.format(new Date(change.changedAt));
  return `${ACTIONS[change.action]} le ${day} par ${change.authorPseudo ?? 'un compte supprimé'}.`;
}

/** Reasons to refuse a file on the device, as error codes of the photo. */
export const REFUSAL_CODES: Record<PhotoRefusal['reason'], string> = {
  'wrong-type': 'wrong-type',
  'too-heavy': 'too-heavy',
  unreadable: 'invalid',
  'too-small': 'too-small',
  'not-landscape': 'not-landscape',
};

const ERRORS: Record<string, string> = {
  'photo.required': 'Choisissez une photo.',
  'photo.invalid': "Ce fichier n'est pas une image lisible.",
  'photo.wrong-type': "Ce format n'est pas accepté. Choisissez une photo JPEG, PNG ou WebP.",
  'photo.too-heavy': 'Cette photo dépasse 10 Mo.',
  'photo.too-large': "Ce fichier n'est pas une image lisible.",
  'photo.too-small': 'Cette photo est trop petite : il faut au moins 1 200 pixels de large.',
  'photo.not-landscape': 'Cette photo est verticale ou carrée. Choisissez une photo horizontale.',
  'author.required': "Indiquez l'auteur de la photo.",
  'author.too-long': "Le nom de l'auteur ne peut pas dépasser 100 caractères.",
  'author.invalid': 'Ce nom contient un caractère refusé.',
  'licence.required': 'Choisissez une licence.',
  'source.required': 'Indiquez le lien vers la source de la photo.',
  'source.invalid': 'Saisissez une adresse complète, qui commence par https://',
  'source.too-long': 'Le lien ne peut pas dépasser 500 caractères.',
};

/** Message for an invalid field of the stadium photo. */
export function photoErrorText(field: string, code: string): string {
  return ERRORS[`${field}.${code}`] ?? 'Cette valeur est refusée.';
}
