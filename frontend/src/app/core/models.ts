// Types matching the backend's API responses (backend/.../dto/response).

export interface Me {
  id: string;
  email: string;
  fullName: string;
  userType: 'CLAIMANT' | 'STAFF';
  homeMarket: string;
  roles: string[];
  tokenExpiresAt: string;
}

export interface LoginResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  expiresAt: string;
  user: Me;
}

export interface Code {
  code: string;
  name: string;
}

export interface Reference {
  markets: { code: string; name: string; currencyCode: string }[];
  claimTypes: { code: string; lossCauses: Code[] }[];
  statuses: Code[];
  subStatuses?: { code: string; name: string; statusCode: string; terminal: boolean }[];
  rejectionReasons?: Code[];
  documentTypes: string[];
  staffRoles?: string[];
}

export interface Policy {
  id: string;
  policyNumber: string;
  claimType: 'MOTOR' | 'PROPERTY';
  marketCode: string;
  status: string;
  startDate: string;
  endDate: string;
  sumInsured: number;
  deductible: number;
  currencyCode: string;
  vehicle?: { registrationNo: string; make: string; model: string; year: number };
  property?: {
    propertyType: string;
    addressLine1: string;
    addressLine2?: string;
    city: string;
    stateProvince?: string;
    postalCode: string;
    ownership: string;
  };
}

export interface Assignee {
  role: string;
  userId: string;
  fullName: string;
  since: string;
}

export interface ClaimListItem {
  id: string;
  claimNumber: string;
  claimType: string;
  marketCode: string;
  status: string;
  subStatus?: string;
  lossCause: string;
  claimedAmount?: number;
  approvedAmount?: number;
  currencyCode: string;
  incidentAt: string;
  submittedAt: string;
  closedAt?: string;
  assignees?: Assignee[];
}

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface PersonRef {
  id: string;
  fullName: string;
}

export interface ClaimDetail {
  id: string;
  claimNumber: string;
  claimType: string;
  marketCode: string;
  status: string;
  statusName: string;
  subStatus?: string;
  subStatusName?: string;
  lossCause: string;
  lossCauseName: string;
  incidentAt: string;
  incidentLocation: string;
  description: string;
  claimedAmount?: number;
  approvedAmount?: number;
  approvedAt?: string;
  approvedBy?: PersonRef;
  currencyCode: string;
  submittedAt: string;
  closedAt?: string;
  statusReason?: string;
  documentRequest?: string;
  policy: Policy;
  motor?: {
    driverName: string;
    driverLicenseNo?: string;
    driverIsPolicyholder: boolean;
    thirdPartyInvolved: boolean;
    thirdPartyDetails?: string;
    policeReportNo?: string;
    preferredWorkshop?: string;
  };
  property?: { damagedItems: string; habitable?: boolean; emergencyRepairsDone: boolean };
  claimant?: { id: string; fullName: string; email: string; phone?: string };
  assignees?: Assignee[];
  version: number;
}

export interface TimelineEntry {
  type: string;
  at: string;
  title: string;
  message?: string;
}

export interface ClaimEvent {
  id: string;
  type: string;
  at: string;
  actor?: PersonRef;
  actorType?: string;
  fromSubStatus?: string;
  toSubStatus?: string;
  fromAssignee?: PersonRef;
  toAssignee?: PersonRef;
  reason?: string;
  details?: Record<string, unknown>;
  visibleToClaimant: boolean;
}

export interface Assignment {
  id: string;
  role: string;
  assignee: PersonRef;
  assignmentType: string;
  startedAt: string;
  assignedBy?: PersonRef;
  endedAt?: string;
  endReason?: string;
  endedBy?: PersonRef;
  note?: string;
}

export interface ClaimDocument {
  id: string;
  documentType: string;
  fileName: string;
  contentType: string;
  sizeBytes: number;
  checksumSha256?: string;
  uploadedAt: string;
  uploadedBy?: PersonRef;
}

export interface Survey {
  id: string;
  surveyor?: PersonRef;
  scheduledAt: string;
  location: string;
  completedAt?: string;
  findings?: string;
  assessedAmount?: number;
  reportDocumentId?: string;
}

export interface Note {
  id: string;
  body: string;
  author: PersonRef;
  createdAt: string;
}

export type ActionName =
  | 'PICK_UP'
  | 'RELEASE'
  | 'REASSIGN'
  | 'MOVE'
  | 'REQUEST_DOCUMENTS'
  | 'APPROVE'
  | 'SCHEDULE_SURVEY'
  | 'COMPLETE_SURVEY'
  | 'REJECT'
  | 'WITHDRAW'
  | 'UPLOAD_DOCUMENT'
  | 'ADD_NOTE';

export interface ClaimAction {
  action: ActionName;
  toSubStatus?: string;
  requiresReason?: boolean;
  roles?: string[];
}

export interface Dashboard {
  claimsByStatus: Record<string, number>;
  assignedToMe?: number;
  waitingInQueue?: number;
  markets?: string[];
}

export interface StaffMember {
  id: string;
  fullName: string;
  email: string;
  employeeCode: string;
  activeClaims: number;
}

export interface ExposureBucket {
  count: number;
  amount: number;
}

/** Outstanding liability on a market's open claims, in its currency. */
export interface Exposure {
  market: string;
  currencyCode: string;
  total: number;
  openClaims: number;
  /** Open claims with neither an assessed nor a claimed amount. */
  notEstimated: number;
  bySubStatus: Record<string, ExposureBucket>;
  byBasis: Record<string, ExposureBucket>;
  byClaimType: Record<string, ExposureBucket>;
  claims: { claimId: string; claimNumber: string; estimate: number | null; basis: 'ASSESSED' | 'CLAIMED' | 'NONE' }[];
}

/** One person's work in a market, from the claims.events read model. */
export interface TeamMember {
  staffId: string;
  fullName: string | null;
  claimsTaken: number;
  approved: number;
  rejected: number;
  handedOff: number;
  /** Approvals tried above their limit, so a supervisor had to approve. */
  refusedOverLimit: number;
  /** From first taking a claim to deciding it; null if they decided none. */
  avgHoursToDecide: number | null;
}

export interface TeamPerformance {
  market: string;
  days: number;
  /** Claim events not yet published, so the figures may lag by this many. */
  eventsBehind: number;
  members: TeamMember[];
}

/** One approving role's limit in a market, in its currency; maxAmount null means no limit. */
export interface ApprovalLimit {
  roleCode: string;
  roleName: string;
  marketCode: string;
  currencyCode: string;
  maxAmount: number | null;
  /** Whether you may change it: a supervisor in the market, for a role ranked below theirs. */
  editable: boolean;
  updatedAt: string;
  updatedBy: PersonRef | null;
}

export interface ApprovalLimitChange {
  roleCode: string;
  marketCode: string;
  currencyCode: string;
  oldMaxAmount: number | null;
  newMaxAmount: number;
  reason: string;
  changedAt: string;
  changedBy: PersonRef | null;
}

/** Approval limits in the markets where you work (GET /api/approval-limits). */
export interface ApprovalLimits {
  limits: ApprovalLimit[];
  /** Your own limit in each market where you approve; maxAmount null means no limit. */
  mine: { marketCode: string; currencyCode: string; maxAmount: number | null }[];
  /** Latest changes, newest first. */
  changes: ApprovalLimitChange[];
}

/** RFC 9457 problem response from the backend. */
export interface Problem {
  title?: string;
  detail?: string;
  status?: number;
  code?: string;
  errors?: Record<string, string>;
}
