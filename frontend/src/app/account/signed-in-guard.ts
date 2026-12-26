import { inject } from '@angular/core';
import { toObservable } from '@angular/core/rxjs-interop';
import { CanActivateFn, Router } from '@angular/router';
import { filter, map, take } from 'rxjs';
import { Session } from './session';

/** Lets signed-in users through; a visitor signs in first, then comes back to the page they asked for. */
export const signedInGuard: CanActivateFn = (_route, state) => {
  const session = inject(Session);
  const router = inject(Router);
  return toObservable(session.loaded).pipe(
    filter((loaded) => loaded),
    take(1),
    map(
      () =>
        session.user() !== null ||
        router.createUrlTree(['/connexion'], { queryParams: { retour: state.url } }),
    ),
  );
};
