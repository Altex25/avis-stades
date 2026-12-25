const HOME = '/';

/**
 * Page to go back to after signing in, taken from an address that anyone may have forged: only a path of the
 * application is kept, never the sign-in page itself, and anything else leads home.
 */
export function returnPath(value: string | null | undefined): string {
  if (!value || !/^\/(?![/\\])[^\\\p{Cc}]*$/u.test(value) || /^\/connexion(?![^?#/])/.test(value)) {
    return HOME;
  }
  return value;
}
