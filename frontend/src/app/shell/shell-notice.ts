import { Injectable, signal } from '@angular/core';

/**
 * Confirmation that the shell shows above the page a user has just been taken to, such as after signing out or
 * deleting the account. Announce it once the navigation is done: the shell clears it at the next navigation.
 */
@Injectable({ providedIn: 'root' })
export class ShellNotice {
  private readonly current = signal<string | null>(null);

  readonly message = this.current.asReadonly();

  announce(message: string): void {
    this.current.set(message);
  }

  clear(): void {
    this.current.set(null);
  }
}
