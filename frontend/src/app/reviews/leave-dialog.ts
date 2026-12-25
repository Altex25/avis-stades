import { Component, ElementRef, viewChild } from '@angular/core';
import { CanDeactivateFn } from '@angular/router';

/** Page that may hold an entry to lose. */
export interface Leavable {
  canLeave(): boolean | Promise<boolean>;
}

/** Asks the page before leaving it. */
export const leaveGuard: CanDeactivateFn<Leavable> = (page) => page.canLeave();

/** Modal question asked before losing a review being written; Escape means staying. */
@Component({
  selector: 'app-leave-dialog',
  template: `
    <dialog
      #dialog
      aria-labelledby="leave-title"
      aria-describedby="leave-text"
      (close)="answer()"
      class="m-auto w-[min(26rem,calc(100vw-2rem))] rounded-lg p-5 text-slate-900 shadow-xl backdrop:bg-slate-900/50"
    >
      <h2 id="leave-title" class="text-xl font-semibold">Quitter sans publier ?</h2>
      <p id="leave-text" class="mt-2 text-slate-700">Votre saisie sera perdue.</p>
      <div class="mt-5 flex flex-wrap gap-2">
        <button type="button" autofocus (click)="dialog.close()" class="btn-primary">
          Continuer mon avis
        </button>
        <button type="button" (click)="dialog.close('leave')" class="btn-danger-outline">
          Quitter sans publier
        </button>
      </div>
    </dialog>
  `,
})
export class LeaveDialog {
  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  private question: Promise<boolean> | null = null;
  private resolve: ((leave: boolean) => void) | null = null;

  /** Opens the question, or joins the one already open. */
  ask(): Promise<boolean> {
    if (!this.question) {
      this.question = new Promise((resolve) => (this.resolve = resolve));
      const dialog = this.dialog().nativeElement;
      dialog.returnValue = '';
      dialog.showModal();
    }
    return this.question;
  }

  protected answer(): void {
    this.resolve?.(this.dialog().nativeElement.returnValue === 'leave');
    this.question = null;
    this.resolve = null;
  }
}
