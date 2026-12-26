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

  it('sends a photo with its credit, or the credit alone', async () => {
    const credit = {
      author: 'Marie',
      licence: 'CC0',
      source: 'https://a.test',
      framing: 'TOP',
    } as const;
    const photo = new Blob(['photo'], { type: 'image/jpeg' });
    for (const file of [photo, null]) {
      const saving = api.savePhoto('san-siro', credit, file);
      const request = http.expectOne({ method: 'PUT', url: 'api/admin/stadiums/san-siro/photo' });
      const body = request.request.body as FormData;
      expect(JSON.parse(await (body.get('credit') as Blob).text())).toEqual(credit);
      expect((body.get('credit') as Blob).type).toBe('application/json');
      expect(body.has('photo')).toBe(file !== null);
      request.flush({ slug: 'san-siro' });
      await saving;
    }
  });

  it('removes a photo', async () => {
    const removing = api.removePhoto('san-siro');
    http
      .expectOne({ method: 'DELETE', url: 'api/admin/stadiums/san-siro/photo' })
      .flush({ slug: 'san-siro' });

    expect((await removing).slug).toBe('san-siro');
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
