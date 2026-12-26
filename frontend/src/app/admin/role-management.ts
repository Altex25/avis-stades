import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { generalErrorMessage } from '../account/api-errors';
import { AccountRole } from '../account/session';
import { AdminAccount, AdminApi, RoleChange } from './admin-api';
import { AdminNav } from './admin-nav';
import { AdminNotice } from './admin-notice';
import { formatDate, roleLabel, roleLabelInSentence } from './role-labels';

/**
 * Landing page of the administration: the team, a search to add someone to it, and the latest changes of role. The
 * confirmation of a change made on an account page is shown here and receives the focus.
 */
@Component({
  selector: 'app-role-management',
  imports: [AdminNav, RouterLink],
  templateUrl: './role-management.html',
})
export class RoleManagement {
  private readonly api = inject(AdminApi);
  private readonly injector = inject(Injector);
  private readonly confirmationElement = viewChild<ElementRef<HTMLElement>>('confirmation');
  private readonly searchField = viewChild<ElementRef<HTMLInputElement>>('searchField');

  protected readonly confirmation = signal(inject(AdminNotice).take());
  protected readonly team = signal<AdminAccount[] | null>(null);
  protected readonly changes = signal<RoleChange[] | null>(null);
  protected readonly teamError = signal<string | null>(null);
  protected readonly changesError = signal<string | null>(null);

  protected readonly query = signal('');
  protected readonly queryMissing = signal(false);
  protected readonly searching = signal(false);
  protected readonly searched = signal<string | null>(null);
  protected readonly results = signal<AdminAccount[]>([]);
  protected readonly searchError = signal<string | null>(null);

  protected readonly roleLabel = roleLabel;
  protected readonly roleLabelInSentence = roleLabelInSentence;
  protected readonly formatDate = formatDate;

  constructor() {
    void this.loadTeam();
    void this.loadChanges();
    if (this.confirmation()) {
      afterNextRender(() => this.confirmationElement()?.nativeElement.focus(), {
        injector: this.injector,
      });
    }
  }

  protected updateQuery(event: Event): void {
    this.query.set((event.target as HTMLInputElement).value);
  }

  protected async search(event: Event): Promise<void> {
    event.preventDefault();
    const typed = this.query().trim();
    if (!typed) {
      this.queryMissing.set(false);
      afterNextRender(() => this.queryMissing.set(true), { injector: this.injector });
      this.searchField()?.nativeElement.focus();
      return;
    }
    if (this.searching()) {
      return;
    }
    this.queryMissing.set(false);
    this.searching.set(true);
    this.searchError.set(null);
    try {
      this.results.set(await this.api.search(typed));
      this.searched.set(typed);
    } catch (error) {
      this.searched.set(null);
      this.searchError.set(generalErrorMessage(error));
    } finally {
      this.searching.set(false);
    }
  }

  protected resultCount(): string {
    const count = this.results().length;
    if (count === 0) {
      return `Aucun compte ne correspond à « ${this.searched()} ».`;
    }
    return count === 1 ? '1 compte trouvé' : `${count} comptes trouvés`;
  }

  protected changedRole(role: AccountRole): string {
    return roleLabelInSentence(role);
  }

  private async loadTeam(): Promise<void> {
    try {
      this.team.set(await this.api.team());
    } catch (error) {
      this.teamError.set(generalErrorMessage(error));
    }
  }

  private async loadChanges(): Promise<void> {
    try {
      this.changes.set(await this.api.roleChanges());
    } catch (error) {
      this.changesError.set(generalErrorMessage(error));
    }
  }
}
