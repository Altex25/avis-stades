import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Session } from './session';

describe('Session', () => {
  let http: HttpTestingController;
  let session: Session;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    session = TestBed.inject(Session);
  });

  afterEach(() => http.verify());

  it('loads the signed-in user', async () => {
    const loading = session.load();
    http.expectOne('api/session').flush({ pseudo: 'Julien' });
    await loading;

    expect(session.user()).toEqual({ pseudo: 'Julien' });
  });

  it('stays anonymous on 204', async () => {
    const loading = session.load();
    http.expectOne('api/session').flush(null, { status: 204, statusText: 'No Content' });
    await loading;

    expect(session.user()).toBeNull();
  });

  it('stays anonymous when the API is unavailable', async () => {
    const loading = session.load();
    http.expectOne('api/session').flush(null, { status: 503, statusText: 'Service Unavailable' });
    await loading;

    expect(session.user()).toBeNull();
  });

  it('signs in and remembers the user', async () => {
    const signingIn = session.signIn('julien@example.org', 'Tribune-Nord7');
    const request = http.expectOne({ method: 'POST', url: 'api/session' });
    expect(request.request.body).toEqual({
      email: 'julien@example.org',
      password: 'Tribune-Nord7',
    });
    request.flush({ pseudo: 'Julien' });

    expect(await signingIn).toEqual({ kind: 'signed-in' });
    expect(session.user()).toEqual({ pseudo: 'Julien' });
  });

  it('reports invalid credentials', async () => {
    const signingIn = session.signIn('julien@example.org', 'Tribune-Sud7');
    http.expectOne('api/session').flush({}, { status: 401, statusText: 'Unauthorized' });

    expect(await signingIn).toEqual({ kind: 'invalid' });
    expect(session.user()).toBeNull();
  });

  it('reports an unverified account', async () => {
    const signingIn = session.signIn('julien@example.org', 'Tribune-Nord7');
    http
      .expectOne('api/session')
      .flush({ code: 'email-not-verified' }, { status: 403, statusText: 'Forbidden' });

    expect(await signingIn).toEqual({ kind: 'unverified' });
  });

  it('reports a slowdown with its delay', async () => {
    const signingIn = session.signIn('julien@example.org', 'Tribune-Nord7');
    http
      .expectOne('api/session')
      .flush(
        {},
        { status: 429, statusText: 'Too Many Requests', headers: { 'Retry-After': '30' } },
      );

    expect(await signingIn).toEqual({ kind: 'throttled', retryAfterSeconds: 30 });
  });

  it('reports any other failure as unavailable', async () => {
    const signingIn = session.signIn('julien@example.org', 'Tribune-Nord7');
    http.expectOne('api/session').flush({}, { status: 403, statusText: 'Forbidden' });

    expect(await signingIn).toEqual({ kind: 'unavailable' });
  });

  it('forgets the user after signing out', async () => {
    const signingIn = session.signIn('julien@example.org', 'Tribune-Nord7');
    http.expectOne('api/session').flush({ pseudo: 'Julien' });
    await signingIn;

    const signingOut = session.signOut();
    http
      .expectOne({ method: 'POST', url: 'api/session/logout' })
      .flush(null, { status: 204, statusText: 'No Content' });
    await new Promise((resolve) => setTimeout(resolve));
    http.expectOne('api/session').flush(null, { status: 204, statusText: 'No Content' });
    await signingOut;

    expect(session.user()).toBeNull();
  });

  it('asks the server for the session again after signing out, which brings a new CSRF token', async () => {
    const signingIn = session.signIn('julien@example.org', 'Tribune-Nord7');
    http.expectOne('api/session').flush({ pseudo: 'Julien' });
    await signingIn;

    const signingOut = session.signOut();
    http
      .expectOne({ method: 'POST', url: 'api/session/logout' })
      .flush(null, { status: 204, statusText: 'No Content' });
    await new Promise((resolve) => setTimeout(resolve));
    http
      .expectOne({ method: 'GET', url: 'api/session' })
      .flush(null, { status: 204, statusText: 'No Content' });
    await signingOut;

    expect(session.user()).toBeNull();
  });

  it('keeps the user signed in when the sign-out fails', async () => {
    const signingIn = session.signIn('julien@example.org', 'Tribune-Nord7');
    http.expectOne('api/session').flush({ pseudo: 'Julien' });
    await signingIn;

    const signingOut = session.signOut();
    http
      .expectOne({ method: 'POST', url: 'api/session/logout' })
      .flush(null, { status: 503, statusText: 'Service Unavailable' });

    await expect(signingOut).rejects.toBeTruthy();
    expect(session.user()).toEqual({ pseudo: 'Julien' });
  });
});
