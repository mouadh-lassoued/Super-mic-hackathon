export type ControllablePhase = 'PROBLEM' | 'IDEATE_BUILD' | 'PITCH'

export type SubmissionStatus = 'PENDING_REVIEW' | 'APPROVED' | 'REJECTED'

export type AdminIdentity = {
  id: string
  email: string
  displayName: string | null
}

export type PageResponse<T> = {
  items: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export type TeamSummary = {
  id: string
  name: string
  memberCount: number
  phases: Record<ControllablePhase, boolean>
  activeParticipantSessionCount: number
  createdAt: string
  updatedAt: string
}

export type TeamMember = {
  id: string
  fullName: string
  email: string
  university: string | null
  createdAt: string
  updatedAt: string
}

export type PhaseAccess = {
  phaseCode: ControllablePhase
  unlocked: boolean
  unlockedAt: string | null
  updatedByAdminId: string | null
  updatedAt: string
}

export type TeamDetail = {
  id: string
  name: string
  memberCount: number
  members: TeamMember[]
  phases: PhaseAccess[]
  activeParticipantSessionCount: number
  createdAt: string
  updatedAt: string
}

export type PhaseMeta = {
  code: string
  label: string
  maxScore: number | null
  controllable: boolean
  sortOrder: number
}

export type ParticipantSessionInfo = {
  id: string
  createdAt: string
  lastSeenAt: string
  expiresAt: string | null
  revokedAt: string | null
  active: boolean
}

export type SubmissionFileSummary = {
  id: string
  fileRole: 'PROBLEM_PDF' | 'IDEATION_PDF' | 'PITCH_DECK'
  originalFilename: string
  mimeType: string
  sizeBytes: number
  sha256: string
  uploadedAt: string
}

export type SubmissionLinkSummary = {
  linkType: 'BMC_CANVA' | 'IMPLEMENTATION' | 'GRAPHIC_CHARTER' | 'MARKETING_PLAN' | 'INSTAGRAM'
  implementationKind: 'GITHUB' | 'VIDEO' | null
  url: string
}

export type SubmissionReviewSummary = {
  decision: 'APPROVED' | 'REJECTED'
  rejectionNote: string | null
  resubmissionAllowed: boolean
  reviewedByAdminId: string
  reviewedAt: string
}

export type SubmissionSummary = {
  id: string
  teamId: string
  teamName: string | null
  phaseCode: ControllablePhase
  versionNumber: number
  status: SubmissionStatus
  submittedAt: string
  resubmissionAllowed: boolean | null
  reviewedAt: string | null
}

export type SubmissionVersionSummary = {
  id: string
  versionNumber: number
  status: SubmissionStatus
  submittedAt: string
  review: SubmissionReviewSummary | null
}

export type SubmissionDetail = {
  id: string
  team: { id: string; name: string }
  phaseCode: ControllablePhase
  versionNumber: number
  status: SubmissionStatus
  submittedAt: string
  files: SubmissionFileSummary[]
  links: SubmissionLinkSummary[]
  review: SubmissionReviewSummary | null
  versions: SubmissionVersionSummary[]
}

export type PhaseScore = {
  phaseCode: ControllablePhase
  scored: boolean
  score: number | null
  maxScore: number
  enteredByAdminId: string | null
  updatedByAdminId: string | null
  createdAt: string | null
  updatedAt: string | null
}

export type TeamScores = {
  teamId: string
  teamName: string
  phases: Record<ControllablePhase, PhaseScore>
  total: { score: number | null; maxScore: number; complete: boolean }
}

export type Dashboard = {
  teams: { totalTeams: number; totalMembers: number }
  phaseAccessUnlocked: Record<ControllablePhase, number>
  submissions: {
    pendingReview: number
    approved: number
    rejected: number
    resubmissionAllowed: number
  }
  scores: { fullyScoredTeams: number; averageTotal: number | null }
  sessions: { activeParticipantSessions: number }
}

export type AuditLogEntry = {
  id: number
  actorAdminId: string | null
  action: string
  entityType: string
  entityId: string
  oldValue: Record<string, unknown> | null
  newValue: Record<string, unknown> | null
  metadata: Record<string, unknown> | null
  createdAt: string
}
