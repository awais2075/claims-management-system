import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ApiService, ClaimQuery } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { ClaimListItem, Dashboard, Page, Reference } from '../../core/models';
import { StatusBadge } from '../../shared/status-badge';
import { date, daysSince, errorMessage, label, money } from '../../shared/format';

type Tab = 'MINE' | 'QUEUE' | 'OPEN' | 'CLOSED';

/**
 * Staff home: claims I'm working on, claims waiting to be picked up in my markets,
 * and all claims I can see. The backend limits every list to the person's markets.
 */
@Component({
  selector: 'app-work-queue',
  imports: [FormsModule, RouterLink, StatusBadge],
  templateUrl: './work-queue.html',
})
export class WorkQueuePage {
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly auth = inject(AuthService);

  protected readonly tab = signal<Tab>('MINE');
  protected readonly page = signal<Page<ClaimListItem> | null>(null);
  protected readonly dashboard = signal<Dashboard | null>(null);
  protected readonly reference = signal<Reference | null>(null);
  protected readonly error = signal('');
  protected readonly message = signal('');
  protected readonly busyId = signal('');
  protected filters = { market: '', claimType: '', subStatus: '', q: '' };
  protected pageNumber = 0;

  protected readonly subStatuses = computed(() => {
    const all = this.reference()?.subStatuses ?? [];
    return this.tab() === 'CLOSED' ? all.filter((s) => s.terminal) : all.filter((s) => !s.terminal);
  });

  protected readonly label = label;
  protected readonly money = money;
  protected readonly date = date;
  protected readonly daysSince = daysSince;

  constructor() {
    this.api.reference().subscribe((r) => this.reference.set(r));
    this.load();
  }

  protected select(tab: Tab): void {
    this.tab.set(tab);
    this.filters.subStatus = '';
    this.pageNumber = 0;
    this.load();
  }

  protected search(): void {
    this.pageNumber = 0;
    this.load();
  }

  protected goTo(page: number): void {
    this.pageNumber = page;
    this.load();
  }

  protected load(): void {
    const tab = this.tab();
    const query: ClaimQuery = {
      market: this.filters.market,
      claimType: this.filters.claimType,
      subStatus: this.filters.subStatus,
      q: this.filters.q.trim(),
      assignment: tab === 'MINE' ? 'MINE' : tab === 'QUEUE' ? 'UNASSIGNED' : '',
      state: tab === 'CLOSED' ? 'CLOSED' : 'OPEN',
      // Queues are first come, first served.
      sort: tab === 'CLOSED' ? 'newest' : 'oldest',
      page: this.pageNumber,
      size: 25,
    };
    this.error.set('');
    this.api.claims(query).subscribe({
      next: (p) => this.page.set(p),
      error: (e) => this.error.set(errorMessage(e)),
    });
    this.api.dashboard().subscribe((d) => this.dashboard.set(d));
  }

  /** Pick up straight from the queue, then open the claim. */
  protected pickUp(claim: ClaimListItem, event: Event): void {
    event.stopPropagation();
    this.busyId.set(claim.id);
    this.message.set('');
    this.api.pickUp(claim.id).subscribe({
      next: () => void this.router.navigate(['/claims', claim.id]),
      error: (e) => {
        this.busyId.set('');
        this.message.set(`${claim.claimNumber}: ${errorMessage(e)}`);
        this.load();
      },
    });
  }

  protected role(claim: ClaimListItem): string {
    const me = this.auth.user()?.id;
    return claim.assignees?.find((a) => a.userId === me)?.role ?? '';
  }
}
