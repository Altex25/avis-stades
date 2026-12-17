import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Router, RouterLink } from '@angular/router';
import { FormField, form, required, submit } from '@angular/forms/signals';
import { generalErrorMessage } from '../account/api-errors';
import { retryDelayLabel } from '../account/login';
import { Session } from '../account/session';
import { problemCode } from '../admin/admin-api';
import { ShellNotice } from '../shell/shell-notice';
import { MyAccountApi } from './my-account-api';

/**
 * Screen « Supprimer mon compte », where the user confirms the deletion with their current password, compared as
 * typed. A refusal is explained in an alert that receives the focus; once deleted, the session is forgotten and the
 * home page announces the deletion.
 */
@Component({
  selector: 'app-account-deletion',
  imports: [FormField, RouterLink],
  templateUrl: './account-deletion.html',
})
export class AccountDeletion {
  private readonly api = inject(MyAccountApi);
  private readonly session = inject(Session);
  private readonly notice = inject(ShellNotice);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly errorElement = viewChild<ElementRef<HTMLElement>>('error');
  private readonly passwordElement = viewChild<ElementRef<HTMLInputElement>>('password');

  private readonly model = signal({ password: '' });
  protected readonly form = form(this.model, (path) => {
    required(path.password, { message: 'Saisissez votre mot de passe.' });
  });
  protected readonly attempted = signal(false);
  protected readonly refusal = signal<string | null>(null);
  protected readonly visitor = computed(() => this.session.loaded() && !this.session.user());

  protected fieldError(): string | null {
    const state = this.form.password();
    if (!state.invalid() || !(state.touched() || this.attempted())) {
      return null;
    }
    return state.errors()[0]?.message ?? null;
  }

  protected async delete(event: Event): Promise<void> {
    event.preventDefault();
    if (this.form().submitting()) {
      return;
    }
    this.attempted.set(true);
    this.refusal.set(null);
    if (this.form.password().invalid()) {
      afterNextRender(() => this.passwordElement()?.nativeElement.focus(), {
        injector: this.injector,
      });
      return;
    }
    await submit(this.form, {
      action: async () => {
        try {
          await this.api.delete(this.model().password);
        } catch (error) {
          this.refusal.set(refusalMessage(error));
          afterNextRender(() => this.errorElement()?.nativeElement.focus(), {
            injector: this.injector,
          });
          return undefined;
        }
        this.session.forget();
        await this.router.navigateByUrl('/');
        this.notice.announce(
          'Votre compte a été supprimé. Un e-mail de confirmation vous a été envoyé.',
        );
        return undefined;
      },
    });
  }
}

function refusalMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse && error.status === 429) {
    const seconds = Number(error.headers.get('Retry-After'));
    return `Trop d'essais. Réessayez dans ${retryDelayLabel(seconds > 0 ? seconds : 60)}.`;
  }
  switch (problemCode(error)) {
    case 'wrong-password':
      return 'Mot de passe incorrect.';
    case 'last-admin':
      return "Vous êtes le dernier administrateur. Nommez d'abord un autre administrateur dans l'Administration.";
    default:
      return generalErrorMessage(error);
  }
}
