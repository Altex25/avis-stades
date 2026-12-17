import { Injectable } from '@angular/core';

/** Message that the account page leaves for the administration page it returns to, read once. */
@Injectable({ providedIn: 'root' })
export class AdminNotice {
  private message: string | null = null;

  announce(message: string): void {
    this.message = message;
  }

  take(): string | null {
    const message = this.message;
    this.message = null;
    return message;
  }
}
