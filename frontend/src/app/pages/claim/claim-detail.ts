import { Component, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { forkJoin, Observable, of } from 'rxjs';
import { ApiService } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import {
  Assignment,
  ClaimAction,
  ClaimDetail,
  ClaimDocument,
  ClaimEvent,
  Note,
  Reference,
  StaffMember,
  Survey,
  TimelineEntry,
} from '../../core/models';
import { StatusBadge } from '../../shared/status-badge';
import { date, dateTime, errorMessage, label, money, withDates } from '../../shared/format';

type Panel = '' | 'RELEASE' | 'REASSIGN' | 'REQUEST_DOCUMENTS' | 'APPROVE' | 'REJECT' | 'SCHEDULE_SURVEY'
  | 'COMPLETE_SURVEY' | 'WITHDRAW' | 'MOVE';

/**
 * One claim. Claimants see their plain-words view; staff see the working view.
 * The buttons come from GET /actions, so only what the person may do now is offered;
 * the backend checks every action again.
 */
@Component({
  selector: 'app-claim-detail',
  imports: [FormsModule, RouterLink, StatusBadge],
  templateUrl: './claim-detail.html',
})
export class ClaimDetailPage {
  private readonly api = inject(ApiService);
  protected readonly auth = inject(AuthService);

  /** Route parameters, bound by the router. */
  readonly id = input.required<string>();
  readonly submitted = input<string>();

  protected readonly claim = signal<ClaimDetail | null>(null);
  protected readonly actions = signal<ClaimAction[]>([]);
  protected readonly documents = signal<ClaimDocument[]>([]);
  protected readonly timeline = signal<TimelineEntry[]>([]);
  protected readonly events = signal<ClaimEvent[]>([]);
  protected readonly assignments = signal<Assignment[]>([]);
  protected readonly surveys = signal<Survey[]>([]);
  protected readonly notes = signal<Note[]>([]);
  protected readonly reference = signal<Reference | null>(null);
  protected readonly staffList = signal<StaffMember[]>([]);
  protected readonly loadError = signal('');
  protected readonly actionError = signal('');
  protected readonly notice = signal('');
  protected readonly busy = signal(false);
  protected readonly panel = signal<Panel>('');
  protected readonly staffTab = signal<'TRAIL' | 'ASSIGNMENTS' | 'NOTES'>('TRAIL');
  /** Your approval limit in the claim's market, shown before you approve; undefined until loaded, null = no limit. */
  protected readonly myLimit = signal<number | null | undefined>(undefined);

  protected readonly has = (name: string) => this.actions().some((a) => a.action === name);
  protected readonly pickUpRoles = computed(() => this.actions().find((a) => a.action === 'PICK_UP')?.roles ?? []);
  /** Actions shown as buttons (adding notes and documents have their own sections). */
  protected readonly hasButtons = computed(() =>
    this.actions().some((a) => a.action !== 'ADD_NOTE' && a.action !== 'UPLOAD_DOCUMENT'),
  );
  protected readonly moves = computed(() => this.actions().filter((a) => a.action === 'MOVE'));
  protected readonly rejections = computed(() => this.actions().filter((a) => a.action === 'REJECT'));
  protected readonly myRoles = computed(() => {
    const me = this.auth.user()?.id;
    return (this.claim()?.assignees ?? []).filter((a) => a.userId === me).map((a) => a.role);
  });
  protected readonly openSurvey = computed(() => this.surveys().find((s) => !s.completedAt) ?? null);
  protected readonly assessed = computed(() => {
    const done = this.surveys().filter((s) => s.completedAt && s.assessedAmount != null);
    return done.length ? done[done.length - 1].assessedAmount! : null;
  });

  // Form fields for the action panels.
  protected f = {
    note: '',
    role: '',
    assigneeId: '',
    reason: '',
    message: '',
    amount: null as number | null,
    toSubStatus: '',
    scheduledAt: '',
    location: '',
    findings: '',
    reportDocumentId: '',
    documentType: '',
    noteBody: '',
  };
  protected file: File | null = null;

  protected readonly label = label;
  protected readonly money = money;
  protected readonly date = date;
  protected readonly dateTime = dateTime;
  protected readonly withDates = withDates;

  ngOnInit(): void {
    if (this.submitted()) this.notice.set('Your claim has been submitted. You can add photos and documents below.');
    this.api.reference().subscribe((r) => this.reference.set(r));
    this.reload();
  }

  protected reload(): void {
    const id = this.id();
    const staff = this.auth.isStaff();
    const none = <T>(): Observable<T[]> => of([]);
    forkJoin({
      claim: this.api.claim(id),
      actions: this.api.actions(id),
      documents: this.api.documents(id),
      timeline: staff ? none<TimelineEntry>() : this.api.timeline(id),
      events: staff ? this.api.events(id) : none<ClaimEvent>(),
      assignments: staff ? this.api.assignments(id) : none<Assignment>(),
      surveys: staff ? this.api.surveys(id) : none<Survey>(),
      notes: staff ? this.api.notes(id) : none<Note>(),
    }).subscribe({
      next: (r) => {
        this.claim.set(r.claim);
        this.actions.set(r.actions);
        this.documents.set(r.documents);
        this.timeline.set([...r.timeline].reverse());
        this.events.set([...r.events].reverse());
        this.assignments.set(r.assignments);
        this.surveys.set(r.surveys);
        this.notes.set([...r.notes].reverse());
        this.loadError.set('');
      },
      error: (e) => this.loadError.set(errorMessage(e)),
    });
  }

  protected open(panel: Panel, toSubStatus = ''): void {
    this.actionError.set('');
    if (panel === 'APPROVE' && this.myLimit() === undefined) this.loadMyLimit();
    this.panel.set(this.panel() === panel && this.f.toSubStatus === toSubStatus ? '' : panel);
    this.f.toSubStatus = toSubStatus;
    this.f.reason = '';
    if (panel === 'APPROVE') this.f.amount = this.assessed() ?? this.claim()?.claimedAmount ?? null;
    if (panel === 'COMPLETE_SURVEY') this.f.amount = this.claim()?.claimedAmount ?? null;
    if (panel === 'REASSIGN') {
      const roles = this.reassignRoles();
      this.f.role = roles[0] ?? 'REVIEWER';
      this.loadStaff();
    }
    if (panel === 'RELEASE') this.f.role = this.myRoles()[0] ?? '';
  }

  /** Roles a supervisor may reassign here: the stage's roles, plus any held now. */
  protected reassignRoles(): string[] {
    const held = (this.claim()?.assignees ?? []).map((a) => a.role);
    const roles = new Set(['REVIEWER', ...held]);
    const sub = this.claim()?.subStatus ?? '';
    if (sub.startsWith('SURVEY')) roles.add('SURVEYOR');
    return [...roles];
  }

  protected loadStaff(): void {
    const claim = this.claim();
    if (!claim) return;
    this.staffList.set([]);
    this.f.assigneeId = '';
    this.api.staff(claim.marketCode, this.f.role).subscribe({
      next: (list) => this.staffList.set(list),
      error: (e) => this.actionError.set(errorMessage(e)),
    });
  }

  protected holder(role: string): string {
    return this.claim()?.assignees?.find((a) => a.role === role)?.userId ?? '';
  }

  /** Runs an action; on success the panel closes and the page reloads. Errors are shown and the page reloads too. */
  protected run(request: Observable<unknown>, done = 'Done.'): void {
    this.busy.set(true);
    this.actionError.set('');
    this.notice.set('');
    request.subscribe({
      next: () => {
        this.busy.set(false);
        this.panel.set('');
        this.notice.set(done);
        this.reload();
      },
      error: (e) => {
        this.busy.set(false);
        this.actionError.set(errorMessage(e));
        this.reload();
      },
    });
  }

  protected pickUp(role: string): void {
    this.run(this.api.pickUp(this.id(), role), `You're now working on this claim as ${label(role).toLowerCase()}.`);
  }

  protected release(): void {
    this.run(this.api.release(this.id(), this.f.role || undefined, this.f.note), 'Released back to the queue.');
  }

  protected reassign(): void {
    const name = this.staffList().find((s) => s.id === this.f.assigneeId)?.fullName ?? '';
    this.run(this.api.reassign(this.id(), this.f.role, this.f.assigneeId, this.f.reason), `Assigned to ${name}.`);
  }

  protected move(): void {
    this.run(this.api.transition(this.id(), this.f.toSubStatus, this.f.reason), `Moved to ${label(this.f.toSubStatus)}.`);
  }

  protected quickMove(action: ClaimAction): void {
    if (action.requiresReason) {
      this.open('MOVE', action.toSubStatus);
    } else {
      this.f.toSubStatus = action.toSubStatus!;
      this.f.reason = '';
      this.move();
    }
  }

  protected requestDocuments(): void {
    this.run(this.api.requestDocuments(this.id(), this.f.message), 'Documents requested; the claimant has been emailed.');
  }

  /** Above your limit: the backend refuses it, so say so before submitting. */
  protected overLimit(): boolean {
    const limit = this.myLimit();
    return limit != null && this.f.amount != null && this.f.amount > limit;
  }

  private loadMyLimit(): void {
    const market = this.claim()?.marketCode;
    this.api.approvalLimits().subscribe({
      next: (r) => this.myLimit.set(r.mine.find((m) => m.marketCode === market)?.maxAmount ?? null),
      error: () => this.myLimit.set(undefined),
    });
  }

  protected approve(): void {
    this.run(this.api.approve(this.id(), this.f.amount!, this.f.note), 'Claim approved and settled.');
  }

  protected withdraw(): void {
    this.run(this.api.withdraw(this.id(), this.f.reason), 'Your claim has been withdrawn.');
  }

  protected scheduleSurvey(): void {
    this.run(this.api.scheduleSurvey(this.id(), new Date(this.f.scheduledAt).toISOString(), this.f.location), 'Survey visit scheduled.');
  }

  protected completeSurvey(): void {
    const survey = this.openSurvey();
    if (!survey) return;
    this.run(
      this.api.completeSurvey(this.id(), survey.id, {
        findings: this.f.findings,
        assessedAmount: this.f.amount!,
        reportDocumentId: this.f.reportDocumentId || undefined,
      }),
      'Survey findings recorded.',
    );
  }

  protected chooseFile(event: Event): void {
    this.file = (event.target as HTMLInputElement).files?.[0] ?? null;
  }

  protected upload(form: HTMLFormElement): void {
    if (!this.file || !this.f.documentType) return;
    this.run(this.api.upload(this.id(), this.f.documentType, this.file), `${this.file.name} uploaded.`);
    this.file = null;
    form.reset();
    this.f.documentType = '';
  }

  protected download(doc: ClaimDocument): void {
    this.api.documentContent(this.id(), doc.id).subscribe({
      next: (blob) => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = doc.fileName;
        a.click();
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
      },
      error: (e) => this.actionError.set(errorMessage(e)),
    });
  }

  protected addNote(): void {
    this.run(this.api.addNote(this.id(), this.f.noteBody), 'Note added.');
    this.f.noteBody = '';
  }

  protected size(bytes: number): string {
    return bytes < 1024 * 1024 ? `${Math.max(1, Math.round(bytes / 1024))} KB` : `${(bytes / 1024 / 1024).toFixed(1)} MB`;
  }

  protected subName(code?: string): string {
    if (!code) return '';
    return this.reference()?.subStatuses?.find((s) => s.code === code)?.name ?? label(code);
  }

  /** One line for an event in the staff trail. */
  protected describe(e: ClaimEvent): string {
    switch (e.type) {
      case 'STATUS_CHANGED':
        return `${this.subName(e.fromSubStatus)} → ${this.subName(e.toSubStatus)}`;
      case 'PICKED_UP':
      case 'ASSIGNED':
        return `${e.toAssignee?.fullName ?? ''} ${detail(e, 'role')}`;
      case 'REASSIGNED':
        return `${e.fromAssignee?.fullName ?? ''} → ${e.toAssignee?.fullName ?? ''} ${detail(e, 'role')}`;
      case 'RELEASED':
        return `${e.fromAssignee?.fullName ?? ''} ${detail(e, 'role')}`;
      case 'CLAIM_APPROVED':
      case 'APPROVAL_REFUSED_OVER_LIMIT':
        return Object.entries(e.details ?? {}).map(([k, v]) => `${label(k)}: ${v}`).join(' · ');
      case 'DOCUMENT_UPLOADED':
        return `${e.details?.['fileName'] ?? ''} (${label(String(e.details?.['documentType'] ?? ''))})`;
      case 'NOTIFICATION_SENT':
        return `${label(String(e.details?.['eventCode'] ?? ''))} email`;
      case 'SURVEY_SCHEDULED':
        return `${dateTime(String(e.details?.['scheduledAt'] ?? ''))} at ${e.details?.['location'] ?? ''}`;
      case 'SURVEY_COMPLETED':
        return `Assessed ${e.details?.['assessedAmount'] ?? ''}`;
      default:
        return e.details?.['message'] ? String(e.details['message']) : '';
    }
  }
}

function detail(e: ClaimEvent, key: string): string {
  const value = e.details?.[key];
  return value ? `(${label(String(value)).toLowerCase()})` : '';
}
