import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiService } from '../../core/api.service';
import { ClaimListItem, Dashboard } from '../../core/models';
import { StatusBadge } from '../../shared/status-badge';
import { date, errorMessage, label, money } from '../../shared/format';

@Component({
  selector: 'app-my-claims',
  imports: [RouterLink, StatusBadge],
  templateUrl: './my-claims.html',
})
export class MyClaimsPage {
  private readonly api = inject(ApiService);

  protected readonly claims = signal<ClaimListItem[] | null>(null);
  protected readonly dashboard = signal<Dashboard | null>(null);
  protected readonly error = signal('');
  protected readonly money = money;
  protected readonly date = date;
  protected readonly label = label;

  constructor() {
    this.api.claims({ size: 100 }).subscribe({
      next: (page) => this.claims.set(page.content),
      error: (e) => this.error.set(errorMessage(e)),
    });
    this.api.dashboard().subscribe((d) => this.dashboard.set(d));
  }

  protected count(status: string): number {
    return this.dashboard()?.claimsByStatus[status] ?? 0;
  }
}
