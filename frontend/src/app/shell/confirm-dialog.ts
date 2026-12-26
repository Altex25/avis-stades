import { Component, ElementRef, input, viewChild } from '@angular/core';

/** Modal question asked before losing something; Escape means no, and the safe answer has the focus. */
@Component({
  selector: 'app-confirm-dialog',
  template: `
    <dialog
      #dialog
      [attr.aria-labelledby]="name() + '-title'"
      [attr.aria-describedby]="name() + '-text'"
      (close)="answer()"
      class="m-auto w-[min(26rem,calc(100vw-2rem))] rounded-lg border border-transparent p-5 text-slate-900 shadow-xl backdrop:bg-slate-900/50"
    >
      <h2 [id]="name() + '-title'" class="text-xl font-semibold wrap-anywhere">{{ question() }}</h2>
      <p [id]="name() + '-text'" class="mt-2 text-slate-700">{{ consequence() }}</p>
      <div class="mt-5 flex flex-wrap gap-2">
        <button type="button" autofocus (click)="dialog.close()" class="btn-primary">
          {{ cancel() }}
        </button>
        <button type="button" (click)="dialog.close('confirm')" class="btn-danger-outline">
          {{ confirm() }}
        </button>
      </div>
    </dialog>
  `,
})
export class ConfirmDialog {
  /** Prefix of the identifiers, unique in the page. */
  readonly name = input.required<string>();
  readonly question = input.required<string>();
  readonly consequence = input.required<string>();
  /** Answer that goes on. */
  readonly confirm = input.required<string>();
  /** Answer that changes nothing. */
  readonly cancel = input.required<string>();

  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  private pending: Promise<boolean> | null = null;
  private resolve: ((confirmed: boolean) => void) | null = null;

  /** Opens the question, or joins the one already open. */
  ask(): Promise<boolean> {
    if (!this.pending) {
      this.pending = new Promise((resolve) => (this.resolve = resolve));
      const dialog = this.dialog().nativeElement;
      dialog.returnValue = '';
      dialog.showModal();
    }
    return this.pending;
  }

  protected answer(): void {
    this.resolve?.(this.dialog().nativeElement.returnValue === 'confirm');
    this.pending = null;
    this.resolve = null;
  }
}
