import { CanDeactivateFn } from '@angular/router';

/** Page that may hold an entry to lose. */
export interface Leavable {
  canLeave(): boolean | Promise<boolean>;
}

/** Asks the page before leaving it. There is none while the staff space shows something else, such as the code screen. */
export const leaveGuard: CanDeactivateFn<Leavable | null> = (page) => page?.canLeave() ?? true;
