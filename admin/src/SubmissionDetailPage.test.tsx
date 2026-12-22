import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import SubmissionDetailPage from './pages/SubmissionDetailPage'
import { adminApi } from './api/admin'
import type { SubmissionDetail } from './api/types'

vi.mock('./api/admin', () => ({
  adminApi: { submission: vi.fn(), review: vi.fn() },
}))

const mockedSubmission = vi.mocked(adminApi.submission)
const mockedReview = vi.mocked(adminApi.review)

function detail(overrides: Partial<SubmissionDetail> = {}): SubmissionDetail {
  return {
    id: 'sub-1',
    team: { id: 'team-1', name: 'Team Mushroom' },
    phaseCode: 'PROBLEM',
    versionNumber: 1,
    status: 'PENDING_REVIEW',
    submittedAt: '2026-01-01T10:00:00Z',
    texts: {
      PROBLEM: 'Students lack affordable workspaces.',
      PITCH: 'A network of student workspaces, booked in a few clicks.',
    },
    links: [],
    genericLinks: [],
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

  it('renders text blocks and generic links', async () => {
    mockedSubmission.mockResolvedValue(
      detail({
        genericLinks: [{ label: 'Deck', url: 'https://deck.example.com' }],
      }),
    )
    render(
      <SubmissionDetailPage submissionId="sub-1" onBack={vi.fn()} onOpenSubmission={vi.fn()} />,
    )
    expect(await screen.findByText('Students lack affordable workspaces.')).toBeInTheDocument()
    expect(screen.queryByText('Reframed question')).not.toBeInTheDocument()
    expect(screen.getByText('Problem')).toBeInTheDocument()
    expect(screen.getByText('Pitch')).toBeInTheDocument()
    const deckLink = screen.getByRole('link', { name: 'https://deck.example.com' })
    expect(deckLink).toHaveAttribute('href', 'https://deck.example.com')
    expect(screen.getByText('Deck')).toBeInTheDocument()
  })
})
