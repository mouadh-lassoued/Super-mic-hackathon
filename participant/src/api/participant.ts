import { request } from './client'
import type {
  ControllablePhase,
  LinksPayload,
  ParticipantMeResponse,
  SubmissionResponse,
} from './types'

export const participantApi = {
  verify(code: string): Promise<ParticipantMeResponse> {
    return request<ParticipantMeResponse>('/api/v1/participant/auth/verify', {
      method: 'POST',
      body: { code },
      csrf: false,
    })
  },

  logout(): Promise<void> {
    return request<void>('/api/v1/participant/auth/logout', { method: 'POST' })
  },

  me(): Promise<ParticipantMeResponse> {
    return request<ParticipantMeResponse>('/api/v1/participant/me')
  },

  submissions(phase: ControllablePhase): Promise<SubmissionResponse[]> {
    return request<SubmissionResponse[]>(`/api/v1/participant/phases/${phase}/submissions`)
  },

  submit(phase: ControllablePhase, file: File, links?: LinksPayload): Promise<SubmissionResponse> {
    const formData = new FormData()
    formData.append('file', file)
    if (links) formData.append('links', JSON.stringify(links))
    return request<SubmissionResponse>(`/api/v1/participant/phases/${phase}/submissions`, {
      method: 'POST',
      formData,
    })
  },
}
