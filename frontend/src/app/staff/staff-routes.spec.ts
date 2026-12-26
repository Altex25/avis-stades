import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../app.routes';
import { Session } from '../account/session';

describe('Staff routes', () => {
  it('lets an administrator leave the code screen shown instead of a stadium', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(routes, withComponentInputBinding()),
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const loading = TestBed.inject(Session).load();
    http
      .expectOne('api/session')
      .flush({ pseudo: 'karim_admin', role: 'ADMIN', secondFactor: false });
    await loading;
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/administration/stades/san-siro');
    http
      .expectOne('api/admin/team')
      .flush({ code: 'second-factor-required' }, { status: 401, statusText: 'Unauthorized' });
    await new Promise((resolve) => setTimeout(resolve));
    await harness.fixture.whenStable();
    const page = harness.fixture.nativeElement as HTMLElement;
    expect(page.querySelector('app-second-factor-challenge')).not.toBeNull();

    expect(await TestBed.inject(Router).navigateByUrl('/conditions-utilisation')).toBe(true);
  });
});
