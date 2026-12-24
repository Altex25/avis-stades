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

  it('forgets the user without a request', async () => {
    const loading = session.load();
    http.expectOne('api/session').flush({ pseudo: 'Julien' });
    await loading;

    session.forget();

    expect(session.user()).toBeNull();
    expect(session.loaded()).toBe(true);
  });

  it('tells when the session has been read', async () => {
    expect(session.loaded()).toBe(false);

    const loading = session.load();
    expect(session.loaded()).toBe(false);
    http.expectOne('api/session').flush(null, { status: 503, statusText: 'Service Unavailable' });
    await loading;

    expect(session.loaded()).toBe(true);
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
  describe('second factor', () => {
    const moderator = { pseudo: 'Sophie', role: 'MODERATOR', secondFactor: false };

    it('asks the server to send a code and says where it went', async () => {
      const requesting = session.requestCode();
      const request = http.expectOne({ method: 'POST', url: 'api/session/code' });
      request.flush(
        { maskedEmail: 's•••@example.org', expiresAt: '2026-12-08T10:05:00Z' },
        { status: 202, statusText: 'Accepted' },
      );

      expect(await requesting).toEqual({
        kind: 'sent',
        maskedEmail: 's•••@example.org',
        expiresAt: '2026-12-08T10:05:00Z',
      });
    });

    it('reports a code requested too soon with the delay to wait', async () => {
      const requesting = session.requestCode();
      http
        .expectOne('api/session/code')
        .flush(
          {},
          { status: 429, statusText: 'Too Many Requests', headers: { 'Retry-After': '42' } },
        );

      expect(await requesting).toEqual({ kind: 'throttled', retryAfterSeconds: 42 });
    });

    it('reports that a member may not ask for a code', async () => {
      const requesting = session.requestCode();
      http
        .expectOne('api/session/code')
        .flush({ code: 'second-factor-not-allowed' }, { status: 403, statusText: 'Forbidden' });

      expect(await requesting).toEqual({ kind: 'not-allowed' });
    });

    it('reports an unavailable server when asking for a code', async () => {
      const requesting = session.requestCode();
      http
        .expectOne('api/session/code')
        .flush(null, { status: 503, statusText: 'Service Unavailable' });

      expect(await requesting).toEqual({ kind: 'unavailable' });
    });

    it('confirms the session with the code and remembers the confirmed user', async () => {
      const confirming = session.confirmCode('482913');
      const request = http.expectOne({ method: 'POST', url: 'api/session/code/verification' });
      expect(request.request.body).toEqual({ code: '482913' });
      request.flush({ ...moderator, secondFactor: true });

      expect(await confirming).toEqual({ kind: 'confirmed' });
      expect(session.user()).toEqual({ ...moderator, secondFactor: true });
    });

    it('reports a wrong code with the attempts left', async () => {
      const confirming = session.confirmCode('000000');
      http
        .expectOne('api/session/code/verification')
        .flush(
          { code: 'invalid-code', remainingAttempts: 3 },
          { status: 400, statusText: 'Bad Request' },
        );

      expect(await confirming).toEqual({ kind: 'invalid', remainingAttempts: 3 });
    });

    it('reports an expired or used code', async () => {
      const confirming = session.confirmCode('482913');
      http
        .expectOne('api/session/code/verification')
        .flush({ code: 'code-expired' }, { status: 400, statusText: 'Bad Request' });

      expect(await confirming).toEqual({ kind: 'expired' });
    });

    it('reports an unavailable server when confirming', async () => {
      const confirming = session.confirmCode('482913');
      http
        .expectOne('api/session/code/verification')
        .flush(null, { status: 500, statusText: 'Server Error' });

      expect(await confirming).toEqual({ kind: 'unavailable' });
    });
  });
});
