import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { AdminAccount, RoleChange } from './admin-api';
import { AdminNotice } from './admin-notice';
import { RoleManagement } from './role-management';

describe('RoleManagement', () => {
  let http: HttpTestingController;

  const karim: AdminAccount = {
    id: 'k1',
    pseudo: 'karim_admin',
    maskedEmail: 'k•••@example.org',
    role: 'ADMIN',
    registeredAt: '2026-09-01T10:00:00Z',
    roleChangedAt: null,
  };
  const claire: AdminAccount = {
    id: 'c1',
    pseudo: 'modo_claire',
    maskedEmail: 'c•••@free.fr',
    role: 'MODERATOR',
    registeredAt: '2026-09-14T10:00:00Z',
    roleChangedAt: '2026-12-08T13:02:00Z',
  };
  const julien: AdminAccount = {
    id: 'j1',
    pseudo: 'julien_v',
    maskedEmail: 'j•••@orange.fr',
    role: 'MEMBER',
    registeredAt: '2026-10-03T10:00:00Z',
    roleChangedAt: null,
  };
  const changes: RoleChange[] = [
    {
      changedAt: '2026-12-08T13:02:00Z',
      authorPseudo: 'karim_admin',
      accountPseudo: 'modo_claire',
      previousRole: 'MEMBER',
      newRole: 'MODERATOR',
    },
    {
      changedAt: '2026-11-04T17:30:00Z',
      authorPseudo: 'karim_admin',
      accountPseudo: null,
      previousRole: 'MODERATOR',
      newRole: 'MEMBER',
    },
  ];

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [RoleManagement],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    document.body.innerHTML = '';
  });

  async function render(team: AdminAccount[] = [karim, claire], history: RoleChange[] = changes) {
    const fixture = TestBed.createComponent(RoleManagement);
    document.body.appendChild(fixture.nativeElement);
    const page = fixture.nativeElement as HTMLElement;
    const settle = async () => {
      for (let round = 0; round < 3; round++) {
        await new Promise((resolve) => setTimeout(resolve));
        await fixture.whenStable();
      }
    };
    await settle();
    http.expectOne('api/admin/team').flush(team);
    http.expectOne('api/admin/role-changes').flush(history);
    await settle();
    return { page, settle };
  }

  async function search(page: HTMLElement, settle: () => Promise<void>, text: string) {
    const field = page.querySelector<HTMLInputElement>('#account-search')!;
    field.value = text;
    field.dispatchEvent(new Event('input'));
    page.querySelector<HTMLFormElement>('form')!.requestSubmit();
    await settle();
  }

  it('lists the team with the date of each role', async () => {
    const { page } = await render();

    const items = [...page.querySelectorAll('#team li')].map((item) =>
      item.textContent?.replace(/\s+/g, ' ').trim(),
    );
    expect(items[0]).toContain('karim_admin');
    expect(items[0]).toContain('Administrateur');
    expect(items[0]).not.toContain('depuis');
    expect(items[1]).toContain('Modérateur depuis le 8 déc. 2026');
    const edit = page.querySelector<HTMLAnchorElement>('#team li:nth-child(2) a')!;
    expect(edit.getAttribute('href')).toBe('/administration/comptes/c1');
    expect(edit.textContent?.replace(/\s+/g, ' ').trim()).toBe('Modifier le rôle de modo_claire');
  });

  it('finds accounts and links to their page', async () => {
    const { page, settle } = await render();

    await search(page, settle, '  julien ');
    const request = http.expectOne((r) => r.url === 'api/admin/accounts');
    expect(request.request.params.get('query')).toBe('julien');
    request.flush([julien, { ...julien, id: 'j2', pseudo: 'julien59' }]);
    await settle();

    expect(page.querySelector('#search-status')!.textContent?.trim()).toBe('2 comptes trouvés');
    const result = page.querySelector('#search-results li')!.textContent?.replace(/\s+/g, ' ');
    expect(result).toContain('j•••@orange.fr · membre · inscription le 3 oct. 2026');
    const link = page.querySelector<HTMLAnchorElement>('#search-results li a')!;
    expect(link.getAttribute('href')).toBe('/administration/comptes/j1');
    expect(link.textContent?.replace(/\s+/g, ' ').trim()).toBe('Voir la fiche de julien_v');
  });

  it('says when one account is found', async () => {
    const { page, settle } = await render();

    await search(page, settle, 'julien');
    http.expectOne((r) => r.url === 'api/admin/accounts').flush([julien]);
    await settle();

    expect(page.querySelector('#search-status')!.textContent?.trim()).toBe('1 compte trouvé');
  });

  it('says when nothing matches', async () => {
    const { page, settle } = await render();

    await search(page, settle, 'personne@orange.fr');
    http.expectOne((r) => r.url === 'api/admin/accounts').flush([]);
    await settle();

    expect(page.querySelector('#search-status')!.textContent?.trim()).toBe(
      'Aucun compte ne correspond à « personne@orange.fr ».',
    );
  });

  it('asks for something to search', async () => {
    const { page, settle } = await render();

    await search(page, settle, '   ');

    http.expectNone((r) => r.url === 'api/admin/accounts');
    expect(page.querySelector('#account-search')!.getAttribute('aria-invalid')).toBe('true');
    expect(page.textContent).toContain('Saisissez un pseudo ou une adresse e-mail.');
    expect(document.activeElement).toBe(page.querySelector('#account-search'));
  });

  it('announces the missing search each time it is sent', async () => {
    const { page, settle } = await render();
    const region = page.querySelector('#account-search-error')!;
    expect(region.getAttribute('role')).toBe('alert');
    expect(region.textContent?.trim()).toBe('');
    const announced: string[] = [];
    new MutationObserver(() => announced.push(region.textContent!.trim())).observe(region, {
      childList: true,
      subtree: true,
      characterData: true,
    });

    await search(page, settle, '');
    await search(page, settle, '');

    expect(
      announced.filter((text) => text === 'Saisissez un pseudo ou une adresse e-mail.'),
    ).toHaveLength(2);
  });

  it('lists the latest changes, a deleted account included', async () => {
    const { page } = await render();

    const items = [...page.querySelectorAll('#role-changes li')].map((item) =>
      item.textContent?.replace(/\s+/g, ' ').trim(),
    );
    expect(items[0]).toBe('8 déc. 2026 · karim_admin : modo_claire, membre → modérateur');
    expect(items[1]).toBe('4 nov. 2026 · karim_admin : compte supprimé, modérateur → membre');
  });

  it('says when no role has changed yet', async () => {
    const { page } = await render([karim], []);

    expect(page.querySelector('#role-changes')!.textContent).toContain(
      "Aucun changement pour l'instant.",
    );
  });

  it('shows and focuses the confirmation of a change', async () => {
    TestBed.inject(AdminNotice).announce(
      "julien_v a maintenant le rôle modérateur. Un e-mail le lui annonce, et le changement s'applique dès sa prochaine action.",
    );
    const { page } = await render();

    const confirmation = page.querySelector<HTMLElement>('#role-confirmation')!;
    expect(confirmation.getAttribute('role')).toBe('status');
    expect(confirmation.textContent).toContain('julien_v a maintenant le rôle modérateur.');
    expect(document.activeElement).toBe(confirmation);
  });

  it('reports an unavailable service', async () => {
    const fixture = TestBed.createComponent(RoleManagement);
    document.body.appendChild(fixture.nativeElement);
    await fixture.whenStable();
    http.expectOne('api/admin/team').flush(null, { status: 500, statusText: 'Error' });
    http.expectOne('api/admin/role-changes').flush([]);
    for (let round = 0; round < 3; round++) {
      await new Promise((resolve) => setTimeout(resolve));
      await fixture.whenStable();
    }

    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      'Le service est momentanément indisponible.',
    );
  });
});
