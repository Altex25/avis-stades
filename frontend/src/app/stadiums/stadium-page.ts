import { Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { StadiumFigures } from '../reviews/stadium-figures';
import { StadiumReviews } from '../reviews/stadium-reviews';
import { StadiumDetails } from './stadium-api';
import { StadiumLookup, stadiumHeading } from './stadium-resolver';

const PLACES = new Intl.NumberFormat('fr-FR');

/**
 * Page of a stadium: where it is, who plays there and its capacity, then its averages and its reviews, which load on
 * their own.
 */
@Component({
  selector: 'app-stadium-page',
  imports: [RouterLink, StadiumFigures, StadiumReviews],
  templateUrl: './stadium-page.html',
})
export class StadiumPage {
  readonly lookup = input.required<StadiumLookup>();

  protected readonly heading = computed(() => stadiumHeading(this.lookup()));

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
