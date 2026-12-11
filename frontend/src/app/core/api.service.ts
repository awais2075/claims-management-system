import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, shareReplay } from 'rxjs';
import {
  ApprovalLimit,
  ApprovalLimits,
  Assignment,
  ClaimAction,
  ClaimDetail,
  ClaimDocument,
  ClaimEvent,
  ClaimListItem,
  Dashboard,
  Note,
  Page,
  Policy,
  Reference,
  StaffMember,
  Survey,
  Exposure,
  TeamPerformance,
  TimelineEntry,
} from './models';

export interface ClaimQuery {
  status?: string;
  subStatus?: string;
  market?: string;
  claimType?: string;
  assignment?: 'MINE' | 'UNASSIGNED' | '';
  state?: 'OPEN' | 'CLOSED' | '';
  q?: string;
  sort?: 'newest' | 'oldest';
  page?: number;
  size?: number;
}

/** One method per backend endpoint (see README "All endpoints"). */
@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);
  private reference$?: Observable<Reference>;

  /** Markets, claim types, statuses: loaded once per sign-in. */
  reference(): Observable<Reference> {
    this.reference$ ??= this.http.get<Reference>('/api/reference').pipe(shareReplay(1));
    return this.reference$;
  }

  forgetReference(): void {
    this.reference$ = undefined;
  }

  dashboard(): Observable<Dashboard> {
    return this.http.get<Dashboard>('/api/dashboard');
  }

  policies(): Observable<Policy[]> {
    return this.http.get<Policy[]>('/api/policies');
  }

  claims(query: ClaimQuery): Observable<Page<ClaimListItem>> {
    let params = new HttpParams();
    for (const [key, value] of Object.entries(query)) {
      if (value !== undefined && value !== null && value !== '') params = params.set(key, String(value));
    }
    return this.http.get<Page<ClaimListItem>>('/api/claims', { params });
  }

  createClaim(body: unknown): Observable<{ id: string; claimNumber: string }> {
    return this.http.post<{ id: string; claimNumber: string }>('/api/claims', body);
  }

  claim(id: string): Observable<ClaimDetail> {
    return this.http.get<ClaimDetail>(`/api/claims/${id}`);
  }

  timeline(id: string): Observable<TimelineEntry[]> {
    return this.http.get<TimelineEntry[]>(`/api/claims/${id}/timeline`);
  }

  events(id: string): Observable<ClaimEvent[]> {
    return this.http.get<ClaimEvent[]>(`/api/claims/${id}/events`);
  }

  assignments(id: string): Observable<Assignment[]> {
    return this.http.get<Assignment[]>(`/api/claims/${id}/assignments`);
  }

  actions(id: string): Observable<ClaimAction[]> {
    return this.http.get<ClaimAction[]>(`/api/claims/${id}/actions`);
  }

  pickUp(id: string, role?: string): Observable<ClaimDetail> {
    return this.http.post<ClaimDetail>(`/api/claims/${id}/pick-up`, role ? { role } : {});
  }

  release(id: string, role: string | undefined, note: string): Observable<ClaimDetail> {
    return this.http.post<ClaimDetail>(`/api/claims/${id}/release`, { role, note: note || undefined });
  }

  reassign(id: string, role: string, assigneeId: string, reason: string): Observable<ClaimDetail> {
    return this.http.post<ClaimDetail>(`/api/claims/${id}/reassignment`, { role, assigneeId, reason });
  }

  transition(id: string, toSubStatus: string, reason?: string): Observable<ClaimDetail> {
    return this.http.post<ClaimDetail>(`/api/claims/${id}/transitions`, { toSubStatus, reason: reason || undefined });
  }

  requestDocuments(id: string, message: string): Observable<ClaimDetail> {
    return this.http.post<ClaimDetail>(`/api/claims/${id}/document-requests`, { message });
  }

  approve(id: string, approvedAmount: number, note: string): Observable<ClaimDetail> {
    return this.http.post<ClaimDetail>(`/api/claims/${id}/approval`, { approvedAmount, note: note || undefined });
  }

  withdraw(id: string, reason: string): Observable<ClaimDetail> {
    return this.http.post<ClaimDetail>(`/api/claims/${id}/withdrawal`, { reason });
  }

  documents(id: string): Observable<ClaimDocument[]> {
    return this.http.get<ClaimDocument[]>(`/api/claims/${id}/documents`);
  }

  upload(id: string, documentType: string, file: File): Observable<ClaimDocument> {
    const form = new FormData();
    form.append('documentType', documentType);
    form.append('file', file);
    return this.http.post<ClaimDocument>(`/api/claims/${id}/documents`, form);
  }

  /** The file itself; the token has to go in a header, so it's fetched rather than linked. */
  documentContent(id: string, documentId: string): Observable<Blob> {
    return this.http.get(`/api/claims/${id}/documents/${documentId}/content`, { responseType: 'blob' });
  }

  surveys(id: string): Observable<Survey[]> {
    return this.http.get<Survey[]>(`/api/claims/${id}/surveys`);
  }

  scheduleSurvey(id: string, scheduledAt: string, location: string): Observable<Survey> {
    return this.http.post<Survey>(`/api/claims/${id}/surveys`, { scheduledAt, location });
  }

  completeSurvey(id: string, surveyId: string, body: { findings: string; assessedAmount: number; reportDocumentId?: string }) {
    return this.http.post<Survey>(`/api/claims/${id}/surveys/${surveyId}/completion`, body);
  }

  notes(id: string): Observable<Note[]> {
    return this.http.get<Note[]>(`/api/claims/${id}/notes`);
  }

  addNote(id: string, body: string): Observable<Note> {
    return this.http.post<Note>(`/api/claims/${id}/notes`, { body });
  }

  staff(market: string, role: string): Observable<StaffMember[]> {
    return this.http.get<StaffMember[]>('/api/staff', { params: { market, role } });
  }

  exposure(market: string): Observable<Exposure> {
    return this.http.get<Exposure>('/api/reports/exposure', { params: { market } });
  }

  teamPerformance(market: string, days = 30): Observable<TeamPerformance> {
    return this.http.get<TeamPerformance>('/api/reports/team-performance', { params: { market, days } });
  }

  approvalLimits(): Observable<ApprovalLimits> {
    return this.http.get<ApprovalLimits>('/api/approval-limits');
  }

  setApprovalLimit(market: string, role: string, maxAmount: number, reason: string): Observable<ApprovalLimit> {
    return this.http.put<ApprovalLimit>(`/api/approval-limits/${market}/${role}`, { maxAmount, reason });
  }
}
