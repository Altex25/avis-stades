import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Session } from './session';
import { signedInGuard } from './signed-in-guard';

@Component({ template: '<h1>Page</h1>' })
class Page {}

describe('signedInGuard', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([
          { path: 'connexion', component: Page },
          { path: 'stades/:slug/avis', component: Page, canActivate: [signedInGuard] },
        ]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function open(user: object | null) {
    void TestBed.inject(Session).load();
    const harness = await RouterTestingHarness.create();
    const navigation = harness.navigateByUrl('/stades/san-siro/avis?etape=visite');
    await new Promise((resolve) => setTimeout(resolve));
    expect(TestBed.inject(Router).url).toBe('/');
    http
      .expectOne('api/session')
      .flush(user, user ? {} : { status: 204, statusText: 'No Content' });
    await navigation;
    return TestBed.inject(Router).url;
  }

  it('waits for the session, then lets a member through', async () => {
    expect(await open({ pseudo: 'Marc62', role: 'MEMBER', secondFactor: false })).toBe(
      '/stades/san-siro/avis?etape=visite',
    );
  });

  it('sends a visitor to sign in, with the way back', async () => {
    expect(await open(null)).toBe('/connexion?retour=%2Fstades%2Fsan-siro%2Favis%3Fetape%3Dvisite');
  });
});
