import { Injectable, inject, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';

/** User signed in on this browser. */
export interface SignedInUser {
  pseudo: string;
}

/** Result of a sign-in attempt, as the sign-in page reports it. */
export type SignInOutcome =
  | { kind: 'signed-in' }
  | { kind: 'invalid' }
  | { kind: 'unverified' }
  | { kind: 'throttled'; retryAfterSeconds: number }
  | { kind: 'unavailable' };

/** Session of the current user, held by the server in an HttpOnly cookie and mirrored here for the interface. */
@Injectable({ providedIn: 'root' })
export class Session {
  private readonly http = inject(HttpClient);
  private readonly current = signal<SignedInUser | null>(null);

  readonly user = this.current.asReadonly();

  /** Reads the session kept by the server; an unreachable server leaves the visitor anonymous. */
  async load(): Promise<void> {
    try {
      const response = await firstValueFrom(
        this.http.get<SignedInUser>('api/session', { observe: 'response' }),
      );
      this.current.set(response.status === 200 ? response.body : null);
    } catch {
      this.current.set(null);
    }
  }

  async signIn(email: string, password: string): Promise<SignInOutcome> {
    try {
      this.current.set(
        await firstValueFrom(this.http.post<SignedInUser>('api/session', { email, password })),
      );
      return { kind: 'signed-in' };
    } catch (error) {
      return failure(error);
    }
  }

  /**
   * Ends the session on the server, then reads it again: the sign-out deletes the CSRF cookie, and this request
   * brings a new one for the next sign-in. A failed request leaves the user signed in and is rethrown.
   */
  async signOut(): Promise<void> {
    await firstValueFrom(this.http.post('api/session/logout', null));
    this.current.set(null);
    await this.load();
  }
}

function failure(error: unknown): SignInOutcome {
  if (!(error instanceof HttpErrorResponse)) {
    return { kind: 'unavailable' };
  }
  if (error.status === 401) {
    return { kind: 'invalid' };
  }
  if (error.status === 403 && error.error?.code === 'email-not-verified') {
    return { kind: 'unverified' };
  }
  if (error.status === 429) {
    return { kind: 'throttled', retryAfterSeconds: Number(error.headers.get('Retry-After')) || 60 };
  }
  return { kind: 'unavailable' };
}
