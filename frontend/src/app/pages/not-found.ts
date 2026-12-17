import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

/** Page shown for an address that matches no route. */
@Component({
  selector: 'app-not-found',
  imports: [RouterLink],
  template: `
    <div class="mx-auto max-w-3xl pt-6 md:pt-10">
      <h1 class="text-2xl font-bold md:text-3xl">Page introuvable</h1>
      <p class="mt-3 text-slate-700">Cette page n'existe pas ou a été déplacée.</p>
      <p class="mt-6"><a routerLink="/" class="btn-secondary">Retour à l'accueil</a></p>
    </div>
  `,
})
export class NotFound {}
