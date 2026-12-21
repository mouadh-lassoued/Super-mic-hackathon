import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, request, resetCsrf } from './api/client'

function jsonResponse(status: number, body: unknown): Response {
  return { ok: status < 400, status, json: async () => body } as Response
}

describe('admin api client', () => {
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

    await request('/api/v1/admin/teams/team-1', { method: 'PATCH', body: { name: 'New' } })
    const mutationInit = fetchMock.mock.calls[1][1] as RequestInit
    expect((mutationInit.headers as Record<string, string>)['X-XSRF-TOKEN']).toBe('token-1')
    expect((mutationInit.headers as Record<string, string>)['Content-Type']).toBe('application/json')
    expect(mutationInit.credentials).toBe('include')
  })

  it('retries once with a fresh token when CSRF is rejected', async () => {
    fetchMock
      .mockResolvedValueOnce(jsonResponse(200, { token: 'stale' }))
      .mockResolvedValueOnce(jsonResponse(403, { code: 'FORBIDDEN', detail: 'Access is denied' }))
      .mockResolvedValueOnce(jsonResponse(200, { token: 'fresh' }))
      .mockResolvedValueOnce(jsonResponse(200, { ok: true }))

    const result = await request<{ ok: boolean }>('/api/v1/admin/auth/logout', { method: 'POST' })
    expect(result).toEqual({ ok: true })
    expect(fetchMock).toHaveBeenCalledTimes(4)
  })

  it('exposes bulk mismatch details from Problem Details properties', async () => {
    fetchMock
      .mockResolvedValueOnce(jsonResponse(200, { token: 'token-1' }))
      .mockResolvedValueOnce(
        jsonResponse(409, {
          code: 'BULK_COUNT_MISMATCH',
          detail: 'Expected affected count does not match',
          currentAffectedCount: 5,
          phaseCode: 'PROBLEM',
        }),
      )

    const error = await request('/api/v1/admin/phases/PROBLEM/access/bulk-unlock', {
      method: 'POST',
      body: { allTeams: true, expectedAffectedCount: 3 },
    }).catch((caught: unknown) => caught)
    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({
      status: 409,
      code: 'BULK_COUNT_MISMATCH',
      properties: { currentAffectedCount: 5, phaseCode: 'PROBLEM' },
    })
  })
})
