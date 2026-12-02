import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { LoadSampleDataButton } from '@/components/onboarding/LoadSampleDataButton'
import { PageGuide } from '@/components/onboarding/PageGuide'
import { ProductTour } from '@/components/onboarding/ProductTour'
import { SampleDataBanner } from '@/components/onboarding/SampleDataBanner'
import { ToastProvider } from '@/hooks/use-toast'
import * as useAuthModule from '@/hooks/use-auth'
import { markTourDone } from '@/lib/tour'
import * as sampleApi from '@/lib/sample-data-api'

describe('onboarding components white-box coverage', () => {
  afterEach(() => {
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('covers LoadSampleDataButton error toast and SampleDataBanner removal error toast', async () => {
    vi.spyOn(sampleApi, 'loadSampleData').mockRejectedValueOnce(new Error('fail'))
    vi.spyOn(sampleApi, 'getSampleData').mockResolvedValue({
      loaded: true,
      applications: 2,
      interviews: 1,
      contacts: 1,
    })
    vi.spyOn(sampleApi, 'removeSampleData').mockRejectedValueOnce(new Error('fail'))

    const client = new QueryClient({
      defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
    })

    render(
      <QueryClientProvider client={client}>
        <ToastProvider>
          <LoadSampleDataButton />
          <SampleDataBanner />
        </ToastProvider>
      </QueryClientProvider>,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Load sample data' }))
    await waitFor(() => expect(screen.getByText('Could not load the sample data')).toBeInTheDocument())

    await waitFor(() => expect(screen.getByRole('button', { name: 'Remove sample data' })).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Remove sample data' }))
    fireEvent.click(screen.getByRole('button', { name: 'Remove sample data' })) // confirm dialog button
    const deleteBtns = screen.getAllByRole('button', { name: 'Remove sample data' })
    fireEvent.click(deleteBtns[deleteBtns.length - 1]!)
    await waitFor(() => expect(screen.getByText('Could not remove the sample data')).toBeInTheDocument())
  })

  it('covers PageGuide automatic offer banner actions', () => {
    const client = new QueryClient()
    client.setQueryData(['me'], { id: 'user-1' })
    markTourDone('user-1')

    const { unmount } = render(
      <QueryClientProvider client={client}>
        <PageGuide guideId="prep" />
      </QueryClientProvider>,
    )

    expect(screen.getByLabelText('Page guide offer')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Show me' }))
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    fireEvent.keyDown(window, { key: 'Escape' })

    unmount()
    localStorage.clear()
    markTourDone('user-1')

    const { unmount: unmount2 } = render(
      <QueryClientProvider client={client}>
        <PageGuide guideId="prep" />
      </QueryClientProvider>,
    )
    fireEvent.click(screen.getByRole('button', { name: 'Not now' }))
    expect(screen.queryByLabelText('Page guide offer')).not.toBeInTheDocument()

    unmount2()
    render(
      <QueryClientProvider client={client}>
        <PageGuide guideId="prep" />
      </QueryClientProvider>,
    )
    fireEvent.click(screen.getByRole('button', { name: "Don't show again" }))
    expect(screen.queryByLabelText('Page guide offer')).not.toBeInTheDocument()
  })

  it('covers ProductTour Back button', () => {
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: {
        id: 'user-tour',
        email: 'a@b.com',
        display_name: 'A',
        target_role: null,
        graduation_year: null,
        onboarded: true,
        timezone: null,
        fl_opt_in: false,
        fl_privacy_posture: 'standard',
        created_at: '2026-01-01T00:00:00Z',
      },
      isLoading: false,
      isAuthenticated: true,
      sessionMessage: null,
      login: vi.fn(),
      register: vi.fn(),
      logout: vi.fn(),
    })
    const client = new QueryClient()
    client.setQueryData(['me'], { id: 'user-tour' })

    render(
      <QueryClientProvider client={client}>
        <MemoryRouter>
          <ProductTour />
        </MemoryRouter>
      </QueryClientProvider>,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Next' }))
    expect(screen.getByText('Step 2 of 11')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Back' }))
    expect(screen.getByText('Step 1 of 11')).toBeInTheDocument()
  })
})
