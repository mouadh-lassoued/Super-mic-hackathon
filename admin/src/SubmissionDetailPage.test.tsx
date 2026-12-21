import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import SubmissionDetailPage from './pages/SubmissionDetailPage'
import { adminApi } from './api/admin'
import type { SubmissionDetail } from './api/types'

vi.mock('./api/admin', () => ({
  adminApi: { submission: vi.fn(), review: vi.fn(), downloadUrl: vi.fn() },
}))

const mockedSubmission = vi.mocked(adminApi.submission)
const mockedReview = vi.mocked(adminApi.review)
const mockedDownloadUrl = vi.mocked(adminApi.downloadUrl)

function detail(overrides: Partial<SubmissionDetail> = {}): SubmissionDetail {
  return {
    id: 'sub-1',
    team: { id: 'team-1', name: 'Team Mushroom' },
    phaseCode: 'PROBLEM',
    versionNumber: 1,
    status: 'PENDING_REVIEW',
    submittedAt: '2026-01-01T10:00:00Z',
    files: [
      {
        id: 'file-1',
        fileRole: 'PROBLEM_PDF',
        originalFilename: 'problem.pdf',
        mimeType: 'application/pdf',
        sizeBytes: 1024,
        sha256: 'abc',
        uploadedAt: '2026-01-01T10:00:00Z',
      },
    ],
    links: [],
    review: null,
    versions: [],
    ...overrides,
  }
}

describe('SubmissionDetailPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mockedSubmission.mockResolvedValue(detail())
    mockedReview.mockResolvedValue({})
  })

  it('approves a pending submission', async () => {
    render(
      <SubmissionDetailPage submissionId="sub-1" onBack={vi.fn()} onOpenSubmission={vi.fn()} />,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Save review' }))
    await waitFor(() =>
      expect(mockedReview).toHaveBeenCalledWith('sub-1', {
        decision: 'APPROVED',
        rejectionNote: null,
        resubmissionAllowed: false,
      }),
    )
    expect(await screen.findByRole('status')).toHaveTextContent('Submission approved')
  })

  it('rejects with a note and resubmission permission', async () => {
    render(
      <SubmissionDetailPage submissionId="sub-1" onBack={vi.fn()} onOpenSubmission={vi.fn()} />,
    )
    fireEvent.click(await screen.findByLabelText('Reject'))
    fireEvent.change(screen.getByPlaceholderText('Explain what the team should fix…'), {
      target: { value: 'Add more context.' },
    })
    fireEvent.click(screen.getByLabelText('Allow resubmission'))
    fireEvent.click(screen.getByRole('button', { name: 'Save review' }))
    await waitFor(() =>
      expect(mockedReview).toHaveBeenCalledWith('sub-1', {
        decision: 'REJECTED',
        rejectionNote: 'Add more context.',
        resubmissionAllowed: true,
      }),
    )
  })

  it('hides the review form for already-reviewed submissions', async () => {
    mockedSubmission.mockResolvedValue(
      detail({
        status: 'APPROVED',
        review: {
          decision: 'APPROVED',
          rejectionNote: null,
          resubmissionAllowed: false,
          reviewedByAdminId: 'admin-1',
          reviewedAt: '2026-01-01T11:00:00Z',
        },
      }),
    )
    render(
      <SubmissionDetailPage submissionId="sub-1" onBack={vi.fn()} onOpenSubmission={vi.fn()} />,
    )
    expect(await screen.findByText('Review decision')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Save review' })).not.toBeInTheDocument()
  })

  it('opens download URLs relative to the API base URL', async () => {
    const openSpy = vi.fn()
    vi.stubGlobal('open', openSpy)
    mockedDownloadUrl.mockResolvedValue({ url: '/api/v1/files/local/token-1', expiresAt: '2026-01-01T10:01:00Z' })
    render(
      <SubmissionDetailPage submissionId="sub-1" onBack={vi.fn()} onOpenSubmission={vi.fn()} />,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Download' }))
    await waitFor(() =>
      expect(openSpy).toHaveBeenCalledWith(
        'http://localhost:8080/api/v1/files/local/token-1',
        '_blank',
        'noopener',
      ),
    )
    vi.unstubAllGlobals()
  })
})
