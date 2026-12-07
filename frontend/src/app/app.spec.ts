import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Title } from '@angular/platform-browser';
import { Router, TitleStrategy, provideRouter } from '@angular/router';
import { App } from './app';
import { routes } from './app.routes';
import { PageTitleStrategy } from './shell/page-title-strategy';

describe('App', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(routes),
        { provide: TitleStrategy, useClass: PageTitleStrategy },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  async function render(environment: string | null) {
    const fixture = TestBed.createComponent(App);
    document.body.appendChild(fixture.nativeElement);
    fixture.detectChanges();
    http.expectOne('api/environment').flush({ name: environment });
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  it('starts with a skip link that moves the focus to the main content without navigating', async () => {
    const fixture = await render(null);
    const page = fixture.nativeElement as HTMLElement;

    const skipLink = page.querySelector('a')!;
    expect(skipLink.textContent?.trim()).toBe('Aller au contenu');
    const click = new MouseEvent('click', { bubbles: true, cancelable: true });
    skipLink.dispatchEvent(click);

    expect(click.defaultPrevented).toBe(true);
    expect(document.activeElement).toBe(page.querySelector('main#contenu'));
    page.remove();
  });

  it('warns that recette is a test environment', async () => {
    const fixture = await render('recette');

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Environnement de test');
    fixture.nativeElement.remove();
  });

  it('shows no warning in production', async () => {
    const fixture = await render(null);

    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain(
      'Environnement de test',
    );
    fixture.nativeElement.remove();
  });

  it('names every page and moves the focus to its heading after a navigation', async () => {
    const fixture = await render(null);
    const router = TestBed.inject(Router);
    const title = TestBed.inject(Title);

    await router.navigateByUrl('/conditions-utilisation');
    expect(title.getTitle()).toBe("Conditions d'utilisation · Avis Stades");

    await router.navigateByUrl('/adresse-inconnue');
    await fixture.whenStable();
    expect(title.getTitle()).toBe('Page introuvable · Avis Stades');
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
    expect(document.activeElement?.tagName).toBe('H1');
    expect(document.activeElement?.textContent).toContain('Page introuvable');
    fixture.nativeElement.remove();
  });

  it('leaves the focus in place when only the query parameters change', async () => {
    const fixture = await render(null);
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/adresse-inconnue');
    await router.navigateByUrl('/conditions-utilisation');
    await new Promise((resolve) => setTimeout(resolve));
    const link = (fixture.nativeElement as HTMLElement).querySelector<HTMLElement>('nav a')!;
    link.focus();

    await router.navigateByUrl('/conditions-utilisation?jeton=abc');
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();

    expect(document.activeElement).toBe(link);
    fixture.nativeElement.remove();
  });
});
