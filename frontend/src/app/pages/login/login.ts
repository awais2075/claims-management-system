import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { errorMessage } from '../../shared/format';

/** Sample accounts from the seed data (V3, V5), to try each kind of user quickly. */
const SAMPLES = [
  { email: 'claimant.sg@example.com', who: 'Claimant (SG)' },
  { email: 'reviewer.sg@example.com', who: 'Reviewer (SG, limit 5,000)' },
  { email: 'surveyor.sg@example.com', who: 'Surveyor (SG)' },
  { email: 'supervisor.sg@example.com', who: 'Supervisor (SG)' },
  { email: 'reviewer.sgmy@example.com', who: 'Reviewer (SG and MY)' },
];

@Component({
  selector: 'app-login',
  imports: [FormsModule],
  templateUrl: './login.html',
})
export class LoginPage {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly samples = SAMPLES;
  protected email = '';
  protected password = '';
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  constructor() {
    if (this.auth.isSignedIn()) void this.router.navigateByUrl(this.auth.homeRoute());
  }

  protected useSample(email: string): void {
    this.email = email;
    this.password = 'Claims#2026';
  }

  protected async submit(): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await this.auth.login(this.email.trim(), this.password);
      await this.router.navigateByUrl(this.auth.homeRoute());
    } catch (e) {
      this.error.set(
        e instanceof HttpErrorResponse && e.status === 401 ? 'Wrong email or password, or the account is not active.' : errorMessage(e),
      );
    } finally {
      this.busy.set(false);
    }
  }
}
