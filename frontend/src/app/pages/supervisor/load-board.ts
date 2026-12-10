import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { EMPTY, expand, forkJoin, map, reduce } from 'rxjs';
import { ApiService } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { ClaimListItem, Exposure, Reference, StaffMember, TeamPerformance } from '../../core/models';
import { StatusBadge } from '../../shared/status-badge';
import { daysSince, errorMessage, label, money } from '../../shared/format';

const SURVEY_STAGE = ['SURVEY_REQUIRED', 'SURVEY_SCHEDULED', 'SURVEY_COMPLETED'];
/** Open sub-statuses in the order a claim moves through them. */
const WORKFLOW_ORDER = ['RECEIVED', 'UNDER_REVIEW', 'DOCUMENTS_REQUESTED', 'DOCUMENTS_RECEIVED', ...SURVEY_STAGE, 'PENDING_APPROVAL'];
/** Open claims older than this are flagged. */
const AGEING_DAYS = 7;
const PAGE_SIZE = 100;
const MAX_PAGES = 10;

interface Row extends ClaimListItem {
  age: number;
  /** The role the claim needs now (surveyor in the survey stage, otherwise reviewer). */
  stageRole: string;
  /** Nobody holds the role the claim needs now: it's waiting in the queue. */
  waiting: boolean;
}

type Focus = { kind: 'ALL' } | { kind: 'STAGE'; code: string } | { kind: 'PERSON'; id: string; name: string }
  | { kind: 'WAITING' } | { kind: 'AGEING' };

/**
 * Supervisor's view of one market: every open claim, where it is, who has it and for how long,
 * and how the work is spread across reviewers and surveyors. Reassign straight from the list.
 */
@Component({
  selector: 'app-load-board',
  imports: [FormsModule, RouterLink, StatusBadge],
  templateUrl: './load-board.html',
})
export class LoadBoardPage {
  private readonly api = inject(ApiService);
  protected readonly auth = inject(AuthService);

  protected readonly market = signal(this.auth.supervisedMarkets()[0] ?? '');
  protected readonly rows = signal<Row[] | null>(null);
  protected readonly truncated = signal(false);
  protected readonly reviewers = signal<StaffMember[]>([]);
  protected readonly surveyors = signal<StaffMember[]>([]);
  protected readonly reference = signal<Reference | null>(null);
  protected readonly focus = signal<Focus>({ kind: 'ALL' });
  protected readonly error = signal('');
  protected readonly notice = signal('');
  protected readonly loadedAt = signal<Date | null>(null);
  /** Built from the claims.events stream; loaded on its own so a failure doesn't hide the board. */
  protected readonly team = signal<TeamPerformance | null>(null);
  protected readonly teamError = signal('');
  /** Outstanding liability on open claims; loaded on its own like team performance. */
  protected readonly exposure = signal<Exposure | null>(null);
  protected readonly exposureError = signal('');

  /** Each open claim's estimate, by claim id, for the claims table. */
  protected readonly estimates = computed(() => {
    const map = new Map<string, Exposure['claims'][number]>();
    for (const c of this.exposure()?.claims ?? []) map.set(c.claimId, c);
    return map;
  });

  /** Exposure per open stage, in workflow order, with bar widths. */
  protected readonly exposureByStage = computed(() => {
    const e = this.exposure();
    if (!e) return [];
    const order = (code: string) => (WORKFLOW_ORDER.indexOf(code) + 1 || 99);
    const stages = (this.reference()?.subStatuses ?? [])
      .filter((s) => !s.terminal)
      .sort((a, b) => order(a.code) - order(b.code));
    const max = Math.max(1, ...Object.values(e.bySubStatus).map((b) => b.amount));
    return stages.map((s) => {
      const b = e.bySubStatus[s.code] ?? { count: 0, amount: 0 };
      return { code: s.code, name: s.name, count: b.count, amount: b.amount, width: (b.amount / max) * 100 };
    });
  });

  /** The row being reassigned, and the form for it. */
  protected readonly editing = signal<string>('');
  protected readonly busy = signal(false);
  protected r = { role: 'REVIEWER', assigneeId: '', reason: '' };

  protected readonly ageingDays = AGEING_DAYS;
  protected readonly label = label;
  protected readonly money = money;

  protected readonly stats = computed(() => {
    const rows = this.rows() ?? [];
    return {
      open: rows.length,
      waiting: rows.filter((r) => r.waiting).length,
      ageing: rows.filter((r) => r.age > AGEING_DAYS).length,
      pendingApproval: rows.filter((r) => r.subStatus === 'PENDING_APPROVAL').length,
      withClaimant: rows.filter((r) => r.status === 'ACTION_REQUIRED').length,
      oldest: rows.reduce((max, r) => Math.max(max, r.age), 0),
    };
  });

  /** Open claims per sub-status, in workflow order. */
  protected readonly pipeline = computed(() => {
    const rows = this.rows() ?? [];
    const order = (code: string) => (WORKFLOW_ORDER.indexOf(code) + 1 || 99);
    const stages = (this.reference()?.subStatuses ?? [])
      .filter((s) => !s.terminal)
      .sort((a, b) => order(a.code) - order(b.code));
    const max = Math.max(1, ...stages.map((s) => rows.filter((r) => r.subStatus === s.code).length));
    return stages.map((s) => {
      const count = rows.filter((r) => r.subStatus === s.code).length;
      const waiting = rows.filter((r) => r.subStatus === s.code && r.waiting).length;
      return { code: s.code, name: s.name, count, waiting, width: (count / max) * 100 };
    });
  });

  /** Per person: claims they hold in this market (from the list) and in total (from /api/staff). */
  protected readonly workload = computed(() => {
    const rows = this.rows() ?? [];
    const build = (people: StaffMember[], role: string) => {
      const max = Math.max(1, ...people.map((p) => p.activeClaims));
      return people
        .map((p) => {
          const held = rows.filter((r) => r.assignees?.some((a) => a.userId === p.id && a.role === role));
          return {
            ...p,
            role,
            here: held.length,
            ageing: held.filter((r) => r.age > AGEING_DAYS).length,
            width: (p.activeClaims / max) * 100,
          };
        })
        .sort((a, b) => b.activeClaims - a.activeClaims || a.fullName.localeCompare(b.fullName));
    };
    return { reviewers: build(this.reviewers(), 'REVIEWER'), surveyors: build(this.surveyors(), 'SURVEYOR') };
  });

  protected readonly visible = computed(() => {
    const rows = this.rows() ?? [];
    const f = this.focus();
    switch (f.kind) {
      case 'STAGE':
        return rows.filter((r) => r.subStatus === f.code);
      case 'PERSON':
        return rows.filter((r) => r.assignees?.some((a) => a.userId === f.id));
      case 'WAITING':
        return rows.filter((r) => r.waiting);
      case 'AGEING':
        return rows.filter((r) => r.age > AGEING_DAYS);
      default:
        return rows;
    }
  });

  protected readonly focusLabel = computed(() => {
    const f = this.focus();
    switch (f.kind) {
      case 'STAGE':
        return this.reference()?.subStatuses?.find((s) => s.code === f.code)?.name ?? label(f.code);
      case 'PERSON':
        return `Held by ${f.name}`;
      case 'WAITING':
        return 'Waiting to be picked up';
      case 'AGEING':
        return `Open more than ${AGEING_DAYS} days`;
      default:
        return 'All open claims';
    }
  });

  constructor() {
    this.api.reference().subscribe((r) => this.reference.set(r));
    this.load();
  }

  protected changeMarket(market: string): void {
    this.market.set(market);
    this.focus.set({ kind: 'ALL' });
    this.editing.set('');
    this.load();
  }

  protected load(): void {
    const market = this.market();
    this.error.set('');
    this.teamError.set('');
    this.exposureError.set('');
    this.api.exposure(market).subscribe({
      next: (e) => this.exposure.set(e),
      error: (e) => this.exposureError.set(errorMessage(e)),
    });
    this.api.teamPerformance(market).subscribe({
      next: (t) => this.team.set(t),
      error: (e) => this.teamError.set(errorMessage(e)),
    });
    // Every open claim in the market, oldest first, a page at a time.
    const claims$ = this.api.claims({ market, state: 'OPEN', sort: 'oldest', page: 0, size: PAGE_SIZE }).pipe(
      expand((p) =>
        p.page + 1 < p.totalPages && p.page + 1 < MAX_PAGES
          ? this.api.claims({ market, state: 'OPEN', sort: 'oldest', page: p.page + 1, size: PAGE_SIZE })
          : EMPTY,
      ),
      reduce(
        (acc, p) => ({ content: [...acc.content, ...p.content], total: p.totalElements }),
        { content: [] as ClaimListItem[], total: 0 },
      ),
    );
    forkJoin({
      claims: claims$,
      reviewers: this.api.staff(market, 'REVIEWER'),
      surveyors: this.api.staff(market, 'SURVEYOR'),
    })
      .pipe(map((r) => ({ ...r, rows: r.claims.content.map(toRow) })))
      .subscribe({
        next: (r) => {
          this.rows.set(r.rows);
          this.truncated.set(r.claims.total > r.rows.length);
          this.reviewers.set(r.reviewers);
          this.surveyors.set(r.surveyors);
          this.loadedAt.set(new Date());
        },
        error: (e) => this.error.set(errorMessage(e)),
      });
  }

  /** Whole units for totals: "SGD 42,300". */
  protected wholeMoney(amount: number, currency: string): string {
    return new Intl.NumberFormat('en-SG', {
      style: 'currency', currency, currencyDisplay: 'code', maximumFractionDigits: 0,
    }).format(amount);
  }

  protected bucket(buckets: Record<string, { count: number; amount: number }>, key: string) {
    return buckets[key] ?? { count: 0, amount: 0 };
  }

  /** Under an hour in minutes (the API rounds to 0.1 h, i.e. 6 min), then hours, then days. */
  protected duration(hours: number | null): string {
    if (hours === null) return '—';
    if (hours < 0.1) return 'under 6 min';
    if (hours < 1) return `${Math.round(hours * 60)} min`;
    return hours < 24 ? `${hours.toFixed(1)} h` : `${(hours / 24).toFixed(1)} d`;
  }

  protected setFocus(focus: Focus): void {
    const current = this.focus();
    const same = JSON.stringify(current) === JSON.stringify(focus);
    this.focus.set(same ? { kind: 'ALL' } : focus);
  }

  protected isFocus(focus: Focus): boolean {
    return JSON.stringify(this.focus()) === JSON.stringify(focus);
  }

  protected startReassign(row: Row): void {
    this.notice.set('');
    if (this.editing() === row.id) {
      this.editing.set('');
      return;
    }
    this.editing.set(row.id);
    this.r = { role: row.stageRole, assigneeId: '', reason: '' };
  }

  protected people(role: string): StaffMember[] {
    return role === 'SURVEYOR' ? this.surveyors() : this.reviewers();
  }

  protected holder(row: Row, role: string): string {
    return row.assignees?.find((a) => a.role === role)?.userId ?? '';
  }

  protected reassign(row: Row): void {
    this.busy.set(true);
    this.error.set('');
    const name = this.people(this.r.role).find((p) => p.id === this.r.assigneeId)?.fullName ?? '';
    this.api.reassign(row.id, this.r.role, this.r.assigneeId, this.r.reason).subscribe({
      next: () => {
        this.busy.set(false);
        this.editing.set('');
        this.notice.set(`${row.claimNumber}: ${label(this.r.role).toLowerCase()} is now ${name}.`);
        this.load();
      },
      error: (e) => {
        this.busy.set(false);
        this.error.set(`${row.claimNumber}: ${errorMessage(e)}`);
      },
    });
  }
}

function toRow(claim: ClaimListItem): Row {
  const stageRole = SURVEY_STAGE.includes(claim.subStatus ?? '') ? 'SURVEYOR' : 'REVIEWER';
  return {
    ...claim,
    age: daysSince(claim.submittedAt),
    stageRole,
    waiting: !(claim.assignees ?? []).some((a) => a.role === stageRole),
  };
}
