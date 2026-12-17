import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Observable, firstValueFrom } from 'rxjs';
import { AccountRole, Session } from '../account/session';

/** Account as administrators see it, with a masked address. */
export interface AdminAccount {
  id: string;
  pseudo: string;
  maskedEmail: string;
  role: AccountRole;
  registeredAt: string;
  roleChangedAt: string | null;
}

/** Entry of the role-change log; a pseudo is missing once its account is deleted. */
export interface RoleChange {
  changedAt: string;
  authorPseudo: string | null;
  accountPseudo: string | null;
  previousRole: AccountRole;
  newRole: AccountRole;
}

/** Code of an API problem detail, if any. */
export function problemCode(error: unknown): string | undefined {
  return error instanceof HttpErrorResponse ? error.error?.code : undefined;
}

/**
 * Administration routes of the API. A refusal means that the role of this session changed: the session is read
 * again so that the space and the header links follow the new role, then the error is passed on.
 */
@Injectable({ providedIn: 'root' })
export class AdminApi {
  private readonly http = inject(HttpClient);
  private readonly session = inject(Session);

  search(query: string): Promise<AdminAccount[]> {
    return this.request(this.http.get<AdminAccount[]>('api/admin/accounts', { params: { query } }));
  }

  account(id: string): Promise<AdminAccount> {
    return this.request(
      this.http.get<AdminAccount>(`api/admin/accounts/${encodeURIComponent(id)}`),
    );
  }

  team(): Promise<AdminAccount[]> {
    return this.request(this.http.get<AdminAccount[]>('api/admin/team'));
  }

  roleChanges(): Promise<RoleChange[]> {
    return this.request(this.http.get<RoleChange[]>('api/admin/role-changes'));
  }

  changeRole(id: string, role: AccountRole): Promise<AdminAccount> {
    return this.request(
      this.http.put<AdminAccount>(`api/admin/accounts/${encodeURIComponent(id)}/role`, { role }),
    );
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
