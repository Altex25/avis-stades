import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { FormField, email, form, required, submit } from '@angular/forms/signals';
import { generalErrorMessage } from './api-errors';
import { returnPath } from './return-path';
import { Session, SignInOutcome } from './session';

type FieldName = 'email' | 'password';

const LABELS: Record<FieldName, string> = { email: 'Adresse e-mail', password: 'Mot de passe' };

/** Delay before a new attempt, in seconds below a minute and in whole minutes above. */
export function retryDelayLabel(seconds: number): string {
  if (seconds < 60) {
    return seconds === 1 ? '1 seconde' : `${seconds} secondes`;
  }
  const minutes = Math.ceil(seconds / 60);
  return minutes === 1 ? '1 minute' : `${minutes} minutes`;
}

/**
 * Sign-in page. A refusal is reported in a summary that receives the focus, with the same message whichever
 * credential is wrong; the unverified state is only told by the server once the password is right. Once signed in,
 * the user goes back to the page that asked for it, or home.
 */
@Component({
  selector: 'app-login',
  imports: [FormField, RouterLink],
  templateUrl: './login.html',
})
export class Login {
  /** Page that asked to sign in, from the address: not to be trusted. */
  readonly retour = input<string>();

  private readonly session = inject(Session);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly feedback = viewChild<ElementRef<HTMLElement>>('feedback');

  protected readonly attempted = signal(false);
  protected readonly outcome = signal<SignInOutcome | null>(null);
  protected readonly summaryErrors = signal<{ name: FieldName; label: string; message: string }[]>(
    [],
  );
  protected readonly passwordVisible = signal(false);

  private readonly model = signal({ email: '', password: '' });

  protected readonly form = form(this.model, (path) => {
    required(path.email, { message: 'Indiquez votre adresse e-mail.' });
    email(path.email, {
      message: 'Indiquez une adresse e-mail valide, par exemple nom@exemple.fr.',
    });
    required(path.password, { message: 'Indiquez votre mot de passe.' });
  });

  protected readonly refusal = computed(() => {
    const outcome = this.outcome();
    switch (outcome?.kind) {
      case 'invalid':
        return 'Adresse e-mail ou mot de passe incorrect.';
      case 'unverified':
        return "Confirmez d'abord votre adresse e-mail : ouvrez le lien reçu lors de l'inscription.";
      case 'throttled':
        return `Trop de tentatives. Réessayez dans ${retryDelayLabel(outcome.retryAfterSeconds)}.`;
      case 'unavailable':
        return generalErrorMessage(null);
      default:
        return null;
    }
  });

  protected fieldError(name: FieldName): string | null {
    const state = this.form[name]();
    if (!state.invalid() || !(state.touched() || this.attempted())) {
      return null;
    }
    return state.errors()[0]?.message ?? null;
  }

  protected async signIn(event: Event): Promise<void> {
    event.preventDefault();
    this.attempted.set(true);
    this.outcome.set(null);
    await submit(this.form, {
      action: async () => {
        const { email, password } = this.model();
        const outcome = await this.session.signIn(email, password);
        if (outcome.kind === 'signed-in') {
          await this.router.navigateByUrl(returnPath(this.retour()), { replaceUrl: true });
        } else {
          this.outcome.set(outcome);
        }
        return undefined;
      },
    });
    if (this.session.user()) {
      return;
    }
    this.summaryErrors.set(
      (['email', 'password'] as const).flatMap((name) => {
        const message = this.fieldError(name);
        return message ? [{ name, label: LABELS[name], message }] : [];
      }),
    );
    afterNextRender(() => this.feedback()?.nativeElement.focus(), { injector: this.injector });
  }

  protected togglePasswordVisibility(): void {
    this.passwordVisible.update((visible) => !visible);
  }

  protected focusField(event: Event, name: FieldName): void {
    event.preventDefault();
    document.getElementById(name)?.focus();
  }
}
