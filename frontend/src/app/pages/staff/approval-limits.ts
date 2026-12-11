import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../../core/api.service';
import { ApprovalLimit, ApprovalLimits } from '../../core/models';
import { dateTime, errorMessage, label, money } from '../../shared/format';

/**
 * Approval limits in the markets where you work (D28, D29). Everyone on staff sees them;
 * a supervisor changes the limits of roles below theirs (reviewers), with a reason.
 */
@Component({
  selector: 'app-approval-limits',
  imports: [FormsModule],
  templateUrl: './approval-limits.html',
})
export class ApprovalLimitsPage {
  private readonly api = inject(ApiService);

  protected readonly data = signal<ApprovalLimits | null>(null);
  protected readonly error = signal('');
  protected readonly notice = signal('');
  protected readonly busy = signal(false);
  /** The limit being edited, as "market_role". */
  protected readonly editing = signal('');
  protected f = { amount: null as number | null, reason: '' };

  /** Limits grouped by market, in market order. */
  protected readonly markets = computed(() => {
    const byMarket = new Map<string, ApprovalLimit[]>();
    for (const l of this.data()?.limits ?? []) {
      byMarket.set(l.marketCode, [...(byMarket.get(l.marketCode) ?? []), l]);
    }
    return [...byMarket.entries()].map(([code, limits]) => ({ code, currency: limits[0].currencyCode, limits }));
  });

  protected readonly money = money;
  protected readonly dateTime = dateTime;
  protected readonly label = label;
  protected readonly key = (l: ApprovalLimit) => `${l.marketCode}_${l.roleCode}`;

  ngOnInit(): void {
    this.load();
  }

  protected load(): void {
    this.api.approvalLimits().subscribe({
      next: (d) => {
        this.data.set(d);
        this.error.set('');
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected edit(l: ApprovalLimit): void {
    this.notice.set('');
    this.error.set('');
    this.editing.set(this.editing() === this.key(l) ? '' : this.key(l));
    this.f = { amount: l.maxAmount, reason: '' };
  }

  protected save(l: ApprovalLimit): void {
    if (this.f.amount == null || !this.f.reason.trim()) return;
    this.busy.set(true);
    this.api.setApprovalLimit(l.marketCode, l.roleCode, this.f.amount, this.f.reason.trim()).subscribe({
      next: (saved) => {
        this.busy.set(false);
        this.editing.set('');
        this.notice.set(`${saved.roleName} limit in ${saved.marketCode} is now ${money(saved.maxAmount, saved.currencyCode)}.`);
        this.load();
      },
      error: (e) => {
        this.busy.set(false);
        this.error.set(errorMessage(e));
      },
    });
  }
}
