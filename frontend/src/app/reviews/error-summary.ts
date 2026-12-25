import { Component, ElementRef, inject, input } from '@angular/core';
import { StepError } from './review-steps';

/** Errors of a form, each one leading to its field. It receives the focus when it appears. */
@Component({
  selector: 'app-error-summary',
  template: `
    <section tabindex="-1" aria-labelledby="errors-title" class="error-summary mt-6">
      <h2 id="errors-title" class="font-semibold text-red-800">
        Le formulaire contient des erreurs
      </h2>
      <ul role="list" class="mt-2 list-disc space-y-2 pl-5 text-sm">
        @for (error of errors(); track error.label) {
          <li>
            <a [href]="'#' + error.target" (click)="lead($event, error.target)"
              >{{ error.label }} : {{ error.message }}</a
            >
          </li>
        }
      </ul>
    </section>
  `,
})
export class ErrorSummary {
  readonly errors = input.required<StepError[]>();

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  focus(): void {
    this.host.nativeElement.querySelector<HTMLElement>('section')?.focus();
  }

  protected lead(event: Event, target: string): void {
    event.preventDefault();
    document.getElementById(target)?.focus();
  }
}
