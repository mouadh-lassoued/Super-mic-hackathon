import { appConfig } from '../config/env'

export type FieldError = { field: string; message: string }

export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fieldErrors: FieldError[]
  readonly properties: Record<string, unknown>

  constructor(
    status: number,
    code: string,
    detail: string,
    fieldErrors: FieldError[] = [],
    properties: Record<string, unknown> = {},
  ) {
    super(detail)
    this.status = status
    this.code = code
    this.fieldErrors = fieldErrors
    this.properties = properties
  }
}

export async function parseError(response: Response): Promise<ApiError> {
  let code = 'INTERNAL_ERROR'
  let detail = `Request failed with status ${response.status}`
  let fieldErrors: FieldError[] = []
  let properties: Record<string, unknown> = {}
  try {
    const body = await response.json()
    if (typeof body?.code === 'string') code = body.code
    if (typeof body?.detail === 'string') detail = body.detail
    if (Array.isArray(body?.errors)) fieldErrors = body.errors
    if (typeof body?.currentAffectedCount === 'number') {
      properties = { currentAffectedCount: body.currentAffectedCount, phaseCode: body.phaseCode }
    }
  } catch {
    // non-JSON error body; keep the generic message
  }
  return new ApiError(response.status, code, detail, fieldErrors, properties)
}

let csrfToken: string | null = null

export function resetCsrf() {
  csrfToken = null
}

async function fetchCsrfToken(): Promise<string> {
  const response = await fetch(`${appConfig.apiBaseUrl}/api/v1/auth/csrf`, { credentials: 'include' })
  if (!response.ok) throw await parseError(response)
  const body = await response.json()
  csrfToken = body.token as string
  return csrfToken
}

export type RequestOptions = {
  method?: string
  body?: unknown
  csrf?: boolean
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const method = options.method ?? 'GET'
  const needsCsrf = options.csrf ?? !['GET', 'HEAD'].includes(method)

  const buildHeaders = async (): Promise<Record<string, string>> => {
    const headers: Record<string, string> = {}
    if (needsCsrf) headers['X-XSRF-TOKEN'] = csrfToken ?? (await fetchCsrfToken())
    if (options.body !== undefined) headers['Content-Type'] = 'application/json'
    return headers
  }

  const body = options.body !== undefined ? JSON.stringify(options.body) : undefined
  const url = `${appConfig.apiBaseUrl}${path}`
  const headers = await buildHeaders()
  const response = await fetch(url, { method, credentials: 'include', headers, body })
  if (!response.ok) {
    const error = await parseError(response)
    if (response.status === 403 && error.code === 'FORBIDDEN' && needsCsrf) {
      resetCsrf()
      const retry = await fetch(url, {
        method,
        credentials: 'include',
        headers: await buildHeaders(),
        body,
      })
      if (!retry.ok) throw await parseError(retry)
      return retry.status === 204 ? (undefined as T) : ((await retry.json()) as T)
    }
    throw error
  }
  return response.status === 204 ? (undefined as T) : ((await response.json()) as T)
}
