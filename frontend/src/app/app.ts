import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from './core/auth.service';
import { ApiService } from './core/api.service';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app.html',
})
export class App {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(ApiService);

  protected signOut(): void {
    this.api.forgetReference();
    this.auth.logout();
  }

  protected roleSummary(): string {
    const user = this.auth.user();
    if (!user) return '';
    if (user.userType === 'CLAIMANT') return 'Claimant';
    // SG_SUPERVISOR -> "SG supervisor"
    return user.roles.map((r) => r.replace(/^([A-Z]+)_(.*)$/, (_, m: string, role: string) => `${m} ${role.toLowerCase()}`)).join(', ');
  }
}
