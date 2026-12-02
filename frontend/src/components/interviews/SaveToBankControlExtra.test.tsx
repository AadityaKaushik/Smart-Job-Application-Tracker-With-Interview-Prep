import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { SaveToBankControl } from '@/components/interviews/SaveToBankControl'
import { ToastProvider } from '@/hooks/use-toast'
import { ApiError } from '@/lib/api-client'
import * as interviewsApi from '@/lib/interviews-api'
import * as prepApi from '@/lib/prep-api'

function question(overrides: Record<string, unknown> = {}): interviewsApi.InterviewQuestion {
  return {
    id: 'iq-1',
    interview_id: 'int-1',
    question_text: 'Design a rate limiter',
    category: 'system_design',
    topic_id: null,
    topic_name: null,
    linked_question_id: null,
    created_at: '2026-01-01T00:00:00Z',
    ...overrides,
  } as unknown as interviewsApi.InterviewQuestion
}

describe('SaveToBankControl extra branches', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('handles picking a topic, cancelling, and error recovery', async () => {
    vi.spyOn(prepApi, 'listTopics').mockResolvedValue([
      { id: 't1', name: 'System Design', category: 'system_design' },
    ] as never)
    const saveSpy = vi
      .spyOn(interviewsApi, 'saveInterviewQuestionToBank')
      .mockRejectedValueOnce(new ApiError(422, 'Pick one', 'VALIDATION', { topicId: 'Topic required' }))
      .mockRejectedValueOnce(new Error('network'))
      .mockResolvedValueOnce({ id: 'q1' } as never)

    const client = new QueryClient({
      defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
    })

    const { unmount } = render(
      <QueryClientProvider client={client}>
        <ToastProvider>
          <MemoryRouter>
            <SaveToBankControl interviewId="int-1" question={question({ topic_id: 't1' })} />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )

    // Click triggers direct save with topic_id -> 422 opens topic chooser with error
    fireEvent.click(screen.getByRole('button', { name: 'Add to question bank' }))
    await waitFor(() => expect(screen.getByText('Topic required')).toBeInTheDocument())

    // Cancel closes chooser
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(screen.getByRole('button', { name: 'Add to question bank' })).toBeInTheDocument()

    // Test generic failure toast without topic_id
    unmount()
    render(
      <QueryClientProvider client={client}>
        <ToastProvider>
          <MemoryRouter>
            <SaveToBankControl interviewId="int-1" question={question()} />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Add to question bank' }))
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Topic' })).toBeInTheDocument())
    fireEvent.click(screen.getByRole('combobox', { name: 'Topic' }))
    fireEvent.click(await screen.findByText('System Design'))

    // Non-field error shows toast
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(screen.getByText('Could not add the question')).toBeInTheDocument())

    // Save succeeds
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(saveSpy).toHaveBeenLastCalledWith('iq-1', 't1'))
  })
})
