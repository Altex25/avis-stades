import { Injectable, inject, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';

/** Role of an account: moderators handle reports, administrators also manage accounts. */
export type AccountRole = 'MEMBER' | 'MODERATOR' | 'ADMIN';

/** User signed in on this browser, and whether the session has been confirmed with a one-time code. */
export interface SignedInUser {
  pseudo: string;
  role: AccountRole;
  secondFactor: boolean;
}

/** Result of a request for a one-time code. */
export type CodeRequestOutcome =
  | { kind: 'sent'; maskedEmail: string; expiresAt: string }
  | { kind: 'throttled'; retryAfterSeconds: number }
  | { kind: 'not-allowed' }
  | { kind: 'unavailable' };

/** Result of a one-time code check. */
export type CodeOutcome =
  | { kind: 'confirmed' }
  | { kind: 'invalid'; remainingAttempts: number }
  | { kind: 'expired' }
  | { kind: 'unavailable' };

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
  private readonly read = signal(false);

  readonly user = this.current.asReadonly();

  /** Whether the session kept by the server has been read once, so that pages can tell a visitor apart. */
  readonly loaded = this.read.asReadonly();

  /** Reads the session kept by the server; an unreachable server leaves the visitor anonymous. */
  async load(): Promise<void> {
    if (!(await this.refresh())) {
      this.current.set(null);
    }
    this.read.set(true);
  }

  /** Reads the session again; the user stays as they were, and false is returned, when the server does not answer. */
  async refresh(): Promise<boolean> {
    try {
      const response = await firstValueFrom(
        this.http.get<SignedInUser>('api/session', { observe: 'response' }),
      );
      this.current.set(response.status === 200 ? response.body : null);
      return true;
    } catch {
      return false;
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

  /** Forgets the user without asking the server, once the server has already ended the session. */
  forget(): void {
    this.current.set(null);
    this.read.set(true);
  }

  /** Asks the server to e-mail a one-time code that confirms the session of a moderator or an administrator. */
  async requestCode(): Promise<CodeRequestOutcome> {
    try {
      const sent = await firstValueFrom(
        this.http.post<{ maskedEmail: string; expiresAt: string }>('api/session/code', {}),
      );
      return { kind: 'sent', maskedEmail: sent.maskedEmail, expiresAt: sent.expiresAt };
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 429) {
        return {
          kind: 'throttled',
          retryAfterSeconds: Number(error.headers.get('Retry-After')) || 60,
        };
      }
      if (error instanceof HttpErrorResponse && error.status === 403) {
        return { kind: 'not-allowed' };
      }
      return { kind: 'unavailable' };
    }
  }

  /** Sends the one-time code; once accepted, the session is confirmed and the user updated. */
  async confirmCode(code: string): Promise<CodeOutcome> {
    try {
      this.current.set(
        await firstValueFrom(
          this.http.post<SignedInUser>('api/session/code/verification', { code }),
        ),
      );
      return { kind: 'confirmed' };
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.error?.code === 'invalid-code') {
        return { kind: 'invalid', remainingAttempts: Number(error.error.remainingAttempts) };
      }
      if (error instanceof HttpErrorResponse && error.error?.code === 'code-expired') {
        return { kind: 'expired' };
      }
      return { kind: 'unavailable' };
    }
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
