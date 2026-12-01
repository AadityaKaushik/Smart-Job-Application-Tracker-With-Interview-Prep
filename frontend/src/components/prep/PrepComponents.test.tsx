import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { LogAttemptDialog } from '@/components/prep/LogAttemptDialog'
import { ReadinessCard } from '@/components/prep/ReadinessCard'
import { ReviewTodayCard } from '@/components/prep/ReviewTodayCard'
import { TopicGrid } from '@/components/prep/TopicGrid'
import * as prepApi from '@/lib/prep-api'

const sampleQuestion: prepApi.QuestionBankItem = {
  id: 'q1',
  topic_id: 't1',
  topic_name: 'Arrays',
  question_text: 'Two Sum',
  category: 'dsa',
  difficulty: 'easy',
  is_system: true,
  source_question_id: null,
  created_at: '2026-01-01T00:00:00Z',
  updated_at: '2026-01-01T00:00:00Z',
}

describe('prep components white-box coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('covers LogAttemptDialog validation error, valid submit with minutes/notes, null question, and cancel', () => {
    const onSubmit = vi.fn()
    const onClose = vi.fn()
    const { rerender } = render(
      <LogAttemptDialog question={sampleQuestion} isSaving={false} onSubmit={onSubmit} onClose={onClose} />,
    )

    fireEvent.change(screen.getByLabelText('Outcome'), { target: { value: 'confident' } })
    fireEvent.change(screen.getByLabelText('Confidence'), { target: { value: '5' } })
    fireEvent.change(screen.getByLabelText('Time taken (minutes)'), { target: { value: 'abc' } })
    fireEvent.click(screen.getByRole('button', { name: 'Log attempt' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Time taken must be a whole number of minutes.')

    fireEvent.change(screen.getByLabelText('Time taken (minutes)'), { target: { value: '15' } })
    fireEvent.change(screen.getByLabelText('Notes'), { target: { value: 'Solved with hashmap' } })
    fireEvent.click(screen.getByRole('button', { name: 'Log attempt' }))
    expect(onSubmit).toHaveBeenCalledWith(sampleQuestion, {
      status: 'confident',
      confidence: 5,
      time_taken_minutes: 15,
      notes: 'Solved with hashmap',
    })

    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(onClose).toHaveBeenCalledOnce()

    // Form submit with null question returns early safely
    rerender(<LogAttemptDialog question={null} isSaving={false} onSubmit={onSubmit} onClose={onClose} />)
  })

  it('covers ReadinessCard empty topics and API error fallback', async () => {
    const readinessSpy = vi
      .spyOn(prepApi, 'getReadiness')
      .mockResolvedValueOnce({
        score: null,
        formatted: '-',
        sample_size: 0,
        sufficient_data: false,
        topics: [],
      })
      .mockRejectedValueOnce(new Error('fail'))

    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const { container, unmount } = render(
      <QueryClientProvider client={client}>
        <MemoryRouter>
          <ReadinessCard applicationId="a1" />
        </MemoryRouter>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText(/No known topics found in this posting/i)).toBeInTheDocument())

    unmount()
    const client2 = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const { container: c2 } = render(
      <QueryClientProvider client={client2}>
        <MemoryRouter>
          <ReadinessCard applicationId="a2" />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(readinessSpy).toHaveBeenCalledTimes(2))
    await waitFor(() => expect(c2).toBeEmptyDOMElement())
    void container
  })

  it('covers ReviewTodayCard error render and overflow link', async () => {
    const items = Array.from({ length: 6 }, (_, i) => ({
      topic_id: `t${i}`,
      topic_name: `Topic ${i}`,
      question_id: `q${i}`,
      question_text: `Q${i}`,
      due_date: '2026-01-01',
      days_overdue: 1,
      mastery_score: 0.4,
      last_practised_at: '2025-12-20T00:00:00Z',
      reason: 'Due for review',
    }))
    const reviewSpy = vi
      .spyOn(prepApi, 'getReviewQueue')
      .mockResolvedValueOnce({ as_of: '2026-01-02', items })
      .mockRejectedValueOnce(new Error('fail'))

    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const { unmount } = render(
      <QueryClientProvider client={client}>
        <MemoryRouter>
          <ReviewTodayCard limit={2} />
        </MemoryRouter>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByRole('link', { name: 'See all 6' })).toBeInTheDocument())

    unmount()
    const client2 = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const { container } = render(
      <QueryClientProvider client={client2}>
        <MemoryRouter>
          <ReviewTodayCard />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(reviewSpy).toHaveBeenCalledTimes(2))
    await waitFor(() => expect(container).toBeEmptyDOMElement())
  })

  it('covers TopicGrid empty list and selected state', () => {
    const onSelect = vi.fn()
    const { rerender } = render(<TopicGrid topics={[]} />)
    expect(screen.getByText('No topics yet.')).toBeInTheDocument()

    const topics: prepApi.TopicMasteryView[] = [
      {
        topic_id: 't1',
        topic_name: 'Graphs',
        slug: 'graphs',
        category: 'dsa',
        mastery_score: 0.8,
        observation_count: 5,
        sufficient_evidence: true,
      },
    ]
    rerender(<TopicGrid topics={topics} selectedTopicId="t1" onSelectTopic={onSelect} />)
    fireEvent.click(screen.getByRole('button', { name: /graphs/i }))
    expect(onSelect).toHaveBeenCalledWith(topics[0])
  })
})
