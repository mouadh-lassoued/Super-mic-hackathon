import { appConfig } from '../config/env'
import { parseError, request } from './client'
import type {
  AdminIdentity,
  AuditLogEntry,
  ControllablePhase,
  Dashboard,
  PageResponse,
  ParticipantSessionInfo,
  PhaseAccess,
  PhaseMeta,
  SubmissionDetail,
  SubmissionStatus,
  SubmissionSummary,
  TeamDetail,
  TeamMember,
  TeamScores,
  TeamSummary,
} from './types'

export type MemberPayload = { fullName: string; email: string; university?: string | null }

export type BulkUnlockPayload = {
  teamIds?: string[]
  allTeams?: boolean
  expectedAffectedCount: number
}

export type BulkUnlockResult = {
  phaseCode: ControllablePhase
  allTeams: boolean
  affectedCount: number
  affectedTeamIds: string[]
}

export type ReviewPayload = {
  decision: 'APPROVED' | 'REJECTED'
  rejectionNote?: string | null
  resubmissionAllowed?: boolean
}

export type SubmissionFilters = {
  phase?: ControllablePhase | ''
  status?: SubmissionStatus | ''
  teamId?: string
  resubmissionAllowed?: boolean | ''
}

export type AuditFilters = {
  action?: string
  entityType?: string
  entityId?: string
  actorAdminId?: string
}

function query(params: Record<string, string | number | boolean | undefined | null>): string {
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') search.set(key, String(value))
  }
  const encoded = search.toString()
  return encoded ? `?${encoded}` : ''
}

export const adminApi = {
  login(email: string, password: string): Promise<AdminIdentity> {
    return request<AdminIdentity>('/api/v1/admin/auth/login', {
      method: 'POST',
      body: { email, password },
      csrf: false,
    })
  },

  logout(): Promise<void> {
    return request<void>('/api/v1/admin/auth/logout', { method: 'POST' })
  },

  me(): Promise<AdminIdentity> {
    return request<AdminIdentity>('/api/v1/admin/auth/me')
  },

  teams(q: string, page: number, size: number): Promise<PageResponse<TeamSummary>> {
    return request(`/api/v1/admin/teams${query({ q, page, size })}`)
  },

  team(teamId: string): Promise<TeamDetail> {
    return request(`/api/v1/admin/teams/${teamId}`)
  },

  renameTeam(teamId: string, name: string): Promise<TeamDetail> {
    return request(`/api/v1/admin/teams/${teamId}`, { method: 'PATCH', body: { name } })
  },

  deleteTeam(teamId: string): Promise<void> {
    return request(`/api/v1/admin/teams/${teamId}`, { method: 'DELETE' })
  },

  resendCode(teamId: string): Promise<{
    teamId: string
    codeGeneration: number
    regenerated: boolean
    queuedDeliveryCount: number
  }> {
    return request(`/api/v1/admin/teams/${teamId}/code/resend`, { method: 'POST' })
  },

  addMember(teamId: string, payload: MemberPayload): Promise<TeamMember> {
    return request(`/api/v1/admin/teams/${teamId}/members`, { method: 'POST', body: payload })
  },

  updateMember(teamId: string, memberId: string, payload: MemberPayload): Promise<TeamMember> {
    return request(`/api/v1/admin/teams/${teamId}/members/${memberId}`, { method: 'PATCH', body: payload })
  },

  removeMember(teamId: string, memberId: string): Promise<void> {
    return request(`/api/v1/admin/teams/${teamId}/members/${memberId}`, { method: 'DELETE' })
  },

  phases(): Promise<PhaseMeta[]> {
    return request('/api/v1/admin/phases')
  },

  setPhaseAccess(teamId: string, phase: ControllablePhase, unlocked: boolean): Promise<PhaseAccess> {
    return request(`/api/v1/admin/teams/${teamId}/phases/${phase}/access`, {
      method: 'PUT',
      body: { unlocked },
    })
  },

  bulkUnlock(phase: ControllablePhase, payload: BulkUnlockPayload): Promise<BulkUnlockResult> {
    return request(`/api/v1/admin/phases/${phase}/access/bulk-unlock`, { method: 'POST', body: payload })
  },

  sessions(teamId: string): Promise<ParticipantSessionInfo[]> {
    return request(`/api/v1/admin/teams/${teamId}/sessions`)
  },

  revokeSession(teamId: string, sessionId: string): Promise<ParticipantSessionInfo> {
    return request(`/api/v1/admin/teams/${teamId}/sessions/${sessionId}`, { method: 'DELETE' })
  },

  submissions(filters: SubmissionFilters, page: number, size: number): Promise<PageResponse<SubmissionSummary>> {
    return request(`/api/v1/admin/submissions${query({ ...filters, page, size })}`)
  },

  submission(submissionId: string): Promise<SubmissionDetail> {
    return request(`/api/v1/admin/submissions/${submissionId}`)
  },

  downloadUrl(submissionId: string, fileId: string): Promise<{ url: string; expiresAt: string }> {
    return request(`/api/v1/admin/submissions/${submissionId}/files/${fileId}/download-url`)
  },

  review(submissionId: string, payload: ReviewPayload): Promise<unknown> {
    return request(`/api/v1/admin/submissions/${submissionId}/reviews`, { method: 'POST', body: payload })
  },

  teamScores(teamId: string): Promise<TeamScores> {
    return request(`/api/v1/admin/teams/${teamId}/scores`)
  },

  setScore(teamId: string, phase: ControllablePhase, score: number): Promise<TeamScores> {
    return request(`/api/v1/admin/teams/${teamId}/phases/${phase}/score`, { method: 'PUT', body: { score } })
  },

  scores(page: number, size: number): Promise<PageResponse<TeamScores>> {
    return request(`/api/v1/admin/scores${query({ page, size })}`)
  },

  auditLogs(filters: AuditFilters, page: number, size: number): Promise<PageResponse<AuditLogEntry>> {
    return request(`/api/v1/admin/audit-logs${query({ ...filters, page, size })}`)
  },
}

export type DashboardResult =
  | { notModified: true }
  | { notModified: false; data: Dashboard; etag: string | null }

export async function fetchDashboard(etag: string | null): Promise<DashboardResult> {
  const headers: Record<string, string> = {}
  if (etag) headers['If-None-Match'] = etag
  const response = await fetch(`${appConfig.apiBaseUrl}/api/v1/admin/dashboard`, {
    credentials: 'include',
    headers,
  })
  if (response.status === 304) return { notModified: true }
  if (!response.ok) throw await parseError(response)
  return { notModified: false, data: (await response.json()) as Dashboard, etag: response.headers.get('ETag') }
}
