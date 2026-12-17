import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { generalErrorMessage } from '../account/api-errors';
import { Session } from '../account/session';
import { formatDate, roleLabel } from '../admin/role-labels';
import { MyAccount, MyAccountApi } from './my-account-api';

/**
 * Page « Mon compte »: the profile and security of the signed-in user, and the way to delete the account. A visitor
 * is invited to sign in, without any request; the account is read again whenever the session changes.
 */
@Component({
  selector: 'app-my-account',
  imports: [RouterLink],
  templateUrl: './my-account.html',
})
export class MyAccountPage {
  private readonly api = inject(MyAccountApi);
  private readonly session = inject(Session);

  protected readonly account = signal<MyAccount | null>(null);
  protected readonly loadError = signal<string | null>(null);
  protected readonly visitor = computed(() => this.session.loaded() && !this.session.user());

  protected readonly roleLabel = roleLabel;
  protected readonly formatDate = formatDate;

  constructor() {
    effect(() => {
      const user = this.session.user();
      untracked(() => {
        this.account.set(null);
        this.loadError.set(null);
        if (user) {
          void this.load();
        }
      });
    });
  }

  private async load(): Promise<void> {
    try {
      this.account.set(await this.api.account());
    } catch (error) {
      this.loadError.set(generalErrorMessage(error));
    }
  }
}
