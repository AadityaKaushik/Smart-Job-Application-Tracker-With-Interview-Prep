import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ContributionForm } from '@/components/directory/ContributionForm'
import * as directoryApi from '@/lib/directory-api'

describe('ContributionForm white-box coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('validates company name, rounds, bad tip, contact details, handles API failure, and submits', async () => {
    const createSpy = vi
      .spyOn(directoryApi, 'createContribution')
      .mockRejectedValueOnce(new Error('Server refused contribution'))
      .mockResolvedValueOnce({
        id: 'con-1',
        company_slug: 'stripe',
        company_name: 'Stripe',
        role_family: 'data_scientist',
        level: 'experienced',
        year: 2025,
        rounds: [{ round_type: 'TECHNICAL', difficulty: 4 }],
        overall_difficulty: 4,
        overall_experience: 5,
        outcome: 'offer',
        tip: 'Know SQL tuning well',
        created_at: '2026-01-01T00:00:00Z',
      } as never)
    const onDone = vi.fn()
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
    })

    const { container, unmount } = render(
      <QueryClientProvider client={client}>
        <ContributionForm onDone={onDone} />
      </QueryClientProvider>,
    )

    const textboxes = container.querySelectorAll('input:not([type="checkbox"]), textarea')
    const companyInput = textboxes[0]!
    const yearInput = textboxes[1]!
    const tipInput = textboxes[2]!

    // Enable consent to submit
    fireEvent.click(screen.getByRole('checkbox', { name: /i agree to share/i }))

    // Empty company name
    fireEvent.click(screen.getByRole('button', { name: 'Share my experience' }))
    expect(screen.getByText('Enter the company name.')).toBeInTheDocument()

    // Company set, no rounds picked
    fireEvent.change(companyInput, { target: { value: 'Stripe' } })
    fireEvent.click(screen.getByRole('button', { name: 'Share my experience' }))
    expect(screen.getByText('Pick at least one round you went through.')).toBeInTheDocument()

    // Toggle a round on, off, and on again + change difficulty
    const techCheckbox = screen.getByRole('checkbox', { name: 'Technical' })
    fireEvent.click(techCheckbox)
    fireEvent.change(screen.getByLabelText('Technical difficulty'), { target: { value: '4' } })
    fireEvent.click(techCheckbox)
    fireEvent.click(techCheckbox)
    fireEvent.change(screen.getByLabelText('Technical difficulty'), { target: { value: '4' } })

    // Invalid text problem tip
    fireEvent.change(tipInput, { target: { value: 'qwertyuiop' } })
    fireEvent.click(screen.getByRole('button', { name: 'Share my experience' }))
    expect(screen.getByRole('alert')).toBeInTheDocument()

    // Contact details in tip
    fireEvent.change(tipInput, { target: { value: 'Email priya@stripe.com after the technical round' } })
    fireEvent.click(screen.getByRole('button', { name: 'Share my experience' }))
    expect(screen.getByText(/Remove email addresses/i)).toBeInTheDocument()

    // Change selects & valid tip -> API error first, then success
    const selects = container.querySelectorAll('select')
    fireEvent.change(selects[0]!, { target: { value: 'data_scientist' } })
    fireEvent.change(selects[1]!, { target: { value: 'experienced' } })
    fireEvent.change(yearInput, { target: { value: '2025' } })
    fireEvent.change(selects[3]!, { target: { value: '4' } })
    fireEvent.change(selects[4]!, { target: { value: '5' } })
    fireEvent.change(selects[5]!, { target: { value: 'offer' } })
    fireEvent.change(tipInput, { target: { value: 'Know SQL tuning well' } })

    fireEvent.click(screen.getByRole('button', { name: 'Share my experience' }))
    await waitFor(() => expect(screen.getByText('Server refused contribution')).toBeInTheDocument())

    fireEvent.click(screen.getByRole('button', { name: 'Share my experience' }))
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent(/thanks\. your answers were saved/i))
    expect(onDone).toHaveBeenCalledOnce()

    // Fixed companySlug + empty tip branch
    unmount()
    createSpy.mockResolvedValueOnce({ company_slug: 'acme' } as never)
    render(
      <QueryClientProvider client={client}>
        <ContributionForm companySlug="acme" companyName="Acme" />
      </QueryClientProvider>,
    )
    fireEvent.click(screen.getByRole('checkbox', { name: /i agree to share/i }))
    fireEvent.click(screen.getByRole('checkbox', { name: 'Technical' }))
    fireEvent.click(screen.getByRole('button', { name: 'Share my experience' }))
    await waitFor(() =>
      expect(createSpy).toHaveBeenLastCalledWith(expect.objectContaining({ company_slug: 'acme', tip: null }), expect.anything()),
    )
  })
})
