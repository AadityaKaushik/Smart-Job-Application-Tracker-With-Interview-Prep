import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { HandledRecommendations } from '@/components/recommendations/HandledRecommendations'
import { RecommendationCard } from '@/components/recommendations/RecommendationCard'
import type { Recommendation } from '@/lib/recommendations-api'

function rec(overrides: Record<string, unknown> = {}): Recommendation {
  return {
    id: 'r1',
    type: 'prep_priority',
    tier: 'A',
    headline: 'Review Dynamic Programming',
    explanation: 'Last practised 12 days ago.',
    evidence: [{ label: 'Recency', detail: '12 days', occurred_at: '2026-01-01T00:00:00Z' }],
    observation_count: 1,
    target_topic_id: null,
    target_application_id: null,
    accepted_task_id: null,
    status: 'open',
    dismissed_reason: null,
    generated_at: '2026-01-01T00:00:00Z',
    federated_applied: false,
    rank_delta: 0,
    suppressed_until: null,
    handled_at: null,
    ...overrides,
  } as unknown as Recommendation
}

describe('recommendations components white-box coverage', () => {
  it('covers HandledRecommendations status variants and default case', () => {
    const onRestore = vi.fn()
    render(
      <MemoryRouter>
        <HandledRecommendations
          isBusy={false}
          onRestore={onRestore}
          items={[
            rec({ id: '1', status: 'accepted', accepted_task_id: 'task-1' }),
            rec({ id: '2', status: 'accepted', accepted_task_id: null, target_application_id: 'app-1' }),
            rec({ id: '3', status: 'snoozed', suppressed_until: '2026-02-01T00:00:00Z' }),
            rec({ id: '4', status: 'snoozed', suppressed_until: null }),
            rec({ id: '5', status: 'dismissed', suppressed_until: null, dismissed_reason: null }),
            rec({ id: '6', status: 'dismissed', suppressed_until: '2026-02-15T00:00:00Z', dismissed_reason: 'Done' }),
            rec({ id: '7', status: 'open' }),
          ]}
        />
      </MemoryRouter>,
    )

    expect(screen.getByText('Added to your preparation plan.')).toBeInTheDocument()
    expect(screen.getByText('Marked as handled.')).toBeInTheDocument()
    expect(screen.getByText(/Hidden until/)).toBeInTheDocument()
    expect(screen.getByText('Snoozed.')).toBeInTheDocument()
    expect(screen.getByText(/Reason: Done/)).toBeInTheDocument()

    const restoreBtns = screen.getAllByRole('button', { name: 'Bring back' })
    fireEvent.click(restoreBtns[0]!)
    expect(onRestore).toHaveBeenCalledWith('3')
  })

  it('covers RecommendationCard negative rank_delta, snooze, cancel dismiss, and empty dismiss submit', () => {
    const onAccept = vi.fn()
    const onSnooze = vi.fn()
    const onDismiss = vi.fn()

    render(
      <RecommendationCard
        recommendation={rec({ rank_delta: -2, target_topic_id: 't1', evidence: [] })}
        onAccept={onAccept}
        onSnooze={onSnooze}
        onDismiss={onDismiss}
        showRankDelta
      />,
    )

    expect(screen.getByText('-2')).toBeInTheDocument()
    expect(screen.getByText('Based on 1 observation.')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Accept and add to my plan' }))
    expect(onAccept).toHaveBeenCalledWith('r1')

    fireEvent.click(screen.getByRole('button', { name: 'Snooze 7 days' }))
    expect(onSnooze).toHaveBeenCalledWith('r1')

    // Open dismiss form -> submit empty (no-op guard) -> cancel
    fireEvent.click(screen.getByRole('button', { name: 'Dismiss' }))
    const form = screen.getByLabelText('Why dismiss this?').closest('form')!
    fireEvent.submit(form)
    expect(onDismiss).not.toHaveBeenCalled()

    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(screen.getByRole('button', { name: 'Accept and add to my plan' })).toBeInTheDocument()
  })
})
