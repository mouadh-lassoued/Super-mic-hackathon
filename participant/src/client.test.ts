import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, request, resetCsrf } from './api/client'

function jsonResponse(status: number, body: unknown): Response {
  return { ok: status < 400, status, json: async () => body } as Response
}

describe('api client', () => {
  const fetchMock = vi.fn()

  beforeEach(() => {
    vi.clearAllMocks()
    resetCsrf()
    vi.stubGlobal('fetch', fetchMock)
  })

  it('fetches a CSRF token and sends it on mutations', async () => {
    fetchMock
      .mockResolvedValueOnce(jsonResponse(200, { headerName: 'X-XSRF-TOKEN', token: 'token-1' }))
      .mockResolvedValueOnce(jsonResponse(200, { ok: true }))

    const result = await request<{ ok: boolean }>('/api/v1/participant/auth/logout', { method: 'POST' })
    expect(result).toEqual({ ok: true })
    expect(fetchMock).toHaveBeenCalledTimes(2)
    const mutationInit = fetchMock.mock.calls[1][1] as RequestInit
    expect((mutationInit.headers as Record<string, string>)['X-XSRF-TOKEN']).toBe('token-1')
    expect(mutationInit.credentials).toBe('include')
  })

  it('retries once with a fresh token when CSRF is rejected', async () => {
    fetchMock
      .mockResolvedValueOnce(jsonResponse(200, { token: 'stale' }))
      .mockResolvedValueOnce(jsonResponse(403, { code: 'FORBIDDEN', detail: 'Access is denied' }))
      .mockResolvedValueOnce(jsonResponse(200, { token: 'fresh' }))
      .mockResolvedValueOnce(jsonResponse(204, undefined))

    const result = await request<void>('/api/v1/participant/auth/logout', { method: 'POST' })
    expect(result).toBeUndefined()
    expect(fetchMock).toHaveBeenCalledTimes(4)
    const retryInit = fetchMock.mock.calls[3][1] as RequestInit
    expect((retryInit.headers as Record<string, string>)['X-XSRF-TOKEN']).toBe('fresh')
  })

  it('does not retry non-CSRF forbidden errors', async () => {
    fetchMock
      .mockResolvedValueOnce(jsonResponse(200, { token: 'token-1' }))
      .mockResolvedValueOnce(jsonResponse(403, { code: 'PHASE_LOCKED', detail: 'Locked' }))

    await expect(
      request('/api/v1/participant/phases/PROBLEM/submissions', { method: 'POST', body: {} }),
    ).rejects.toMatchObject({ status: 403, code: 'PHASE_LOCKED' })
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('parses Problem Details into ApiError with field errors', async () => {
    fetchMock.mockResolvedValueOnce(
      jsonResponse(400, {
        code: 'VALIDATION_FAILED',
        detail: 'Request validation failed',
        errors: [{ field: 'members', message: 'Team must contain between 3 and 5 members' }],
      }),
    )

    const error = await request('/api/v1/registration/teams', { method: 'POST', body: {} }).catch(
      (caught: unknown) => caught,
    )
    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({
      status: 400,
      code: 'VALIDATION_FAILED',
      fieldErrors: [{ field: 'members', message: 'Team must contain between 3 and 5 members' }],
    })
  })
})
