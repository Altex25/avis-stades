import { Title } from '@angular/platform-browser';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { Session } from '../account/session';
import { AdminAccount } from './admin-api';
import { AdminNotice } from './admin-notice';
import { AccountRoleForm } from './account-role-form';

describe('AccountRoleForm', () => {
  let http: HttpTestingController;
  let navigations: unknown[][];

  const julien: AdminAccount = {
    id: 'j1',
    pseudo: 'julien_v',
    maskedEmail: 'j•••@orange.fr',
    role: 'MEMBER',
    registeredAt: '2026-10-03T10:00:00Z',
    roleChangedAt: null,
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AccountRoleForm],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    navigations = [];
    const router = TestBed.inject(Router);
    router.navigate = (commands: unknown[]) => {
      navigations.push(commands);
      return Promise.resolve(true);
    };
  });

  afterEach(() => {
    http.verify();
    document.body.innerHTML = '';
  });

  async function render(account: AdminAccount = julien) {
    const fixture = TestBed.createComponent(AccountRoleForm);
    fixture.componentRef.setInput('id', account.id);
    document.body.appendChild(fixture.nativeElement);
    const page = fixture.nativeElement as HTMLElement;
    const settle = async () => {
      for (let round = 0; round < 3; round++) {
        await new Promise((resolve) => setTimeout(resolve));
        await fixture.whenStable();
      }
    };
    await settle();
    http.expectOne(`api/admin/accounts/${account.id}`).flush(account);
    await settle();
    return { page, settle };
  }

  function choose(page: HTMLElement, label: string) {
    const radio = [...page.querySelectorAll<HTMLInputElement>('input[type=radio]')].find((input) =>
      input.closest('label')?.textContent?.includes(label),
    )!;
    radio.checked = true;
    radio.dispatchEvent(new Event('change'));
  }

  function save(page: HTMLElement) {
    page.querySelector<HTMLFormElement>('form')!.requestSubmit();
  }

  it('describes the account and checks its current role', async () => {
    const { page } = await render();

    expect(page.querySelector('h2')!.textContent?.trim()).toBe('julien_v');
    expect(page.textContent?.replace(/\s+/g, ' ')).toContain(
      'j•••@orange.fr · inscription le 3 oct. 2026 · rôle actuel : membre',
    );
    expect(page.querySelector('legend')!.textContent?.trim()).toBe('Rôle');
    const radios = [...page.querySelectorAll<HTMLInputElement>('input[type=radio]')];
    expect(radios).toHaveLength(3);
    expect(radios.every((radio) => radio.name === radios[0].name)).toBe(true);
    expect(radios.find((radio) => radio.checked)!.value).toBe('MEMBER');
    expect(page.textContent).toContain(
      'Traite les signalements et les avis en attente. Code à usage unique demandé à chaque connexion.',
    );
    expect(page.textContent).toContain(
      'Un e-mail préviendra julien_v. Le changement est inscrit au journal avec votre pseudo.',
    );
    expect(page.querySelector('a')!.textContent?.trim()).toBe('Annuler');
    expect(page.querySelector('a')!.getAttribute('href')).toBe('/administration');
  });

  it('names the account in the page title', async () => {
    await render();

    expect(TestBed.inject(Title).getTitle()).toBe('Rôle de julien_v · Avis Stades');
  });

  it('saves the chosen role and goes back with a confirmation', async () => {
    const { page, settle } = await render();

    choose(page, 'Modérateur');
    save(page);
    await settle();
    const request = http.expectOne({ method: 'PUT', url: 'api/admin/accounts/j1/role' });
    expect(request.request.body).toEqual({ role: 'MODERATOR' });
    request.flush({ ...julien, role: 'MODERATOR' });
    await settle();

    expect(navigations).toEqual([['/administration']]);
    expect(TestBed.inject(AdminNotice).take()).toBe(
      "julien_v a maintenant le rôle modérateur. Un e-mail le lui annonce, et le changement s'applique dès sa prochaine action.",
    );
  });

  it('goes back without a request when the role is unchanged', async () => {
    const { page, settle } = await render();

    save(page);
    await settle();

    http.expectNone((request) => request.method === 'PUT');
    expect(navigations).toEqual([['/administration']]);
  });

  it('explains and focuses the refusal for the last administrator', async () => {
    const { page, settle } = await render({ ...julien, role: 'ADMIN' });

    choose(page, 'Membre');
    save(page);
    await settle();
    http
      .expectOne('api/admin/accounts/j1/role')
      .flush({ code: 'last-admin' }, { status: 409, statusText: 'Conflict' });
    await settle();

    const alert = page.querySelector<HTMLElement>('[role=alert]')!;
    expect(alert.textContent?.trim()).toBe(
      "julien_v est le dernier administrateur. Nommez d'abord un autre administrateur avant de lui retirer ce rôle.",
    );
    expect(document.activeElement).toBe(alert);
    expect(navigations).toEqual([]);
  });

  it('explains an account that no longer exists or is not confirmed', async () => {
    const { page, settle } = await render();

    choose(page, 'Administrateur');
    save(page);
    await settle();
    http
      .expectOne('api/admin/accounts/j1/role')
      .flush({ code: 'account-not-verified' }, { status: 409, statusText: 'Conflict' });
    await settle();
    expect(page.querySelector('[role=alert]')!.textContent?.trim()).toBe(
      "Ce compte n'a pas encore confirmé son adresse e-mail : son rôle ne peut pas changer.",
    );

    save(page);
    await settle();
    http
      .expectOne('api/admin/accounts/j1/role')
      .flush({ code: 'account-not-found' }, { status: 404, statusText: 'Not Found' });
    await settle();
    expect(page.querySelector('[role=alert]')!.textContent?.trim()).toBe(
      "Ce compte n'existe plus.",
    );
  });

  it('reads the session again after changing its own role', async () => {
    const loading = TestBed.inject(Session).load();
    http
      .expectOne('api/session')
      .flush({ pseudo: 'karim_admin', role: 'ADMIN', secondFactor: true });
    await loading;
    const { page, settle } = await render({ ...julien, pseudo: 'karim_admin', role: 'ADMIN' });

    choose(page, 'Modérateur');
    save(page);
    await settle();
    http
      .expectOne('api/admin/accounts/j1/role')
      .flush({ ...julien, pseudo: 'karim_admin', role: 'MODERATOR' });
    await settle();
    http
      .expectOne('api/session')
      .flush({ pseudo: 'karim_admin', role: 'MODERATOR', secondFactor: true });
    await settle();

    expect(TestBed.inject(Session).user()?.role).toBe('MODERATOR');
    expect(navigations).toEqual([['/administration']]);
  });

  it('says when the account cannot be found', async () => {
    const fixture = TestBed.createComponent(AccountRoleForm);
    fixture.componentRef.setInput('id', 'gone');
    document.body.appendChild(fixture.nativeElement);
    await fixture.whenStable();
    http
      .expectOne('api/admin/accounts/gone')
      .flush({ code: 'account-not-found' }, { status: 404, statusText: 'Not Found' });
    for (let round = 0; round < 3; round++) {
      await new Promise((resolve) => setTimeout(resolve));
      await fixture.whenStable();
    }

    expect(
      (fixture.nativeElement as HTMLElement).querySelector('[role=alert]')!.textContent?.trim(),
    ).toBe("Ce compte n'existe plus.");
  });
});
