import { appConfig } from '../config/env'
import type { RegisterTeamRequest, RegistrationResponse } from './types'

export type FieldError = { field: string; message: string }

export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fieldErrors: FieldError[]

  constructor(status: number, code: string, detail: string, fieldErrors: FieldError[] = []) {
    super(detail)
    this.status = status
    this.code = code
    this.fieldErrors = fieldErrors
  }
}

export async function parseError(response: Response): Promise<ApiError> {
  let code = 'INTERNAL_ERROR'
  let detail = `Request failed with status ${response.status}`
  let fieldErrors: FieldError[] = []
  try {
    const body = await response.json()
    if (typeof body?.code === 'string') code = body.code
    if (typeof body?.detail === 'string') detail = body.detail
    if (Array.isArray(body?.errors)) fieldErrors = body.errors
  } catch {
    // non-JSON error body; keep the generic message
  }
  return new ApiError(response.status, code, detail, fieldErrors)
}

export async function registerTeam(payload: RegisterTeamRequest): Promise<RegistrationResponse> {
  const response = await fetch(`${appConfig.apiBaseUrl}/api/v1/registration/teams`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    credentials: 'include',
    body: JSON.stringify(payload),
  })
  if (!response.ok) throw await parseError(response)
  return response.json()
}
