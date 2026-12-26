import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { StadiumApi } from './stadium-api';

describe('StadiumApi', () => {
  let api: StadiumApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(StadiumApi);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('asks for the whole catalogue without a search', () => {
    api.search('').subscribe();

    const request = http.expectOne('api/stadiums');
    expect(request.request.params.has('q')).toBe(false);
    request.flush([]);
  });

  it('sends the search as typed', () => {
    api.search("l'été & co").subscribe();

    const request = http.expectOne((sent) => sent.url === 'api/stadiums');
    expect(request.request.params.get('q')).toBe("l'été & co");
    expect(request.request.urlWithParams).toContain('%26');
    request.flush([]);
  });

  it('reads a stadium by its slug', async () => {
    const stadium = api.stadium('san-siro');

    http.expectOne('api/stadiums/san-siro').flush({ slug: 'san-siro' });

    expect((await stadium).slug).toBe('san-siro');
  });
});
