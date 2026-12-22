export type ControllablePhase = 'PROBLEM' | 'IDEATE_BUILD' | 'PITCH'

export type SubmissionStatus = 'PENDING_REVIEW' | 'APPROVED' | 'REJECTED'

export type PhaseState = { unlocked: boolean }

export type SubmissionState = {
  versionNumber: number
  status: SubmissionStatus
  rejectionNote: string | null
  resubmissionAllowed: boolean | null
  submittedAt: string
} | null

export type TeamSummary = { id: string; name: string }

export type ParticipantMeResponse = {
  team: TeamSummary
  phases: Record<ControllablePhase, PhaseState>
  submissions: Record<ControllablePhase, SubmissionState>
}

export type GenericLink = { label: string | null; url: string }

export type LinkType = 'BMC_CANVA' | 'IMPLEMENTATION' | 'GRAPHIC_CHARTER' | 'MARKETING_PLAN' | 'INSTAGRAM'

export type SubmissionLinkSummary = {
  linkType: LinkType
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

export type SubmissionResponse = {
  id: string
  phaseCode: ControllablePhase
  versionNumber: number
  status: SubmissionStatus
  submittedAt: string
  texts: Record<string, string>
  links: SubmissionLinkSummary[]
  genericLinks: GenericLink[]
  review: SubmissionReviewSummary | null
}

export type LinksPayload = {
  BMC_CANVA: string
  IMPLEMENTATION: { kind: 'GITHUB' | 'VIDEO'; url: string }
  GRAPHIC_CHARTER: string
  MARKETING_PLAN: string
  INSTAGRAM: string
}

export type SubmissionPayload = {
  texts: Record<string, string>
  links?: LinksPayload
  genericLinks?: GenericLink[]
}
