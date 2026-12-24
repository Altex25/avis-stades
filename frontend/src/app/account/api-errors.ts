import { HttpErrorResponse } from '@angular/common/http';

/** Invalid field reported by the API in the `errors` property of a problem detail. */
export interface ApiFieldError {
  field: string;
  code: string;
}

/** Field errors of an API error response, or an empty list. */
export function fieldErrors(error: unknown): ApiFieldError[] {
  if (error instanceof HttpErrorResponse && Array.isArray(error.error?.errors)) {
    return error.error.errors as ApiFieldError[];
  }
  return [];
}

/** Message for an error that is not attached to a field. */
export function generalErrorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse && error.status === 429) {
    return 'Trop de tentatives depuis votre connexion. Réessayez dans une heure.';
  }
  return 'Le service est momentanément indisponible. Réessayez dans quelques instants.';
}
