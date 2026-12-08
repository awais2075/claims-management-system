import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ApiService } from '../../core/api.service';
import { Policy, Reference } from '../../core/models';
import { date, errorMessage, label, money } from '../../shared/format';

/** The claim form: pick a policy, say what happened, then the motor or property details. */
@Component({
  selector: 'app-new-claim',
  imports: [FormsModule, RouterLink],
  templateUrl: './new-claim.html',
})
export class NewClaimPage {
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);

  protected readonly policies = signal<Policy[] | null>(null);
  protected readonly reference = signal<Reference | null>(null);
  protected readonly policyId = signal('');
  protected readonly policy = computed(() => this.policies()?.find((p) => p.id === this.policyId()) ?? null);
  protected readonly lossCauses = computed(
    () => this.reference()?.claimTypes.find((t) => t.code === this.policy()?.claimType)?.lossCauses ?? [],
  );
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly maxIncident = toLocalInput(new Date());
  protected readonly label = label;
  protected readonly money = money;
  protected readonly date = date;

  protected form = {
    lossCause: '',
    incidentAt: '',
    incidentLocation: '',
    description: '',
    claimedAmount: null as number | null,
  };
  protected motor = {
    driverName: '',
    driverLicenseNo: '',
    driverIsPolicyholder: true,
    thirdPartyInvolved: false,
    thirdPartyDetails: '',
    policeReportNo: '',
    preferredWorkshop: '',
  };
  protected property = { damagedItems: '', habitable: true, emergencyRepairsDone: false };

  constructor() {
    this.api.reference().subscribe((r) => this.reference.set(r));
    this.api.policies().subscribe({
      next: (list) => {
        this.policies.set(list);
        const active = list.filter((p) => p.status === 'ACTIVE');
        if (active.length === 1) this.choosePolicy(active[0].id);
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected choosePolicy(id: string): void {
    this.policyId.set(id);
    this.form.lossCause = '';
  }

  protected async submit(): Promise<void> {
    const policy = this.policy();
    if (!policy) return;
    this.busy.set(true);
    this.error.set('');
    const body = {
      policyId: policy.id,
      lossCause: this.form.lossCause,
      incidentAt: new Date(this.form.incidentAt).toISOString(),
      incidentLocation: this.form.incidentLocation.trim(),
      description: this.form.description.trim(),
      claimedAmount: this.form.claimedAmount || undefined,
      motor: policy.claimType === 'MOTOR' ? blanksRemoved(this.motor) : undefined,
      property: policy.claimType === 'PROPERTY' ? this.property : undefined,
    };
    this.api.createClaim(body).subscribe({
      next: (claim) => void this.router.navigate(['/claims', claim.id], { queryParams: { submitted: 1 } }),
      error: (e) => {
        this.error.set(errorMessage(e));
        this.busy.set(false);
      },
    });
  }
}

function toLocalInput(d: Date): string {
  const local = new Date(d.getTime() - d.getTimezoneOffset() * 60_000);
  return local.toISOString().slice(0, 16);
}

function blanksRemoved<T extends object>(value: T): Partial<T> {
  return Object.fromEntries(Object.entries(value).filter(([, v]) => v !== '')) as Partial<T>;
}
