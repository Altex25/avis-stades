import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { FormField, email, form, required, submit } from '@angular/forms/signals';
import { firstValueFrom } from 'rxjs';
import { generalErrorMessage } from './api-errors';

/** Asks for a new verification link; the answer never tells whether the address has an account. */
@Component({
  selector: 'app-resend-link',
  imports: [FormField],
  templateUrl: './resend-link.html',
})
export class ResendLink {
  private readonly http = inject(HttpClient);
  private readonly injector = inject(Injector);
  private readonly feedback = viewChild<ElementRef<HTMLElement>>('feedback');

  protected readonly attempted = signal(false);
  protected readonly sent = signal(false);
  protected readonly generalError = signal<string | null>(null);
  protected readonly summaryError = signal<string | null>(null);

  private readonly model = signal({ email: '' });

  protected readonly form = form(this.model, (path) => {
    required(path.email, { message: 'Indiquez votre adresse e-mail.' });
    email(path.email, {
      message: 'Indiquez une adresse e-mail valide, par exemple nom@exemple.fr.',
    });
  });

  protected emailError(): string | null {
    const state = this.form.email();
    if (!state.invalid() || !(state.touched() || this.attempted())) {
      return null;
    }
    return state.errors()[0]?.message ?? null;
  }

  protected async resend(event: Event): Promise<void> {
    event.preventDefault();
    this.attempted.set(true);
    this.generalError.set(null);
    await submit(this.form, {
      action: async () => {
        try {
          await firstValueFrom(this.http.post('api/accounts/verification-links', this.model()));
          this.sent.set(true);
        } catch (error) {
          this.generalError.set(generalErrorMessage(error));
        }
        return undefined;
      },
    });
    this.summaryError.set(this.emailError());
    afterNextRender(() => this.feedback()?.nativeElement.focus(), { injector: this.injector });
  }

  protected focusEmail(event: Event): void {
    event.preventDefault();
    document.getElementById('email')?.focus();
  }
}
