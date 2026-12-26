import { inject } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { ResolveFn } from '@angular/router';
import { generalErrorMessage } from '../account/api-errors';
import { StadiumApi, StadiumDetails } from './stadium-api';

/** Stadium of the address, or why it is missing: an unknown stadium has no `error`. */
export type StadiumLookup =
  { stadium: StadiumDetails; error: null } | { stadium: null; error: string | null };

/**
 * Loads the stadium before its page opens, so that the title and the heading that receives the focus already name it.
 * A failure is part of the result: the navigation always ends on a page that explains it.
 */
export const stadiumResolver: ResolveFn<StadiumLookup> = async (route) => {
  try {
    const stadium = await inject(StadiumApi).stadium(route.paramMap.get('slug')!);
    return { stadium, error: null };
  } catch (error) {
    const unknown = error instanceof HttpErrorResponse && error.status === 404;
    return { stadium: null, error: unknown ? null : generalErrorMessage(error) };
  }
};

/** Heading of the page, also used as its title. */
export function stadiumHeading(lookup: StadiumLookup): string {
  if (lookup.stadium) {
    return lookup.stadium.name;
  }
  return lookup.error ? 'Stade indisponible' : 'Stade introuvable';
}

/** Title of the page, read from the lookup resolved by the parent route. */
export const stadiumTitle: ResolveFn<string> = (route) =>
  stadiumHeading(route.parent!.data['lookup'] as StadiumLookup);
