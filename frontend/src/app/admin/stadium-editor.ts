import {
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Title } from '@angular/platform-browser';
import { RouterLink } from '@angular/router';
import { fieldErrors, generalErrorMessage } from '../account/api-errors';
import { ACCEPTED_TYPES, PhotoRefusal, PhotoShrinker } from '../photos/photo-shrinker';
import { ErrorSummary } from '../reviews/error-summary';
import { ConfirmDialog } from '../shell/confirm-dialog';
import { Leavable } from '../shell/leave-guard';
import { LICENCE_LABELS } from '../stadiums/photo-credit';
import { PhotoFraming, PhotoLicence } from '../stadiums/stadium-api';
import { AdminApi, AdminStadium, StadiumPhotoCredit, problemCode } from './admin-api';
import { BannerPreview } from './banner-preview';
import { REFUSAL_CODES, changeText, photoErrorText } from './stadium-labels';

interface Entry {
  author: string;
  licence: PhotoLicence | '';
  source: string;
  framing: PhotoFraming;
}

type Field = 'photo' | 'author' | 'licence' | 'source';
type Errors = Partial<Record<Field, string>>;

const FIELDS: { field: Field; label: string; target: string }[] = [
  { field: 'photo', label: 'Photo', target: 'choose-photo' },
  { field: 'author', label: 'Auteur', target: 'photo-author' },
  { field: 'licence', label: 'Licence', target: 'photo-licence' },
  { field: 'source', label: 'Source', target: 'photo-source' },
];

const FRAMINGS: { framing: PhotoFraming; label: string }[] = [
  { framing: 'TOP', label: 'Le haut' },
  { framing: 'MIDDLE', label: 'Le milieu' },
  { framing: 'BOTTOM', label: 'Le bas' },
];

const LICENCES = Object.entries(LICENCE_LABELS) as [PhotoLicence, string][];
const WITHOUT_SOURCE: (PhotoLicence | '')[] = ['', 'ASSOCIATION', 'PERMISSION'];
const LONGEST_AUTHOR = 100;
const LONGEST_SOURCE = 500;

/** Entry that shows what is saved. */
function entryOf(stadium: AdminStadium): Entry {
  const photo = stadium.photo;
  return photo
    ? {
        author: photo.author,
        licence: photo.licence,
        source: photo.source ?? '',
        framing: photo.framing,
      }
    : { author: '', licence: '', source: '', framing: 'MIDDLE' };
}

/** Whether the API will accept an address as a source. */
function isPage(source: string): boolean {
  return /^https:\/\/[^\s/@]+(\/|$)/i.test(source) && URL.canParse(source);
}

/**
 * Page of a stadium for the administrators: its photo, how the banner cuts it and its credit. The photo is reduced on
 * the device and previewed before anything is sent. Once the first attempt is refused, errors follow the entry.
 */
@Component({
  selector: 'app-stadium-editor',
  imports: [BannerPreview, ConfirmDialog, ErrorSummary, RouterLink],
  templateUrl: './stadium-editor.html',
  host: { '(window:beforeunload)': 'warnBeforeClosing($event)' },
})
export class StadiumEditor implements Leavable {
  readonly slug = input.required<string>();

  private readonly api = inject(AdminApi);
  private readonly shrinker = inject(PhotoShrinker);
  private readonly injector = inject(Injector);
  private readonly title = inject(Title);
  private readonly summary = viewChild(ErrorSummary);
  private readonly messageElement = viewChild<ElementRef<HTMLElement>>('message');
  private readonly removal = viewChild<ConfirmDialog>('removal');
  private readonly leaving = viewChild<ConfirmDialog>('leaving');
  private destroyed = false;

  protected readonly framings = FRAMINGS;
  protected readonly licences = LICENCES;
  protected readonly acceptedTypes = ACCEPTED_TYPES.join(',');
  protected readonly changeText = changeText;

  protected readonly stadium = signal<AdminStadium | null>(null);
  protected readonly loadError = signal<string | null>(null);
  protected readonly entry = signal<Entry>({
    author: '',
    licence: '',
    source: '',
    framing: 'MIDDLE',
  });
  protected readonly file = signal<{ photo: Blob; preview: string } | null>(null);
  protected readonly preparing = signal(false);
  protected readonly progress = signal('');
  protected readonly saving = signal(false);
  protected readonly message = signal<{ text: string; failure: boolean } | null>(null);
  private readonly attempted = signal(false);
  protected readonly refusal = signal<string | null>(null);
  private readonly serverErrors = signal<Errors>({});

  protected readonly preview = computed(
    () => this.file()?.preview ?? this.stadium()?.photo?.large ?? null,
  );
  protected readonly credit = computed(() => {
    const { author, licence, source } = this.cleaned();
    return author && licence ? { author, licence, source } : null;
  });
  protected readonly sourceRequired = computed(
    () => !WITHOUT_SOURCE.includes(this.entry().licence),
  );
  protected readonly errors = computed<Errors>(() => {
    const refusal = this.refusal();
    return {
      ...(this.attempted() ? this.check() : {}),
      ...this.serverErrors(),
      ...(refusal ? { photo: refusal } : {}),
    };
  });
  protected readonly listed = computed(() =>
    FIELDS.flatMap(({ field, label, target }) => {
      const message = this.errors()[field];
      return message ? [{ label, target, message }] : [];
    }),
  );
  protected readonly summarized = signal(false);

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      this.forgetFile();
    });
    effect(() => {
      const slug = this.slug();
      untracked(() => void this.load(slug));
    });
  }

  canLeave(): boolean | Promise<boolean> {
    return this.unsaved() ? (this.leaving()?.ask() ?? true) : true;
  }

  protected warnBeforeClosing(event: BeforeUnloadEvent): void {
    if (this.unsaved()) {
      event.preventDefault();
    }
  }

  protected edit(change: Partial<Entry>): void {
    this.entry.update((entry) => ({ ...entry, ...change }));
    const changed = Object.keys(change);
    this.serverErrors.update((errors) =>
      Object.fromEntries(Object.entries(errors).filter(([field]) => !changed.includes(field))),
    );
  }

  protected valueOf(event: Event): string {
    return (event.target as HTMLInputElement | HTMLSelectElement).value;
  }

  protected editLicence(event: Event): void {
    this.edit({ licence: this.valueOf(event) as Entry['licence'] });
  }

  protected describedBy(field: Field, id: string, hint?: string): string | null {
    const ids = [hint, this.errors()[field] ? `${id}-error` : undefined].filter(Boolean);
    return ids.length > 0 ? ids.join(' ') : null;
  }

  /** Reduces the chosen file; one that is refused changes nothing else. */
  protected async choose(picker: HTMLInputElement): Promise<void> {
    const chosen = picker.files?.[0];
    picker.value = '';
    if (!chosen || this.preparing()) {
      return;
    }
    this.refusal.set(null);
    this.serverErrors.update(({ photo: _, ...others }) => others);
    this.preparing.set(true);
    this.progress.set('Préparation de la photo…');
    try {
      const photo = await this.shrinker.shrink(chosen, { banner: true });
      if (this.destroyed) {
        return;
      }
      this.forgetFile();
      this.file.set({ photo, preview: URL.createObjectURL(photo) });
      this.progress.set("Photo prête : vérifiez l'aperçu.");
    } catch (error) {
      const reason = error instanceof PhotoRefusal ? error.reason : 'unreadable';
      this.refusal.set(photoErrorText('photo', REFUSAL_CODES[reason]));
      this.progress.set('');
    } finally {
      this.preparing.set(false);
    }
  }

  protected async save(event: Event): Promise<void> {
    event.preventDefault();
    if (this.saving() || this.preparing()) {
      return;
    }
    this.message.set(null);
    this.attempted.set(true);
    if (this.listed().length > 0) {
      this.showErrors();
      return;
    }
    const file = this.file();
    this.saving.set(true);
    try {
      const saved = await this.api.savePhoto(
        this.slug(),
        this.cleaned() as StadiumPhotoCredit,
        file?.photo ?? null,
      );
      this.show(saved);
      this.announce(file ? 'La photo est en ligne.' : 'Les changements sont enregistrés.');
    } catch (error) {
      const errors = fieldErrors(error);
      if (errors.length > 0) {
        this.serverErrors.set(
          Object.fromEntries(errors.map(({ field, code }) => [field, photoErrorText(field, code)])),
        );
        this.showErrors();
      } else {
        this.announce(
          this.failure(
            error,
            "La photo n'a pas pu être enregistrée. Votre saisie est conservée : réessayez dans quelques instants.",
          ),
          true,
        );
      }
    } finally {
      this.saving.set(false);
    }
  }

  protected async remove(): Promise<void> {
    if (this.saving() || !(await this.removal()?.ask())) {
      return;
    }
    this.message.set(null);
    this.saving.set(true);
    try {
      this.show(await this.api.removePhoto(this.slug()));
      this.announce('La photo est retirée.');
    } catch (error) {
      this.announce(
        this.failure(error, "La photo n'a pas pu être retirée. Réessayez dans quelques instants."),
        true,
      );
    } finally {
      this.saving.set(false);
    }
  }

  private unsaved(): boolean {
    const stadium = this.stadium();
    if (!stadium) {
      return false;
    }
    const saved = entryOf(stadium);
    const entry = this.entry();
    return (
      this.file() !== null ||
      (Object.keys(saved) as (keyof Entry)[]).some((key) => saved[key] !== entry[key])
    );
  }

  private cleaned() {
    const { author, licence, source, framing } = this.entry();
    return { author: author.trim(), licence, source: source.trim() || null, framing };
  }

  private check(): Errors {
    const { author, licence, source } = this.cleaned();
    const codes: Partial<Record<Field, string>> = {};
    if (!this.file() && !this.stadium()?.photo && !this.preparing()) {
      codes.photo = 'required';
    }
    if (!author) {
      codes.author = 'required';
    } else if ([...author].length > LONGEST_AUTHOR) {
      codes.author = 'too-long';
    }
    if (!licence) {
      codes.licence = 'required';
    }
    if (source && source.length > LONGEST_SOURCE) {
      codes.source = 'too-long';
    } else if (source && !isPage(source)) {
      codes.source = 'invalid';
    } else if (!source && this.sourceRequired()) {
      codes.source = 'required';
    }
    return Object.fromEntries(
      Object.entries(codes).map(([field, code]) => [field, photoErrorText(field, code)]),
    );
  }

  /** What to do about a refusal, or the general failure of this action. */
  private failure(error: unknown, general: string): string {
    switch (error instanceof HttpErrorResponse ? error.status : 0) {
      case 403:
        return 'Votre session a expiré ou a perdu ses droits. Votre saisie est conservée : connectez-vous dans un nouvel onglet, puis réessayez.';
      case 401:
        return 'Votre code est à confirmer de nouveau. Votre saisie est conservée : ouvrez « Administration » dans un nouvel onglet, saisissez le code, puis réessayez.';
      default:
        return general;
    }
  }

  private showErrors(): void {
    this.summarized.set(true);
    afterNextRender(() => this.summary()?.focus(), { injector: this.injector });
  }

  private announce(text: string, failure = false): void {
    if (this.destroyed) {
      return;
    }
    this.message.set({ text, failure });
    afterNextRender(() => this.messageElement()?.nativeElement.focus(), {
      injector: this.injector,
    });
  }

  private show(stadium: AdminStadium): void {
    this.forgetFile();
    this.stadium.set(stadium);
    this.entry.set(entryOf(stadium));
    this.attempted.set(false);
    this.summarized.set(false);
    this.refusal.set(null);
    this.serverErrors.set({});
    this.progress.set('');
  }

  private forgetFile(): void {
    const file = this.file();
    if (file) {
      URL.revokeObjectURL(file.preview);
      this.file.set(null);
    }
  }

  private async load(slug: string): Promise<void> {
    this.stadium.set(null);
    this.loadError.set(null);
    this.message.set(null);
    try {
      const stadium = await this.api.stadium(slug);
      this.show(stadium);
      this.title.setTitle(`Modifier ${stadium.name} · Avis Stades`);
    } catch (error) {
      this.loadError.set(
        problemCode(error) === 'stadium-not-found'
          ? "Ce stade n'est pas référencé."
          : generalErrorMessage(error),
      );
    }
  }
}
