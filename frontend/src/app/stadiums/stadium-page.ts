import { Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { StadiumLookup, stadiumHeading } from './stadium-resolver';

const PLACES = new Intl.NumberFormat('fr-FR');

/** Page of a stadium: where it is, who plays there and its capacity; what is unknown is left out. */
@Component({
  selector: 'app-stadium-page',
  imports: [RouterLink],
  templateUrl: './stadium-page.html',
})
export class StadiumPage {
  readonly lookup = input.required<StadiumLookup>();

  protected readonly heading = computed(() => stadiumHeading(this.lookup()));

  protected places(capacity: number): string {
    return `${PLACES.format(capacity)} places`;
  }
}
