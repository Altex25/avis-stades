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

type VerificationState = 'waiting' | 'pending' | 'verified' | 'invalid' | 'error';

/**
 * Confirms the address of an account when its owner clicks the button of the page opened from the e-mail; the
 * confirmation is never sent on page load, so that a mail scanner opening the link does not confirm the account.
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

  /** Token of the link, bound from the `jeton` query parameter. */
  readonly jeton = input<string>();

  protected readonly state = signal<VerificationState>('waiting');

  protected async confirm(): Promise<void> {
    if (this.state() === 'pending') {
      return;
    }
    await this.send();
    afterNextRender(() => this.result()?.nativeElement.focus(), { injector: this.injector });
  }

  private async send(): Promise<void> {
    const token = this.jeton();
    if (!token) {
      this.state.set('invalid');
      return;
    }
    this.state.set('pending');
    try {
      await firstValueFrom(this.http.post('api/accounts/verifications', { token }));
      this.state.set('verified');
      await this.router.navigate([], { queryParams: {}, replaceUrl: true });
    } catch (error) {
      const gone = error instanceof HttpErrorResponse && [400, 410].includes(error.status);
      this.state.set(gone ? 'invalid' : 'error');
    }
  }
}
