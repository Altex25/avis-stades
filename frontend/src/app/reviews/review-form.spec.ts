import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Location } from '@angular/common';
import { provideLocationMocks } from '@angular/common/testing';
import {
  Router,
  TitleStrategy,
  provideRouter,
  withComponentInputBinding,
  withRouterConfig,
} from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Session } from '../account/session';
import { routes } from '../app.routes';
import { PageTitleStrategy } from '../shell/page-title-strategy';
import { ShellNotice } from '../shell/shell-notice';
import { PhotoRefusal, PhotoShrinker } from '../photos/photo-shrinker';
import { RecentPublication } from './recent-publication';

describe('ReviewForm', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;
  let page: HTMLElement;

  const shrink = vi.fn<(file: File) => Promise<Blob>>();
  const FORM = '/stades/stade-bollaert-delelis/avis';
  const bollaert = {
    id: 's1',
    slug: 'stade-bollaert-delelis',
    name: 'Stade Bollaert-Delelis',
    city: 'Lens',
    country: 'France',
    clubs: ['RC Lens'],
    capacity: 38223,
    photo: null,
  };

  /** jsdom has no modal dialog: these stand for the browser, which the smoke test uses for real. */
  beforeAll(() => {
    HTMLDialogElement.prototype.showModal = function () {
      this.setAttribute('open', '');
      this.querySelector<HTMLElement>('[autofocus]')?.focus();
    };
    HTMLDialogElement.prototype.close = function (answer = '') {
      this.removeAttribute('open');
      this.returnValue = answer;
      this.dispatchEvent(new Event('close'));
    };
  });

  beforeEach(() => {
    vi.useFakeTimers({ now: new Date('2026-12-25T10:00:00Z'), toFake: ['Date'] });
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(
          routes,
          withComponentInputBinding(),
          withRouterConfig({ canceledNavigationResolution: 'computed' }),
        ),
        provideLocationMocks(),
        { provide: PhotoShrinker, useValue: { shrink: (file: File) => shrink(file) } },
        { provide: TitleStrategy, useClass: PageTitleStrategy },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    shrink.mockReset();
    shrink.mockImplementation(async (file: File) => {
      const reduced = new Blob([`reduced ${file.name}`], { type: 'image/jpeg' });
      return Object.assign(reduced, { origin: file.name });
    });
    URL.createObjectURL = vi.fn((blob) => `blob:${(blob as unknown as { origin: string }).origin}`);
    URL.revokeObjectURL = vi.fn();
  });

  afterEach(() => {
    vi.useRealTimers();
    http.verify();
    harness.fixture.nativeElement.remove();
    harness = undefined!;
  });

  const text = (element: Element | null | undefined) =>
    element?.textContent?.replace(/\s+/g, ' ').trim();

  async function pause() {
    for (let round = 0; round < 4; round++) {
      await new Promise((resolve) => setTimeout(resolve));
    }
  }

  async function settle() {
    for (let round = 0; round < 4; round++) {
      await new Promise((resolve) => setTimeout(resolve));
      await harness.fixture.whenStable();
    }
  }

  async function start() {
    void TestBed.inject(Session).load();
    http.expectOne('api/session').flush({ pseudo: 'Marc62', role: 'MEMBER', secondFactor: false });
    harness = await RouterTestingHarness.create();
    TestBed.inject(Router).setUpLocationChangeListener();
    document.body.append(harness.fixture.nativeElement);
  }

  async function open(address = FORM, stadium: object | null = bollaert, status = 200) {
    if (!harness) {
      await start();
    }
    const navigation = harness.navigateByUrl(address);
    await pause();
    http
      .expectOne('api/stadiums/stade-bollaert-delelis')
      .flush(stadium, status === 200 ? {} : { status, statusText: 'Error' });
    await navigation;
    page = harness.fixture.nativeElement as HTMLElement;
    await settle();
  }

  const byId = <E extends HTMLElement = HTMLInputElement>(id: string) =>
    page.querySelector<E>(`[id="${id}"]`)!;

  function type(id: string, value: string) {
    const field = byId(id);
    field.value = value;
    field.dispatchEvent(new Event('input', { bubbles: true }));
    field.dispatchEvent(new Event('change', { bubbles: true }));
  }

  const button = (name: string) =>
    Array.from(page.querySelectorAll('button')).find((candidate) => text(candidate) === name)!;

  async function click(name: string) {
    button(name).click();
    await settle();
  }

  function rate(criterion: string, answer: string) {
    byId(`rating-${criterion}-${answer}`).click();
  }

  const MANDATORY = ['ATMOSPHERE', 'CATERING', 'ACCESS', 'COMFORT', 'VALUE_FOR_MONEY'];

  async function toCosts() {
    type('visitedOn', '2026-11-09');
    type('transport', 'TRAIN');
    type('departureCity', 'Lille');
    await click('Continuer');
  }

  async function toRatings() {
    await toCosts();
    type('cost-TRANSPORT', '60,50');
    type('cost-FOOD', '22');
    await click('Continuer');
  }

  async function toComment() {
    await toRatings();
    MANDATORY.forEach((criterion) => rate(criterion, '4'));
    rate('REDUCED_MOBILITY', 'UNKNOWN');
    await click('Continuer');
  }

  async function toSummary() {
    await toComment();
    type('comment', 'Belle <b>ambiance</b>.');
    await click('Continuer');
  }

  const heading = () => page.querySelector('h1')!;
  const lines = () =>
    Array.from(page.querySelectorAll('app-summary-step dl > div')).map((line) =>
      Array.from(line.children, text)
        .join(' : ')
        .replace(/[\u00a0\u202f]/g, ' '),
    );
  const url = () => TestBed.inject(Router).url;
  const summaryErrors = () =>
    Array.from(page.querySelectorAll('section.error-summary li a')).map(text);
  const messageOf = (id: string) => {
    const field = byId(id);
    const described = (field.getAttribute('aria-describedby') ?? '').split(' ');
    return field.getAttribute('aria-invalid') === 'true'
      ? text(
          described.map((other) => byId(other)).find((e) => e?.classList.contains('field-error')),
        )
      : null;
  };

  const photo = (name = 'tribune.jpg', type = 'image/jpeg') => new File(['x'], name, { type });
  const groups = () => Array.from(page.querySelectorAll<HTMLElement>('fieldset[data-photo]'));
  const status = () => text(page.querySelector('app-photos-field [role=status]'));

  async function choose(...files: File[]) {
    const picker = page.querySelector<HTMLInputElement>('input[type=file]')!;
    Object.defineProperty(picker, 'files', { value: files, configurable: true });
    picker.dispatchEvent(new Event('change'));
    await settle();
  }

  function caption(position: number, description: string) {
    type(groups()[position].querySelector('input[type=text]')!.id, description);
  }

  it('adds photos and announces them', async () => {
    await open();
    await toComment();
    expect(button('Ajouter des photos')).toBeDefined();

    await choose(photo());
    expect(status()).toBe('1 photo ajoutée.');
    expect(groups().map((group) => text(group.querySelector('legend')))).toEqual(['Photo 1']);
    expect(groups()[0].querySelector('img')!.getAttribute('src')).toBe('blob:tribune.jpg');
    expect(document.activeElement).toBe(groups()[0].querySelector('input[type=text]'));

    await choose(photo('a.png', 'image/png'), photo('b.webp', 'image/webp'));
    expect(status()).toBe('2 photos ajoutées.');
    expect(groups()).toHaveLength(3);
    expect(text(page)).toContain('Vous avez ajouté 3 photos, le maximum.');
    expect(button('Ajouter des photos')).toBeUndefined();
  });

  it('stops at three photos', async () => {
    await open();
    await toComment();
    await choose(photo('1.jpg'), photo('2.jpg'), photo('3.jpg'), photo('4.jpg'));

    expect(groups()).toHaveLength(3);
    expect(text(page.querySelector('app-photos-field [role=alert]'))).toBe(
      "Vous pouvez ajouter 3 photos au maximum : les suivantes n'ont pas été prises.",
    );
  });

  it.each([
    [
      'wrong-type',
      "note.pdf : ce format n'est pas accepté. Choisissez une photo JPEG, PNG ou WebP.",
    ],
    ['too-heavy', 'note.pdf : cette photo dépasse 10 Mo.'],
    ['unreadable', "note.pdf : ce fichier n'est pas une image lisible."],
  ])('refuses a file with its reason: %s', async (reason, message) => {
    await open();
    await toComment();
    shrink.mockRejectedValueOnce(new PhotoRefusal(reason as 'unreadable'));
    await choose(photo('note.pdf'), photo('tribune.jpg'));

    expect(text(page.querySelector('app-photos-field [role=alert]'))).toBe(message);
    expect(groups()).toHaveLength(1);
  });

  it('asks for a description unless the photo is decorative', async () => {
    await open();
    await toComment();
    await choose(photo(), photo('b.jpg'));
    caption(0, 'a'.repeat(151));
    await click('Continuer');

    expect(summaryErrors()).toEqual([
      'Photo 1 : La description ne peut pas dépasser 150 caractères.',
      "Photo 2 : Décrivez la photo, ou indiquez qu'elle est décorative.",
    ]);
    page.querySelectorAll<HTMLAnchorElement>('section.error-summary a')[1].click();
    const field = groups()[1].querySelector<HTMLInputElement>('input[type=text]')!;
    expect(document.activeElement).toBe(field);
    expect(messageOf(field.id)).toBe("Décrivez la photo, ou indiquez qu'elle est décorative.");

    caption(0, 'La tribune visiteurs');
    groups()[1].querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    await click('Continuer');
    expect(text(heading())).toBe('Relisez votre avis');
    expect(
      Array.from(page.querySelectorAll('[data-photo-line]')).map((line) => text(line)),
    ).toEqual(['La tribune visiteurs', 'Décorative']);
    expect(page.querySelector('[data-photo-line] img')!.getAttribute('src')).toBe(
      'blob:tribune.jpg',
    );
  });

  it('waits for the photos being prepared', async () => {
    await open();
    await toComment();
    let ready: (photo: Blob) => void = () => undefined;
    shrink.mockReturnValueOnce(new Promise((resolve) => (ready = resolve)));
    await choose(photo('lente.jpg'));
    expect(status()).toBe('Préparation des photos…');

    await click('Continuer');
    expect(text(heading())).toBe('Racontez votre visite');
    expect(status()).toBe('Préparation des photos en cours, patientez.');
    await click('Retour');
    expect(text(heading())).toBe('Racontez votre visite');
    await choose(photo('autre.jpg'));

    ready(Object.assign(new Blob(['x']), { origin: 'lente.jpg' }));
    await settle();
    expect(groups()).toHaveLength(1);
    expect(status()).toBe('1 photo ajoutée.');
  });

  it('forgets a photo prepared after the form is left', async () => {
    await open();
    await toComment();
    let ready: (photo: Blob) => void = () => undefined;
    shrink.mockReturnValueOnce(new Promise((resolve) => (ready = resolve)));
    await choose(photo('lente.jpg'));
    harness.fixture.destroy();

    ready(Object.assign(new Blob(['x']), { origin: 'lente.jpg' }));
    await pause();
    expect(URL.createObjectURL).not.toHaveBeenCalled();
  });

  it('gives the name of each file', async () => {
    await open();
    await toComment();
    await choose(photo('tribune nord.jpg'));

    const description = byId(groups()[0].getAttribute('aria-describedby')!);
    expect(text(description)).toBe('Fichier : tribune nord.jpg');
  });

  it('moves the focus after a photo is removed', async () => {
    await open();
    await toComment();
    await choose(photo(), photo('b.jpg'));

    await click('Retirer la photo 1');
    expect(groups()).toHaveLength(1);
    expect(document.activeElement).toBe(groups()[0]);
    expect(groups()[0].querySelector('img')!.getAttribute('src')).toBe('blob:b.jpg');
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:tribune.jpg');

    await click('Retirer la photo 1');
    expect(document.activeElement).toBe(button('Ajouter des photos'));
  });

  it('keeps the photos from one step to another', async () => {
    await open();
    await toComment();
    await choose(photo());
    caption(0, 'La tribune');
    await click('Retour');
    await click('Continuer');

    expect(groups()).toHaveLength(1);
    expect(groups()[0].querySelector<HTMLInputElement>('input[type=text]')!.value).toBe(
      'La tribune',
    );
  });

  async function toSummaryWithPhotos() {
    await toComment();
    await choose(photo(), photo('b.jpg'));
    caption(0, ' La tribune ');
    groups()[1].querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    await click('Continuer');
  }

  async function publishing() {
    button('Publier mon avis')?.click();
    button('Réessayer')?.click();
    await pause();
    http.expectOne('api/session').flush({ pseudo: 'Marc62', role: 'MEMBER', secondFactor: false });
    await pause();
    return http.expectOne({ method: 'POST', url: 'api/stadiums/s1/reviews' });
  }

  it('sends the photos with the review, and again after a failure', async () => {
    await open();
    await toSummaryWithPhotos();

    const first = await publishing();
    const body = first.request.body as FormData;
    expect(JSON.parse(await (body.get('review') as Blob).text()).photos).toEqual([
      { description: 'La tribune' },
      { decorative: true },
    ]);
    expect(await Promise.all(body.getAll('photos').map((file) => (file as Blob).text()))).toEqual([
      'reduced tribune.jpg',
      'reduced b.jpg',
    ]);
    first.flush({ code: 'photos-unavailable' }, { status: 503, statusText: 'Unavailable' });
    await settle();
    expect(text(page.querySelector('[data-refusal]'))).toBe(
      "Vos photos n'ont pas pu être envoyées, votre avis n'est donc pas publié. Votre saisie est conservée : réessayez dans quelques instants, ou retirez les photos.",
    );

    const second = await publishing();
    expect((second.request.body as FormData).getAll('photos')).toHaveLength(2);
    second.flush(null, { status: 503, statusText: 'Unavailable' });
    await settle();
    expect(text(page.querySelector('[data-refusal]'))).toContain(
      "Votre avis n'a pas pu être envoyé.",
    );
  });

  it('brings back to the refused photo', async () => {
    await open();
    await toSummaryWithPhotos();
    const request = await publishing();
    request.flush(
      { errors: [{ field: 'photos.1', code: 'invalid' }] },
      { status: 400, statusText: 'Bad Request' },
    );
    await settle();

    expect(text(heading())).toBe('Racontez votre visite');
    expect(summaryErrors()).toEqual([
      'Photo 2 : Cette photo a été refusée. Retirez-la ou choisissez-en une autre.',
    ]);
    page.querySelector<HTMLAnchorElement>('section.error-summary a')!.click();
    expect(document.activeElement).toBe(groups()[1].querySelector('input[type=checkbox]'));
  });

  it('goes through the five steps', async () => {
    await open();
    const expected = [
      ['Quand y êtes-vous allé ?', 'Étape 1 sur 5 : Visite', 'Suivante : Coûts'],
      ['Combien avez-vous dépensé ?', 'Étape 2 sur 5 : Coûts', 'Suivante : Notes'],
      [
        'Comment s’est passée votre visite ?',
        'Étape 3 sur 5 : Notes',
        'Suivante : Commentaire et photos',
      ],
      ['Racontez votre visite', 'Étape 4 sur 5 : Commentaire et photos', 'Suivante : Relecture'],
      ['Relisez votre avis', 'Étape 5 sur 5 : Relecture', ''],
    ].map((step) => step.map((part) => part.replace('’', "'")));
    const check = (index: number) => {
      const [title, name, next] = expected[index];
      expect(text(heading())).toBe(title);
      expect(document.title).toBe(`${name} · Donner mon avis · Avis Stades`);
      expect(page.textContent).toContain('Stade Bollaert-Delelis');
      expect(text(page)).toContain(name.replace(' : ', ' · '));
      expect(page.textContent!.includes('Suivante :')).toBe(next !== '');
      expect(text(page)).toContain(next);
      expect(page.querySelectorAll('[aria-current=step]').length).toBe(1);
      expect(text(page.querySelector('[aria-current=step]'))).toContain(name.split(' : ')[1]);
      if (index > 0) {
        expect(document.activeElement).toBe(heading());
      }
    };

    check(0);
    expect(button('Retour')).toBeUndefined();
    await toCosts();
    check(1);
    type('cost-TRANSPORT', '60,50');
    type('cost-FOOD', '22');
    await click('Continuer');
    check(2);
    MANDATORY.forEach((criterion) => rate(criterion, '4'));
    rate('REDUCED_MOBILITY', 'UNKNOWN');
    await click('Continuer');
    check(3);
    type('comment', 'Belle <b>ambiance</b>.');
    await click('Continuer');
    check(4);

    expect(lines()).toEqual([
      'Date : 9 novembre 2026',
      'Transport : Train',
      'Ville de départ : Lille (non affichée)',
      'Transport : 60,50 €',
      'Restauration : 22 €',
      'Total : 82,50 €',
      'Ambiance : 4 sur 5',
      'Restauration : 4 sur 5',
      'Accès : 4 sur 5',
      'Confort : 4 sur 5',
      'Rapport qualité-prix : 4 sur 5',
      'Accessibilité PMR : Je ne sais pas',
      'Photos : Aucune',
    ]);
    expect(page.textContent).toContain('Belle <b>ambiance</b>.');
    expect(text(page)).toContain(
      'Votre avis sera publié tout de suite sous le pseudo Marc62. Vous ne pourrez plus le modifier, mais vous pourrez le supprimer depuis « Mon compte ».',
    );
    expect(page.querySelector('dd b, p b')).toBeNull();
    expect(button('Publier mon avis')).toBeDefined();
  });

  it('Given an empty step, when the author continues, then each error is linked to its field', async () => {
    await open();

    await click('Continuer');
    expect(text(heading())).toBe('Quand y êtes-vous allé ?');
    expect(document.activeElement).toBe(page.querySelector('section.error-summary'));
    expect(text(page.querySelector('section.error-summary h2'))).toBe(
      'Le formulaire contient des erreurs',
    );
    expect(summaryErrors()).toEqual(['Date de la visite : Indiquez la date de votre visite.']);
    expect(messageOf('visitedOn')).toBe('Indiquez la date de votre visite.');
    page.querySelector<HTMLAnchorElement>('section.error-summary a')!.click();
    expect(document.activeElement).toBe(byId('visitedOn'));

    await toCosts();
    expect(page.querySelector('section.error-summary')).toBeNull();
    await click('Continuer');
    expect(text(heading())).toBe('Combien avez-vous dépensé ?');
    expect(summaryErrors()).toEqual([
      'Coûts : Indiquez au moins un poste, ou 0 si rien ne vous a coûté.',
    ]);
    page.querySelector<HTMLAnchorElement>('section.error-summary a')!.click();
    expect(document.activeElement).toBe(byId('cost-TRANSPORT'));
    expect(messageOf('cost-TRANSPORT')).toBe(
      'Indiquez au moins un poste, ou 0 si rien ne vous a coûté.',
    );

    type('cost-TICKET', '0');
    await click('Continuer');
    await click('Continuer');
    expect(text(heading())).toBe("Comment s'est passée votre visite ?");
    expect(summaryErrors()).toEqual([
      'Ambiance : Choisissez une note de 1 à 5.',
      'Restauration : Choisissez une note de 1 à 5.',
      'Accès : Choisissez une note de 1 à 5.',
      'Confort : Choisissez une note de 1 à 5.',
      'Rapport qualité-prix : Choisissez une note de 1 à 5.',
      'Accessibilité PMR : Choisissez une note de 1 à 5, ou « Je ne sais pas ».',
    ]);
    page.querySelectorAll<HTMLAnchorElement>('section.error-summary a')[1].click();
    expect(document.activeElement).toBe(byId('rating-CATERING-1'));
    const group = byId('rating-CATERING-1').closest('fieldset')!;
    expect(text(byId(group.getAttribute('aria-describedby')!.split(' ').at(-1)!))).toBe(
      'Choisissez une note de 1 à 5.',
    );
  });

  it.each([
    ['2026-12-26', 'La date de la visite ne peut pas être dans le futur.'],
    ['1999-12-31', 'Indiquez une date à partir du 1er janvier 2000.'],
  ])('refuses a visit on %s', async (date, message) => {
    await open();
    expect(byId('visitedOn').min).toBe('2000-01-01');
    expect(byId('visitedOn').max).toBe('2026-12-25');

    type('visitedOn', date);
    await click('Continuer');

    expect(messageOf('visitedOn')).toBe(message);
  });

  it('refuses a departure city that is too long', async () => {
    await open();
    type('visitedOn', '2026-12-25');
    type('departureCity', 'a'.repeat(101));
    await click('Continuer');

    expect(summaryErrors()).toEqual([
      'Ville de départ : La ville ne peut pas dépasser 100 caractères.',
    ]);
    expect(messageOf('departureCity')).toBe('La ville ne peut pas dépasser 100 caractères.');
  });

  it.each([
    ['douze', 'Indiquez un montant, par exemple 12,50.'],
    ['-1', 'Le montant ne peut pas être négatif.'],
    ['10 000,01', 'Le montant ne peut pas dépasser 10 000 €.'],
  ])('refuses the amount %s', async (amount, message) => {
    await open();
    await toCosts();
    type('cost-LODGING', amount);
    await click('Continuer');

    expect(summaryErrors()).toEqual([`Hébergement : ${message}`]);
    expect(messageOf('cost-LODGING')).toBe(message);
  });

  it('reports a wrong amount when leaving the field, not a missing one', async () => {
    await open();
    await toCosts();

    byId('cost-TRANSPORT').dispatchEvent(new Event('blur'));
    type('cost-FOOD', 'x');
    byId('cost-FOOD').dispatchEvent(new Event('blur'));
    await settle();

    expect(messageOf('cost-TRANSPORT')).toBeNull();
    expect(messageOf('cost-FOOD')).toBe('Indiquez un montant, par exemple 12,50.');
  });

  it('says what is mandatory', async () => {
    await open();
    expect(text(byId('visitedOn').labels![0])).toBe('Date de la visite (obligatoire)');
    await toCosts();
    expect(text(byId('costs-hint'))).toBe(
      "Indiquez le montant en euros pour vous seul, aller-retour, par exemple 12,50. Remplissez au moins un poste et laissez vides ceux que vous n'avez pas payés ; si rien ne vous a coûté, écrivez 0.",
    );
    type('cost-FOOD', '22');
    await click('Continuer');
    expect(text(byId('ratings-hint'))).toBe(
      'Une réponse est obligatoire pour chaque critère. 1 = très décevant, 5 = excellent.',
    );
  });

  it('asks for the ratings with native radio buttons', async () => {
    await open();
    await toRatings();

    const groups = Array.from(page.querySelectorAll('fieldset'));
    expect(groups.map((group) => text(group.querySelector('legend')))).toEqual([
      'Ambiance',
      'Restauration',
      'Accès',
      'Confort',
      'Rapport qualité-prix',
      'Accessibilité PMR',
    ]);
    const choices = groups.map((group) =>
      Array.from(group.querySelectorAll<HTMLInputElement>('input[type=radio]')),
    );
    expect(choices.map((group) => group.length)).toEqual([5, 5, 5, 5, 5, 6]);
    expect(choices.flat().some((choice) => choice.checked)).toBe(false);
    expect(new Set(choices[0].map((choice) => choice.name)).size).toBe(1);
    expect(new Set(choices.map((group) => group[0].name)).size).toBe(6);
    expect(text(choices[5][5].labels![0])).toBe('Je ne sais pas');
    expect(choices[0].map((choice) => text(choice.labels![0]))).toEqual(['1', '2', '3', '4', '5']);
    expect(choices[0][0].getAttribute('aria-label')).toBe('1, très décevant');
    expect(choices[0][1].getAttribute('aria-label')).toBeNull();
    expect(choices[0][4].getAttribute('aria-label')).toBe('5, excellent');
  });

  it('updates the total while typing', async () => {
    await open();
    await toCosts();
    const total = () => text(byId('costs-total'))!.replace(/[\u00a0\u202f]/g, ' ');
    expect(total()).toBe('Total : 0 €');

    type('cost-TRANSPORT', '60,50');
    type('cost-FOOD', '22');
    await settle();

    expect(total()).toBe('Total : 82,50 €');
    const group = page.querySelector('[role=group]')!;
    expect(group.getAttribute('aria-describedby')).toContain('costs-total');
    expect(byId('costs-total').closest('[aria-live], [role=status]')).toBeNull();
  });

  it('counts the remaining characters', async () => {
    await open();
    await toComment();
    expect(text(byId('comment-count'))!.replace(/\s/g, ' ')).toBe('2 000 caractères restants');

    type('comment', 'a'.repeat(150));
    await settle();
    expect(text(byId('comment-count'))!.replace(/\s/g, ' ')).toBe('1 850 caractères restants');

    type('comment', 'a'.repeat(1999));
    await settle();
    expect(text(byId('comment-count'))).toBe('1 caractère restant');

    type('comment', 'a'.repeat(2001));
    await click('Continuer');
    expect(text(byId('comment-count'))).toBe('1 caractère en trop');
    expect(messageOf('comment')).toBe('Le commentaire ne peut pas dépasser 2 000 caractères.');
  });

  it('goes back one step with the browser', async () => {
    await open();
    await toRatings();
    expect(url()).toBe(`${FORM}?etape=notes`);

    TestBed.inject(Location).back();
    await settle();

    expect(text(heading())).toBe('Combien avez-vous dépensé ?');
    expect(document.activeElement).toBe(heading());
    expect(byId('cost-TRANSPORT').value).toBe('60,50');

    await click('Retour');
    expect(byId('visitedOn').value).toBe('2026-11-09');
    expect(byId('transport').value).toBe('TRAIN');
  });

  it('returns to the summary after a change', async () => {
    await open();
    await toSummary();

    await click('Modifier les coûts');
    expect(text(heading())).toBe('Combien avez-vous dépensé ?');
    type('cost-FOOD', '30');
    await click('Continuer');

    expect(text(heading())).toBe('Relisez votre avis');
    expect(lines()).toContain('Total : 90,50 €');
  });

  it.each(['notes', 'relecture', 'inconnue'])(
    'starts again at the first step after a reload on %s',
    async (step) => {
      await open(`${FORM}?etape=${step}`);

      expect(text(heading())).toBe('Quand y êtes-vous allé ?');
      expect(url()).toBe(`${FORM}?etape=visite`);
      expect(page.querySelector('section.error-summary')).toBeNull();
    },
  );

  const PUBLISH = 'Publier mon avis';
  const submission = () => http.expectOne({ method: 'POST', url: 'api/stadiums/s1/reviews' });
  const refusal = () => page.querySelector<HTMLElement>('[data-refusal]');

  /** Answers the reading of the session that comes before each submission. */
  function session(pseudo: string | null = 'Marc62') {
    http
      .expectOne('api/session')
      .flush(
        pseudo && { pseudo, role: 'MEMBER', secondFactor: false },
        pseudo ? {} : { status: 204, statusText: 'No Content' },
      );
  }

  async function publish(name = PUBLISH) {
    button(name).click();
    await pause();
    session();
    await pause();
  }

  async function arriveOnStadium() {
    await pause();
    http
      .expectOne('api/stadiums/s1/statistics')
      .flush({ reviewCount: 0, rating: null, ratings: [], costs: null });
    http.expectOne('api/stadiums/s1/reviews?page=0').flush({ reviews: [], hasMore: false });
    await settle();
  }

  it('publishes the review and returns to the stadium', async () => {
    await open();
    await toSummary();

    button(PUBLISH).click();
    button(PUBLISH).click();
    await pause();
    session();
    await pause();
    expect(text(page.querySelector('[role=status]'))).toBe('Publication en cours…');
    const request = submission();
    expect(request.request.body).toEqual({
      id: expect.stringMatching(
        /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/,
      ),
      visitedOn: '2026-11-09',
      ratings: { ATMOSPHERE: 4, CATERING: 4, ACCESS: 4, COMFORT: 4, VALUE_FOR_MONEY: 4 },
      costs: { TRANSPORT: 60.5, FOOD: 22 },
      transport: 'TRAIN',
      departureCity: 'Lille',
      comment: 'Belle <b>ambiance</b>.',
    });
    request.flush({}, { status: 201, statusText: 'Created' });
    await arriveOnStadium();

    expect(url()).toBe('/stades/stade-bollaert-delelis');
    expect(TestBed.inject(ShellNotice).message()).toBe('Votre avis est publié.');
    expect(TestBed.inject(RecentPublication).take('s1')).toBe(false);
  });

  it('says when the review had already been published', async () => {
    await open();
    await toSummary();
    await publish();
    submission().flush({}, { status: 200, statusText: 'OK' });
    await arriveOnStadium();

    expect(TestBed.inject(ShellNotice).message()).toBe('Votre avis était déjà publié.');
  });

  it('retries with the same identifier', async () => {
    await open();
    await toSummary();
    await publish();
    const first = submission();
    first.flush(null, { status: 503, statusText: 'Unavailable' });
    await settle();

    expect(text(refusal())).toBe(
      "Votre avis n'a pas pu être envoyé. Votre saisie est conservée : réessayez dans quelques instants.",
    );
    expect(document.activeElement).toBe(refusal());
    expect(text(heading())).toBe('Relisez votre avis');

    await publish('Réessayer');
    const second = submission();
    expect(second.request.body).toEqual(first.request.body);
    second.flush({}, { status: 201, statusText: 'Created' });
    await arriveOnStadium();
  });

  it('asks to sign in again without losing the entry', async () => {
    await open();
    await toSummary();
    button(PUBLISH).click();
    await pause();
    session(null);
    await settle();

    expect(text(refusal())).toContain(
      'Votre session a expiré. Votre saisie est conservée : connectez-vous dans un nouvel onglet, puis réessayez.',
    );
    expect(document.activeElement).toBe(refusal());
    expect(text(byId(refusal()!.getAttribute('aria-labelledby')!))).toContain('Votre session');
    const link = refusal()!.querySelector('a')!;
    expect(text(link)).toBe('Se connecter (nouvel onglet)');
    expect(link.target).toBe('_blank');
    expect(link.getAttribute('href')).toBe('connexion');
    expect(text(page)).toContain('sous le pseudo Marc62.');

    await publish('Réessayer');
    submission().flush({}, { status: 201, statusText: 'Created' });
    await arriveOnStadium();
    expect(url()).toBe('/stades/stade-bollaert-delelis');
  });

  it('asks to sign in again when the session ends just before the submission', async () => {
    await open();
    await toSummary();
    await publish();
    submission().flush(null, { status: 403, statusText: 'Forbidden' });
    await pause();
    session(null);
    await settle();

    expect(text(refusal())).toContain('Votre session a expiré.');
  });

  it('does not sign the review with another name than the one shown', async () => {
    await open();
    await toSummary();
    button(PUBLISH).click();
    await pause();
    session('Lea59');
    await settle();

    expect(text(refusal())).toBe(
      'Vous êtes maintenant connecté sous le pseudo Lea59 : votre avis sera signé de ce pseudo. Pour publier quand même, réessayez.',
    );
    expect(text(page)).toContain('sous le pseudo Lea59.');

    button('Réessayer').click();
    await pause();
    session('Lea59');
    await pause();
    submission().flush({}, { status: 201, statusText: 'Created' });
    await arriveOnStadium();
  });

  it('does not take a network failure for the end of the session', async () => {
    await open();
    await toSummary();
    button(PUBLISH).click();
    await pause();
    http.expectOne('api/session').error(new ProgressEvent('error'));
    await settle();

    expect(text(refusal())).toContain("Votre avis n'a pas pu être envoyé.");
    expect(TestBed.inject(Session).user()?.pseudo).toBe('Marc62');
  });

  it('goes back to the page before the form once the review is published', async () => {
    await start();
    await harness.navigateByUrl('/conditions-utilisation');
    await open();
    await toSummary();
    TestBed.inject(Location).back();
    await settle();
    await click('Continuer');
    await publish();
    submission().flush({}, { status: 201, statusText: 'Created' });
    await arriveOnStadium();
    expect(url()).toBe('/stades/stade-bollaert-delelis');
    expect(TestBed.inject(ShellNotice).message()).toBe('Votre avis est publié.');

    TestBed.inject(Location).back();
    await settle();

    expect(url()).toBe('/conditions-utilisation');
  });

  it('does not blame the session when it is still there', async () => {
    await open();
    await toSummary();
    await publish();
    submission().flush(null, { status: 403, statusText: 'Forbidden' });
    await pause();
    session();
    await settle();

    expect(text(refusal())).toContain("Votre avis n'a pas pu être envoyé.");
  });

  it.each([
    [429, null, "Vous avez publié beaucoup d'avis en peu de temps. Réessayez dans une heure."],
    [404, null, "Votre avis n'a pas pu être envoyé."],
    [409, { code: 'id-conflict' }, "Votre avis n'a pas pu être envoyé."],
    [400, { errors: [{ field: 'id', code: 'required' }] }, "Votre avis n'a pas pu être envoyé."],
  ])('explains a refusal %i', async (status, body, message) => {
    await open();
    await toSummary();
    await publish();
    submission().flush(body, { status, statusText: 'Refused' });
    await settle();

    expect(text(refusal())).toContain(message);
    expect(document.activeElement).toBe(refusal());
  });

  it('returns to the step of the refused field', async () => {
    await open();
    await toSummary();
    await publish();
    submission().flush(
      { errors: [{ field: 'visitedOn', code: 'already-reviewed' }] },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();

    const message = 'Vous avez déjà donné votre avis sur ce stade pour cette date.';
    expect(text(heading())).toBe('Quand y êtes-vous allé ?');
    expect(summaryErrors()).toEqual([`Date de la visite : ${message}`]);
    expect(document.activeElement).toBe(page.querySelector('section.error-summary'));
    expect(messageOf('visitedOn')).toBe(message);

    type('visitedOn', '2026-11-10');
    await settle();
    expect(messageOf('visitedOn')).toBeNull();
    await click('Continuer');
    expect(text(heading())).toBe('Relisez votre avis');

    await publish();
    submission().flush(
      { errors: [{ field: 'costs.FOOD', code: 'too-high' }] },
      { status: 400, statusText: 'Bad Request' },
    );
    await settle();
    expect(text(heading())).toBe('Combien avez-vous dépensé ?');
    expect(messageOf('cost-FOOD')).toBe('Le montant ne peut pas dépasser 10 000 €.');
  });

  const dialog = () => page.querySelector('dialog')!;

  function closing() {
    const event = new Event('beforeunload', { cancelable: true });
    window.dispatchEvent(event);
    return event.defaultPrevented;
  }

  it('leaves without question when nothing is typed', async () => {
    await open();
    expect(closing()).toBe(false);
    button('Quitter').click();
    await arriveOnStadium();

    expect(url()).toBe('/stades/stade-bollaert-delelis');
  });

  it('asks before leaving', async () => {
    await open();
    await toCosts();
    expect(closing()).toBe(true);

    button('Quitter').click();
    await pause();
    expect(dialog().hasAttribute('open')).toBe(true);
    expect(text(byId(dialog().getAttribute('aria-labelledby')!))).toBe('Quitter sans publier ?');
    expect(text(byId(dialog().getAttribute('aria-describedby')!))).toBe(
      'Votre saisie sera perdue.',
    );
    expect(text(document.activeElement)).toBe('Continuer mon avis');
    await click('Continuer mon avis');
    expect(dialog().hasAttribute('open')).toBe(false);
    expect(url()).toBe(`${FORM}?etape=couts`);

    button('Quitter').click();
    await pause();
    dialog().close();
    await settle();
    expect(url()).toBe(`${FORM}?etape=couts`);

    button('Quitter').click();
    await pause();
    button('Quitter sans publier').click();
    await arriveOnStadium();
    expect(url()).toBe('/stades/stade-bollaert-delelis');
    expect(closing()).toBe(false);
  });

  it('keeps the history after staying', async () => {
    await open();
    button('Quitter').click();
    await arriveOnStadium();
    const navigation = harness.navigateByUrl(FORM);
    await navigation;
    await settle();
    type('visitedOn', '2026-11-09');
    const location = TestBed.inject(Location);

    for (let attempt = 0; attempt < 2; attempt++) {
      location.back();
      await pause();
      expect(dialog().hasAttribute('open')).toBe(true);
      await click('Continuer mon avis');
      expect(location.path()).toBe(FORM);
      expect(byId('visitedOn').value).toBe('2026-11-09');
    }
    await click('Continuer');
    expect(url()).toBe(`${FORM}?etape=couts`);
    location.back();
    await settle();
    expect(text(heading())).toBe('Quand y êtes-vous allé ?');
    expect(dialog().hasAttribute('open')).toBe(false);
  });

  it('explains an unknown or unavailable stadium', async () => {
    await open(FORM, null, 404);

    expect(text(heading())).toBe('Stade introuvable');
    expect(page.textContent).toContain("Ce stade n'est pas référencé.");
    expect(page.querySelector('form')).toBeNull();
  });
});
