import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { fieldErrors } from './api-errors';

type VerificationState = 'waiting' | 'pending' | 'verified' | 'invalid' | 'error';

/**
 * Confirms the address of an account when its owner gives the password of the registration on the page opened from
 * the e-mail: neither a mail scanner opening the link nor someone who registered this address can confirm it.
 */
@Component({
  selector: 'app-verify-email',
  imports: [RouterLink],
  templateUrl: './verify-email.html',
})
export class VerifyEmail {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly result = viewChild<ElementRef<HTMLElement>>('result');
  private readonly passwordField = viewChild<ElementRef<HTMLInputElement>>('passwordField');

  /** Token of the link, bound from the `jeton` query parameter. */
  readonly jeton = input<string>();

  protected readonly state = signal<VerificationState>('waiting');
  protected readonly passwordError = signal<string | null>(null);

  protected async confirm(event: Event): Promise<void> {
    event.preventDefault();
    if (this.state() === 'pending') {
      return;
    }
    await this.send();
    afterNextRender(
      () => (this.passwordError() ? this.passwordField() : this.result())?.nativeElement.focus(),
      { injector: this.injector },
    );
  }

  private async send(): Promise<void> {
    const token = this.jeton();
    if (!token) {
      this.state.set('invalid');
      return;
    }
    const password = this.passwordField()?.nativeElement.value;
    if (!password) {
      this.passwordError.set('Indiquez votre mot de passe.');
      return;
    }
    this.passwordError.set(null);
    this.state.set('pending');
    try {
      await firstValueFrom(this.http.post('api/accounts/verifications', { token, password }));
      this.state.set('verified');
      await this.router.navigate([], { queryParams: {}, replaceUrl: true });
    } catch (error) {
      const status = error instanceof HttpErrorResponse ? error.status : 0;
      if (status === 429 || fieldErrors(error).some(({ field }) => field === 'password')) {
        this.passwordError.set(
          status === 429
            ? 'Trop de tentatives. Réessayez dans une heure.'
            : "Mot de passe incorrect. Saisissez celui choisi à l'inscription.",
        );
        this.state.set('waiting');
        return;
      }
      this.state.set([400, 410].includes(status) ? 'invalid' : 'error');
    }
  }
}
