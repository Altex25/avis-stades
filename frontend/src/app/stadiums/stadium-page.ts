import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Session } from '../account/session';
import { StadiumFigures } from '../reviews/stadium-figures';
import { StadiumReviews } from '../reviews/stadium-reviews';
import { StadiumDetails } from './stadium-api';
import { StadiumBanner } from './stadium-banner';
import { StadiumLookup, stadiumHeading } from './stadium-resolver';

const PLACES = new Intl.NumberFormat('fr-FR');

/**
 * Page of a stadium: where it is, who plays there and its capacity, over its photo when it has one, then its averages
 * and its reviews, which load on their own. Administrators also get a link to edit it.
 */
@Component({
  selector: 'app-stadium-page',
  imports: [NgTemplateOutlet, RouterLink, StadiumBanner, StadiumFigures, StadiumReviews],
  templateUrl: './stadium-page.html',
})
export class StadiumPage {
  readonly lookup = input.required<StadiumLookup>();

  private readonly session = inject(Session);

  protected readonly heading = computed(() => stadiumHeading(this.lookup()));
  protected readonly editable = computed(() => this.session.user()?.role === 'ADMIN');

  /** « Lens, France · RC Lens · 38 223 places », without what is unknown. */
  protected description(stadium: StadiumDetails): string {
    return [
      `${stadium.city}, ${stadium.country}`,
      stadium.clubs.join(', '),
      stadium.capacity === null ? '' : `${PLACES.format(stadium.capacity)} places`,
    ]
      .filter((part) => part)
      .join(' · ');
  }
}
