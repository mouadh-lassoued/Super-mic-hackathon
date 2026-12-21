// Integration seam for the 3D-world team: import the API client, session hook, and
// types from this module instead of reaching into internal paths. The presentation
// layer (rooms/3D world) can be replaced without touching backend integration.
export { participantApi } from './api/participant'
export { ApiError } from './api/client'
export { useParticipantState } from './hooks/useParticipantState'
export type { ParticipantSessionState } from './hooks/useParticipantState'
export type {
  ControllablePhase,
  LinksPayload,
  ParticipantMeResponse,
  PhaseState,
  SubmissionResponse,
  SubmissionState,
  SubmissionStatus,
} from './api/types'
