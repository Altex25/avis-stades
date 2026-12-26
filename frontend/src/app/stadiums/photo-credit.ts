import { Component, computed, input } from '@angular/core';
import { PhotoLicence, StadiumPhoto } from './stadium-api';

/** Name of each licence, as shown in the form of the administrators and in the credit. */
export const LICENCE_LABELS: Record<PhotoLicence, string> = {
  ASSOCIATION: "Photo de l'association",
  PERMISSION: "Avec l'accord de l'auteur",
  PUBLIC_DOMAIN: 'Domaine public',
  CC0: 'CC0 1.0',
  CC_BY_2_0: 'CC BY 2.0',
  CC_BY_3_0: 'CC BY 3.0',
  CC_BY_4_0: 'CC BY 4.0',
  CC_BY_SA_2_0: 'CC BY-SA 2.0',
  CC_BY_SA_3_0: 'CC BY-SA 3.0',
  CC_BY_SA_4_0: 'CC BY-SA 4.0',
};

/** Address of the text of a Creative Commons licence, in French; nothing for the others. */
function licenceAddress(licence: PhotoLicence): string | null {
  if (licence === 'CC0') {
    return 'https://creativecommons.org/publicdomain/zero/1.0/deed.fr';
  }
  const parts = /^CC_(BY(?:_SA)?)_(\d)_(\d)$/.exec(licence);
  return parts
    ? `https://creativecommons.org/licenses/${parts[1].toLowerCase().replace('_', '-')}/${parts[2]}.${parts[3]}/deed.fr`
    : null;
}

/**
 * Credit of a stadium photo: its author, which leads to its source, and its licence. A Creative Commons photo is said
 * to be cropped, as these licences ask to tell the changes.
 */
@Component({
  selector: 'app-photo-credit',
  template: `Photo :
    @if (photo().source; as source) {
      <a [href]="source" rel="noopener">{{ photo().author }}</a>{{ separator() }}
    } @else {
      {{ photo().author }}{{ separator() }}
    }
    @if (address(); as address) {
      <a [href]="address" rel="noopener">{{ label() }}</a>, recadrée
    } @else if (photo().licence === 'PUBLIC_DOMAIN') {
      domaine public
    }`,
})
export class PhotoCredit {
  readonly photo = input.required<Pick<StadiumPhoto, 'author' | 'licence' | 'source'>>();

  protected readonly label = computed(() => LICENCE_LABELS[this.photo().licence]);
  protected readonly address = computed(() => licenceAddress(this.photo().licence));
  protected readonly separator = computed(() =>
    this.address() || this.photo().licence === 'PUBLIC_DOMAIN' ? ',' : '',
  );
}
