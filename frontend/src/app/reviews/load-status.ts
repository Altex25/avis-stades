import { Component, input, output } from '@angular/core';

/**
 * Progress of a block that loads on its own: waiting, failure and a button to try again. After a first failure the
 * button stays in place during the next attempt, so that it keeps the focus and a second failure is announced too.
 */
@Component({
  selector: 'app-load-status',
  template: `
    @if (loading()) {
      <p role="status" class="text-sm text-slate-700">{{ loadingText() }}</p>
    }
    @if (failed()) {
      <p role="alert" [id]="name() + '-error'" class="text-sm text-red-800">{{ errorText() }}</p>
    }
    @if (retryable()) {
      <button
        type="button"
        (click)="again.emit()"
        [attr.aria-disabled]="loading() ? 'true' : null"
        [attr.aria-describedby]="failed() ? name() + '-error' : null"
        class="btn-secondary mt-3"
      >
        Réessayer
      </button>
    }
  `,
})
export class LoadStatus {
  /** Prefix of the identifiers, unique in the page. */
  readonly name = input.required<string>();
  readonly loading = input.required<boolean>();
  readonly failed = input.required<boolean>();
  /** Whether an attempt has already failed. */
  readonly retryable = input.required<boolean>();
  readonly loadingText = input.required<string>();
  readonly errorText = input.required<string>();
  readonly again = output();
}
