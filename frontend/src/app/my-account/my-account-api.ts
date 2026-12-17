import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Observable, firstValueFrom } from 'rxjs';
import { AccountRole, Session } from '../account/session';

/** Account of the signed-in user, as its holder sees it. */
export interface MyAccount {
  pseudo: string;
  email: string;
  role: AccountRole;
  registeredAt: string;
}

/**
 * Routes of the API on the account of the signed-in user. A refusal means that the session has ended, for instance
 * because the account was deleted from another browser: the session is read again so that the pages invite to sign
 * in, then the error is passed on.
 */
@Injectable({ providedIn: 'root' })
export class MyAccountApi {
  private readonly http = inject(HttpClient);
  private readonly session = inject(Session);

  account(): Promise<MyAccount> {
    return this.request(this.http.get<MyAccount>('api/account'));
  }

  /** Deletes the account, confirmed by its current password; the server ends the session. */
  async delete(password: string): Promise<void> {
    await this.request(this.http.post('api/account/deletion', { password }));
  }

  private async request<T>(call: Observable<T>): Promise<T> {
    try {
      return await firstValueFrom(call);
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 403) {
        await this.session.load();
      }
      throw error;
    }
  }
}
