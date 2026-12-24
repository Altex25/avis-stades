import {
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { generalErrorMessage } from './api-errors';
import { retryDelayLabel } from './login';
import { Session } from './session';

/** Space that asks for the second factor. */
export type StaffSpace = 'moderation' | 'administration';

interface Feedback {
  message: string;
  aboutField: boolean;
  renew: boolean;
}

const VALIDITY_MS = 5 * 60_000;
const RESEND_DELAY_MS = 60_000;
const EXPIRED: Feedback = {
  message: "Ce code a expiré ou n'est plus valable. Demandez un nouveau code.",
  aboutField: false,
  renew: true,
};

const EXPLANATIONS: Record<StaffSpace, string> = {
  moderation: "L'espace modération demande un code à usage unique, envoyé à votre adresse e-mail.",
  administration: "L'administration demande un code à usage unique, envoyé à votre adresse e-mail.",
};

/** Delay before a new code may be requested, in hours once it exceeds an hour (lock after repeated failures). */
function codeRetryDelayLabel(seconds: number): string {
  if (seconds <= 3600) {
    return retryDelayLabel(seconds);
  }
  const hours = Math.ceil(seconds / 3600);
  return `${hours} heures`;
}

/**
 * Confirms the session of a moderator or an administrator with a six-digit code sent by e-mail. The code is only
 * sent on request; each error that follows an action is shown in a zone that receives the focus. The five minutes of
 * validity are counted from the moment the code is received, so that a wrong device clock cannot shorten them, and
 * their end is announced without moving the focus away from a code being typed.
 */
@Component({
  selector: 'app-second-factor-challenge',
  templateUrl: './second-factor-challenge.html',
})
export class SecondFactorChallenge {
  private readonly session = inject(Session);
  private readonly injector = inject(Injector);
  private readonly feedbackZone = viewChild<ElementRef<HTMLElement>>('feedback');
  private readonly codeField = viewChild<ElementRef<HTMLInputElement>>('codeField');
  private readonly title = viewChild.required<ElementRef<HTMLElement>>('title');

  readonly space = input.required<StaffSpace>();
  readonly confirmed = output<void>();

  protected readonly explanation = computed(() => EXPLANATIONS[this.space()]);
  protected readonly maskedEmail = signal<string | null>(null);
  protected readonly code = signal('');
  protected readonly feedback = signal<Feedback | null>(null);
  protected readonly busy = signal<'sending' | 'checking' | null>(null);
  protected readonly expiryAnnouncement = signal('');

  private readonly now = signal(Date.now());
  private readonly expiresAt = signal(0);
  private readonly resendAt = signal(0);
  private expiryAnnounced = false;

  protected readonly resendCountdown = computed(() => {
    const seconds = Math.ceil(Math.max(0, this.resendAt() - this.now()) / 1000);
    return seconds > 0
      ? `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
      : null;
  });

  protected readonly describedBy = computed(() =>
    this.feedback()?.aboutField ? 'code-sent code-feedback' : 'code-sent',
  );

  constructor() {
    const timer = setInterval(() => this.tick(), 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  /** Puts the focus on the heading of the code screen, for a page that replaces its own heading with it. */
  focusHeading(): void {
    this.title().nativeElement.focus();
  }

  protected async sendCode(): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set('sending');
    const outcome = await this.session.requestCode();
    this.busy.set(null);
    switch (outcome.kind) {
      case 'sent': {
        const now = Date.now();
        this.now.set(now);
        this.expiresAt.set(now + VALIDITY_MS);
        this.resendAt.set(now + RESEND_DELAY_MS);
        this.maskedEmail.set(outcome.maskedEmail);
        this.code.set('');
        this.feedback.set(null);
        this.expiryAnnouncement.set('');
        this.expiryAnnounced = false;
        afterNextRender(() => this.codeField()?.nativeElement.focus(), { injector: this.injector });
        return;
      }
      case 'throttled':
        return this.report({
          message: `Trop de demandes de code. Réessayez dans ${codeRetryDelayLabel(outcome.retryAfterSeconds)}.`,
          aboutField: false,
          renew: false,
        });
      default:
        return this.report({ message: generalErrorMessage(null), aboutField: false, renew: false });
    }
  }

  protected updateCode(event: Event): void {
    const field = event.target as HTMLInputElement;
    const code = field.value.replace(/\s/g, '').slice(0, 6);
    field.value = code;
    this.code.set(code);
  }

  protected async confirm(event: Event): Promise<void> {
    event.preventDefault();
    if (this.busy()) {
      return;
    }
    if (!/^\d{6}$/.test(this.code())) {
      return this.report({
        message: 'Saisissez les 6 chiffres du code.',
        aboutField: true,
        renew: false,
      });
    }
    this.busy.set('checking');
    const outcome = await this.session.confirmCode(this.code());
    this.busy.set(null);
    switch (outcome.kind) {
      case 'confirmed':
        this.feedback.set(null);
        this.confirmed.emit();
        return;
      case 'invalid':
        if (outcome.remainingAttempts <= 0) {
          return this.report(EXPIRED);
        }
        return this.report({
          message: `Code incorrect. Il vous reste ${outcome.remainingAttempts} ${
            outcome.remainingAttempts === 1 ? 'essai' : 'essais'
          }.`,
          aboutField: true,
          renew: false,
        });
      case 'expired':
        return this.report(EXPIRED);
      default:
        return this.report({ message: generalErrorMessage(null), aboutField: false, renew: false });
    }
  }

  private tick(): void {
    this.now.set(Date.now());
    if (this.maskedEmail() && this.now() >= this.expiresAt() && !this.expiryAnnounced) {
      this.expiryAnnounced = true;
      this.feedback.set(EXPIRED);
      this.expiryAnnouncement.set(EXPIRED.message);
    }
  }

  private report(feedback: Feedback): void {
    this.feedback.set(feedback);
    afterNextRender(() => this.feedbackZone()?.nativeElement.focus(), { injector: this.injector });
  }
}
