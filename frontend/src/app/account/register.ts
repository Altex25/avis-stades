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
import { HttpClient } from '@angular/common/http';
import { Title } from '@angular/platform-browser';
import { RouterLink } from '@angular/router';
import {
  FieldTree,
  FormField,
  TreeValidationResult,
  email,
  form,
  pattern,
  required,
  submit,
  validate,
} from '@angular/forms/signals';
import { firstValueFrom } from 'rxjs';
import {
  PASSWORD_FORMS,
  PASSWORD_RULE,
  PASSWORD_TOO_LONG,
  isStrongPassword,
  isTooLongPassword,
} from './password-policy';
import { fieldErrors, generalErrorMessage } from './api-errors';

interface Registration {
  pseudo: string;
  email: string;
  password: string;
  termsAccepted: boolean;
}

type FieldName = keyof Registration;

/** Error listed in the summary shown after a submission attempt. */
interface SummaryError {
  name: FieldName;
  label: string;
  message: string;
}

const SERVER_MESSAGES: Record<string, string> = {
  'pseudo:taken': 'Ce pseudo est déjà utilisé, choisissez-en un autre.',
  'password:weak': `Mot de passe trop faible. ${PASSWORD_RULE}`,
  'password:too-long': PASSWORD_TOO_LONG,
};

/** Registration page: creates an unverified account and asks the user to confirm their e-mail address. */
@Component({
  selector: 'app-register',
  imports: [FormField, RouterLink],
  templateUrl: './register.html',
})
export class Register {
  private readonly http = inject(HttpClient);
  private readonly title = inject(Title);
  private readonly injector = inject(Injector);
  private readonly summary = viewChild<ElementRef<HTMLElement>>('summary');
  private readonly confirmation = viewChild<ElementRef<HTMLElement>>('confirmation');

  protected readonly attempted = signal(false);
  protected readonly registered = signal(false);
  protected readonly generalError = signal<string | null>(null);
  protected readonly summaryErrors = signal<SummaryError[]>([]);

  private readonly model = signal<Registration>({
    pseudo: '',
    email: '',
    password: '',
    termsAccepted: false,
  });

  /** Accepted password shapes, each marked as met or not by the password being typed. */
  protected readonly passwordForms = computed(() =>
    PASSWORD_FORMS.map((shape) => ({
      label: shape.label,
      met: shape.matches(this.model().password),
    })),
  );

  /** Whether the password typed so far matches one of the accepted forms. */
  protected readonly passwordAccepted = computed(() =>
    this.passwordForms().some((shape) => shape.met),
  );

  protected readonly form = form(this.model, (path) => {
    required(path.pseudo, { message: 'Choisissez un pseudo.' });
    pattern(path.pseudo, /^[\p{L}\p{N}._-]{3,30}$/u, {
      message:
        'Le pseudo doit compter de 3 à 30 lettres, chiffres, points, tirets ou traits de soulignement.',
    });
    required(path.email, { message: 'Indiquez votre adresse e-mail.' });
    email(path.email, {
      message: 'Indiquez une adresse e-mail valide, par exemple nom@exemple.fr.',
    });
    required(path.password, { message: 'Choisissez un mot de passe.' });
    validate(path.password, ({ value }) => {
      if (value() === '') {
        return null;
      }
      if (isTooLongPassword(value())) {
        return { kind: 'too-long', message: PASSWORD_TOO_LONG };
      }
      return isStrongPassword(value())
        ? null
        : { kind: 'weak', message: `Mot de passe trop faible. ${PASSWORD_RULE}` };
    });
    required(path.termsAccepted, {
      message: "Acceptez les conditions d'utilisation pour créer un compte.",
    });
  });

  protected readonly fields: { name: FieldName; label: string }[] = [
    { name: 'pseudo', label: 'Pseudo' },
    { name: 'email', label: 'Adresse e-mail' },
    { name: 'password', label: 'Mot de passe' },
    { name: 'termsAccepted', label: "Conditions d'utilisation" },
  ];

  /** First error message of a field, once the user has left it or tried to submit. */
  protected errorOf(name: FieldName): string | null {
    const state = this.form[name]();
    if (!state.invalid() || !(state.touched() || this.attempted())) {
      return null;
    }
    return state.errors()[0]?.message ?? null;
  }

  protected async register(event: Event): Promise<void> {
    event.preventDefault();
    if (this.form().submitting()) {
      return;
    }
    this.attempted.set(true);
    this.generalError.set(null);
    this.summaryErrors.set([]);
    await submit(this.form, { action: async (fields) => this.send(fields) });
    if (this.registered()) {
      this.title.setTitle('Vérifiez votre boîte de réception · Avis Stades');
    } else {
      this.summaryErrors.set(this.currentErrors());
    }
    afterNextRender(
      () => (this.registered() ? this.confirmation() : this.summary())?.nativeElement.focus(),
      { injector: this.injector },
    );
  }

  protected focusField(event: Event, name: FieldName): void {
    event.preventDefault();
    document.getElementById(name)?.focus();
  }

  private currentErrors(): SummaryError[] {
    return this.fields
      .map((field) => ({ ...field, message: this.errorOf(field.name) }))
      .filter((error): error is SummaryError => error.message !== null);
  }

  private async send(fields: FieldTree<Registration>): Promise<TreeValidationResult> {
    try {
      await firstValueFrom(this.http.post('api/accounts', this.model()));
      this.registered.set(true);
      return undefined;
    } catch (error) {
      const errors = fieldErrors(error)
        .filter((e): e is { field: FieldName; code: string } => e.field in this.model())
        .map((e) => ({
          kind: e.code,
          message:
            SERVER_MESSAGES[`${e.field}:${e.code}`] ??
            'Cette valeur a été refusée, vérifiez-la et réessayez.',
          fieldTree: fields[e.field],
        }));
      if (errors.length === 0) {
        this.generalError.set(generalErrorMessage(error));
      }
      return errors;
    }
  }
}
