import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { AccountRole, Session, SignedInUser } from '../account/session';
import { MyAccount } from './my-account-api';
import { MyAccountPage } from './my-account';

describe('MyAccountPage', () => {
  let http: HttpTestingController;

  const marc: MyAccount = {
    pseudo: 'ogcn_06',
    email: 'marc@example.org',
    role: 'MEMBER',
    registeredAt: '2026-10-03T10:00:00Z',
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [MyAccountPage],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    document.body.innerHTML = '';
  });

  async function signedInAs(role: AccountRole | null) {
    const loading = TestBed.inject(Session).load();
    const request = http.expectOne('api/session');
    if (role) {
      request.flush({ pseudo: 'ogcn_06', role, secondFactor: false } satisfies SignedInUser);
    } else {
      request.flush(null, { status: 204, statusText: 'No Content' });
    }
    await loading;
  }

  async function render() {
    const fixture = TestBed.createComponent(MyAccountPage);
    document.body.appendChild(fixture.nativeElement);
    const page = fixture.nativeElement as HTMLElement;
    const settle = async () => {
      for (let round = 0; round < 3; round++) {
        await new Promise((resolve) => setTimeout(resolve));
        await fixture.whenStable();
      }
    };
    await settle();
    return { page, settle };
  }

  async function renderAccount(account: MyAccount = marc) {
    await signedInAs(account.role);
    const { page, settle } = await render();
    http.expectOne('api/account').flush(account);
    await settle();
    return page;
  }

  function text(page: HTMLElement): string {
    return page.textContent?.replace(/\s+/g, ' ') ?? '';
  }

  it('leads to the reviews', async () => {
    const page = await renderAccount();

    expect(page.querySelector('a[href="/mon-compte/avis"]')!.textContent).toBe('Voir mes avis');
  });

  function terms(page: HTMLElement, heading: string): string[][] {
    const section = [...page.querySelectorAll('section')].find(
      (candidate) => candidate.querySelector('h2')?.textContent?.trim() === heading,
    )!;
    return [...section.querySelectorAll('dt')].map((term) => [
      term.textContent!.trim(),
      term.nextElementSibling!.textContent!.trim().replace(/\s+/g, ' '),
    ]);
  }

  it('describes the account of a member', async () => {
    const page = await renderAccount();

    expect(page.querySelector('h1')!.textContent?.trim()).toBe('Mon compte');
    expect([...page.querySelectorAll('h2')].map((heading) => heading.textContent?.trim())).toEqual([
      'Profil',
      'Mes avis',
      'Sécurité',
      'Supprimer mon compte',
    ]);
    expect(terms(page, 'Profil')).toEqual([
      ['Pseudo', 'ogcn_06'],
      ['Adresse e-mail', 'marc@example.org'],
      ['Inscription', 'le 3 oct. 2026'],
    ]);
    expect(terms(page, 'Sécurité')).toEqual([['Rôle', 'Membre']]);
    expect(text(page)).toContain(
      "Votre compte, votre adresse et tout ce que vous avez déposé sont effacés. Vos signalements d'avis et, si vous avez modéré, vos décisions sont conservés, sans lien avec vous. Cette action est définitive.",
    );
  });

  it('tells a moderator the code is asked at each sign-in', async () => {
    const page = await renderAccount({ ...marc, role: 'MODERATOR' });

    expect(terms(page, 'Sécurité')).toEqual([
      ['Rôle', 'Modérateur'],
      ['Double authentification', 'Code à usage unique demandé à chaque connexion.'],
    ]);
  });

  it('invites a visitor to sign in', async () => {
    await signedInAs(null);
    const { page } = await render();

    expect(page.querySelector('h1')!.textContent?.trim()).toBe('Mon compte');
    expect(text(page)).toContain('Connectez-vous pour voir votre compte.');
    const link = page.querySelector('a')!;
    expect(link.textContent?.trim()).toBe('Se connecter');
    expect(link.getAttribute('href')).toBe('/connexion');
    expect(link.classList).toContain('btn-secondary');
    http.expectNone('api/account');
  });

  it('tells that the account is loading', async () => {
    await signedInAs('MEMBER');
    const { page } = await render();

    expect(page.querySelector('[role=status]')!.textContent?.trim()).toBe('Chargement du compte…');
    http.expectOne('api/account').flush(marc);
  });

  it('reports a failure', async () => {
    await signedInAs('MEMBER');
    const { page, settle } = await render();
    http.expectOne('api/account').flush(null, { status: 500, statusText: 'Server Error' });
    await settle();

    expect(page.querySelector('[role=alert]')!.textContent?.trim()).toBe(
      'Le service est momentanément indisponible. Réessayez dans quelques instants.',
    );
  });

  it('answers a 403 by inviting to sign in', async () => {
    await signedInAs('MEMBER');
    const { page, settle } = await render();
    http.expectOne('api/account').flush(null, { status: 403, statusText: 'Forbidden' });
    await settle();
    http.expectOne('api/session').flush(null, { status: 204, statusText: 'No Content' });
    await settle();

    expect(text(page)).toContain('Connectez-vous pour voir votre compte.');
    expect(page.querySelector('[role=alert]')).toBeNull();
  });

  it('links to the deletion screen', async () => {
    const page = await renderAccount();

    const link = [...page.querySelectorAll('a')].find(
      (anchor) => anchor.textContent?.trim() === 'Supprimer mon compte…',
    )!;
    expect(link.getAttribute('href')).toBe('/mon-compte/suppression');
  });
});
