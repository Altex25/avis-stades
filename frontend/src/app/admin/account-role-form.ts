import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  effect,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { Title } from '@angular/platform-browser';
import { Router, RouterLink } from '@angular/router';
import { generalErrorMessage } from '../account/api-errors';
import { AccountRole, Session } from '../account/session';
import { AdminAccount, AdminApi, problemCode } from './admin-api';
import { AdminNotice } from './admin-notice';
import { formatDate, roleLabel, roleLabelInSentence } from './role-labels';

interface RoleOption {
  role: AccountRole;
  rights: string;
}

const OPTIONS: RoleOption[] = [
  { role: 'MEMBER', rights: 'Donne et signale des avis.' },
  {
    role: 'MODERATOR',
    rights:
      'Traite les signalements et les avis en attente. Code à usage unique demandé à chaque connexion.',
  },
  {
    role: 'ADMIN',
    rights: 'Modère et gère les rôles des comptes. Code à usage unique demandé à chaque connexion.',
  },
];

/**
 * Page of one account, where an administrator chooses its role among three native radio buttons. A saved change
 * takes the administrator back to the administration page with a confirmation; a refusal is explained here and
 * receives the focus. Changing one's own role reads the session again, so that the space follows the new role. The
 * page title names the account once it is loaded.
 */
@Component({
  selector: 'app-account-role-form',
  imports: [RouterLink],
  templateUrl: './account-role-form.html',
})
export class AccountRoleForm {
  private readonly api = inject(AdminApi);
  private readonly session = inject(Session);
  private readonly notice = inject(AdminNotice);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly title = inject(Title);
  private readonly errorElement = viewChild<ElementRef<HTMLElement>>('error');

  readonly id = input.required<string>();

  protected readonly options = OPTIONS;
  protected readonly account = signal<AdminAccount | null>(null);
  protected readonly loadError = signal<string | null>(null);
  protected readonly chosen = signal<AccountRole>('MEMBER');
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly roleLabel = roleLabel;
  protected readonly roleLabelInSentence = roleLabelInSentence;
  protected readonly formatDate = formatDate;

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected choose(role: AccountRole): void {
    this.chosen.set(role);
  }

  protected async save(event: Event): Promise<void> {
    event.preventDefault();
    const account = this.account();
    if (!account || this.saving()) {
      return;
    }
    const role = this.chosen();
    if (role === account.role) {
      await this.router.navigate(['/administration']);
      return;
    }
    this.saving.set(true);
    this.error.set(null);
    try {
      const changed = await this.api.changeRole(account.id, role);
      this.notice.announce(
        `${changed.pseudo} a maintenant le rôle ${roleLabelInSentence(changed.role)}. Un e-mail le lui annonce, ` +
          "et le changement s'applique dès sa prochaine action.",
      );
      if (this.session.user()?.pseudo === account.pseudo) {
        await this.session.load();
      }
      await this.router.navigate(['/administration']);
    } catch (error) {
      this.error.set(this.refusal(error, account));
      afterNextRender(() => this.errorElement()?.nativeElement.focus(), {
        injector: this.injector,
      });
    } finally {
      this.saving.set(false);
    }
  }

  private refusal(error: unknown, account: AdminAccount): string {
    switch (problemCode(error)) {
      case 'last-admin':
        return `${account.pseudo} est le dernier administrateur. Nommez d'abord un autre administrateur avant de lui retirer ce rôle.`;
      case 'account-not-found':
        return "Ce compte n'existe plus.";
      case 'account-not-verified':
        return "Ce compte n'a pas encore confirmé son adresse e-mail : son rôle ne peut pas changer.";
      default:
        return generalErrorMessage(error);
    }
  }

  private async load(id: string): Promise<void> {
    this.account.set(null);
    this.loadError.set(null);
    try {
      const account = await this.api.account(id);
      this.account.set(account);
      this.chosen.set(account.role);
      this.title.setTitle(`Rôle de ${account.pseudo} · Avis Stades`);
    } catch (error) {
      this.loadError.set(
        problemCode(error) === 'account-not-found'
          ? "Ce compte n'existe plus."
          : generalErrorMessage(error),
      );
    }
  }
}
