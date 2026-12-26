import { Component, computed, input } from '@angular/core';
import { FormField } from '@angular/forms/signals';
import { PhotoFiles } from './photo-files';
import { PhotosField } from './photos-field';
import { LONGEST_COMMENT, ReviewFields } from './review-draft';
import { remainingText } from './review-labels';
import { visibleError } from './review-steps';

/** Fourth step of a review: an optional comment in plain text, and photos. */
@Component({
  selector: 'app-comment-step',
  imports: [FormField, PhotosField],
  template: `
    <label for="comment" class="field-label">Commentaire (facultatif)</label>
    <p id="comment-hint" class="field-hint">
      Il sera public. Respectez les
      <a href="conditions-utilisation" target="_blank"
        >conditions d'utilisation<span class="sr-only"> (nouvel onglet)</span></a
      >
      : pas de propos injurieux ni de données personnelles de tiers.
    </p>
    <textarea
      id="comment"
      rows="8"
      [formField]="fields().comment"
      [attr.aria-invalid]="error() ? 'true' : null"
      [attr.aria-describedby]="
        error() ? 'comment-hint comment-count comment-error' : 'comment-hint comment-count'
      "
      class="field-input"
    ></textarea>
    <p id="comment-count" class="field-hint">{{ count() }}</p>
    @if (error(); as message) {
      <p id="comment-error" class="field-error">{{ message }}</p>
    }
    <app-photos-field [fields]="fields()" [attempted]="attempted()" [files]="files()" />
  `,
})
export class CommentStep {
  readonly fields = input.required<ReviewFields>();
  readonly attempted = input.required<boolean>();
  readonly files = input.required<PhotoFiles>();

  protected readonly error = computed(() => visibleError(this.fields().comment, this.attempted()));
  protected readonly count = computed(() =>
    remainingText(this.fields().comment().value(), LONGEST_COMMENT),
  );
}
