import { appConfig } from '../config/env'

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
  formData?: FormData
  csrf?: boolean
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const method = options.method ?? 'GET'
  const needsCsrf = options.csrf ?? !['GET', 'HEAD'].includes(method)

  const buildHeaders = async (): Promise<Record<string, string>> => {
    const headers: Record<string, string> = {}
    if (needsCsrf) headers['X-XSRF-TOKEN'] = csrfToken ?? (await fetchCsrfToken())
    return headers
  }

  let body: BodyInit | undefined
  const headers = await buildHeaders()
  if (options.formData) {
    body = options.formData
  } else if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json'
    body = JSON.stringify(options.body)
  }

  const url = `${appConfig.apiBaseUrl}${path}`
  const response = await fetch(url, { method, credentials: 'include', headers, body })
  if (!response.ok) {
    const error = await parseError(response)
    if (response.status === 403 && error.code === 'FORBIDDEN' && needsCsrf) {
      resetCsrf()
      const retryHeaders = await buildHeaders()
      if (options.body !== undefined) retryHeaders['Content-Type'] = 'application/json'
      const retry = await fetch(url, { method, credentials: 'include', headers: retryHeaders, body })
      if (!retry.ok) throw await parseError(retry)
      return retry.status === 204 ? (undefined as T) : ((await retry.json()) as T)
    }
    throw error
  }
  return response.status === 204 ? (undefined as T) : ((await response.json()) as T)
}
