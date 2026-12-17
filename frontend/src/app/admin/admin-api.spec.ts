import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Session } from '../account/session';
import { AdminApi } from './admin-api';

describe('AdminApi', () => {
  let http: HttpTestingController;
  let api: AdminApi;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    api = TestBed.inject(AdminApi);
  });

  afterEach(() => http.verify());

  it('searches with the typed text', async () => {
    const searching = api.search('julien.v@orange.fr');
    const request = http.expectOne((r) => r.url === 'api/admin/accounts');
    expect(request.request.params.get('query')).toBe('julien.v@orange.fr');
    request.flush([]);

    expect(await searching).toEqual([]);
  });

  it('sends the chosen role', async () => {
    const changing = api.changeRole('a1', 'MODERATOR');
    const request = http.expectOne({ method: 'PUT', url: 'api/admin/accounts/a1/role' });
    expect(request.request.body).toEqual({ role: 'MODERATOR' });
    request.flush({ id: 'a1' });

    await changing;
  });

  it('reads the session again when the server refuses the administration', async () => {
    const reading = api.team();
    http.expectOne('api/admin/team').flush(null, { status: 403, statusText: 'Forbidden' });
    await new Promise((resolve) => setTimeout(resolve));
    http.expectOne('api/session').flush({ pseudo: 'Karim', role: 'MODERATOR', secondFactor: true });

    await expect(reading).rejects.toBeTruthy();
    expect(TestBed.inject(Session).user()?.role).toBe('MODERATOR');
  });
});
