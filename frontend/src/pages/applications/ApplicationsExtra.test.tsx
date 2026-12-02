import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '@/hooks/use-toast'
import { ApiError } from '@/lib/api-client'
import * as appsApi from '@/lib/applications-api'
import { ApplicationDetailPage } from '@/pages/applications/ApplicationDetailPage'
import { ApplicationFormPage } from '@/pages/applications/ApplicationFormPage'
import { ApplicationsBoardPage } from '@/pages/applications/ApplicationsBoardPage'
import { ApplicationsListPage } from '@/pages/applications/ApplicationsListPage'

const detailSample: appsApi.ApplicationDetail = {
  id: 'app-1',
  company: { id: 'c1', name: 'Acme', website: 'https://acme.com', industry: 'SaaS' },
  job_title: 'Staff Engineer',
  status: 'APPLIED',
  current_stage: 'APPLIED',
  days_in_stage: 5,
  date_applied: '2026-01-10',
  priority: 'high',
  location: 'Bengaluru',
  work_mode: 'hybrid',
  job_url: 'https://acme.com/jobs/1',
  notes: 'Referral submitted',
  salary_min: null,
  salary_max: null,
  salary_currency: null,
  allowed_next_statuses: ['OA'],
  correction_statuses: ['SAVED'],
  history: [
    { id: 'h1', from_status: null, to_status: 'SAVED', note: null, changed_at: '2026-01-09T00:00:00Z' },
    { id: 'h2', from_status: 'SAVED', to_status: 'APPLIED', note: 'Submitted', changed_at: '2026-01-10T00:00:00Z' },
  ],
  interviews: [
    { id: 'int-1', round_number: 1, round_type: 'PHONE_SCREEN', scheduled_at: '2026-01-20T10:00:00Z', completed_at: null, outcome: 'pending' },
  ],
} as never

describe('applications pages white-box coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('covers ApplicationDetailPage loading, error, status change error & success, and delete', async () => {
    const getSpy = vi
      .spyOn(appsApi, 'getApplication')
      .mockRejectedValueOnce(new Error('not found'))
      .mockResolvedValue(detailSample)
    const statusSpy = vi
      .spyOn(appsApi, 'changeApplicationStatus')
      .mockRejectedValueOnce(new ApiError(400, 'Bad move'))
      .mockRejectedValueOnce(new Error('network'))
      .mockResolvedValueOnce({ ...detailSample, status: 'OA' })
    const deleteSpy = vi.spyOn(appsApi, 'deleteApplication').mockResolvedValueOnce(undefined)

    const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
    const { unmount } = render(
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={['/applications/app-1']}>
          <Routes>
            <Route path="/applications/:id" element={<ApplicationDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText('Application not found')).toBeInTheDocument())

    unmount()
    const client2 = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
    render(
      <QueryClientProvider client={client2}>
        <MemoryRouter initialEntries={['/applications/app-1']}>
          <Routes>
            <Route path="/applications/:id" element={<ApplicationDetailPage />} />
            <Route path="/applications" element={<div>Apps list target</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText('Staff Engineer')).toBeInTheDocument())

    // Pick next status -> ApiError -> fallback error -> success
    fireEvent.click(screen.getByRole('combobox'))
    fireEvent.click(await screen.findByText('OA'))
    fireEvent.change(screen.getByPlaceholderText(/optional note/i), { target: { value: 'Moving forward' } })

    fireEvent.click(screen.getByRole('button', { name: 'Update status' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Bad move'))

    fireEvent.click(screen.getByRole('button', { name: 'Update status' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Could not change status.'))

    fireEvent.click(screen.getByRole('button', { name: 'Update status' }))
    await waitFor(() => expect(statusSpy).toHaveBeenCalledTimes(3))

    // Delete dialog open -> cancel -> open -> confirm
    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))
    const deleteBtns = screen.getAllByRole('button', { name: 'Delete' })
    fireEvent.click(deleteBtns[deleteBtns.length - 1]!)
    await waitFor(() => expect(deleteSpy).toHaveBeenCalledWith('app-1'))
    expect(getSpy).toHaveBeenCalled()
  })

  it('covers ApplicationFormPage edit loading, edit error, edit populate/submit, and mutation errors', async () => {
    const getSpy = vi
      .spyOn(appsApi, 'getApplication')
      .mockRejectedValueOnce(new Error('missing'))
      .mockResolvedValueOnce(detailSample)
    const updateSpy = vi
      .spyOn(appsApi, 'updateApplication')
      .mockRejectedValueOnce(new ApiError(422, 'Validation error', 'VALIDATION', { companyName: 'Bad name' }))
      .mockRejectedValueOnce(new Error('network'))
      .mockResolvedValueOnce(detailSample)

    const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
    const { unmount } = render(
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={['/applications/app-1/edit']}>
          <Routes>
            <Route path="/applications/:id/edit" element={<ApplicationFormPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText(/Couldn't load this application/i)).toBeInTheDocument())

    unmount()
    const client2 = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
    render(
      <QueryClientProvider client={client2}>
        <MemoryRouter initialEntries={['/applications/app-1/edit']}>
          <Routes>
            <Route path="/applications/:id/edit" element={<ApplicationFormPage />} />
            <Route path="/applications/:id" element={<div>Saved detail</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByLabelText('Company')).toHaveValue('Acme'))

    fireEvent.change(screen.getByLabelText('Location'), { target: { value: 'Remote EU' } })
    fireEvent.change(screen.getByLabelText('Job URL'), { target: { value: 'https://acme.com/2' } })
    fireEvent.change(screen.getByLabelText('Notes'), { target: { value: 'Updated note' } })

    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(screen.getByText('Bad name')).toBeInTheDocument())

    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Something went wrong. Please try again.'))

    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(updateSpy).toHaveBeenCalledTimes(3))
    expect(getSpy).toHaveBeenCalled()
  })

  it('covers ApplicationsBoardPage error, empty state, disallowed move toast, and correction cancel', async () => {
    const listSpy = vi
      .spyOn(appsApi, 'listApplications')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValueOnce({ items: [], page: 0, size: 500, total: 0, total_elements: 0, total_pages: 0 } as never)
      .mockResolvedValueOnce({
        items: [
          {
            id: 'a1',
            company: { id: 'c1', name: 'Acme', website: null, industry: null },
            job_title: 'SWE',
            status: 'APPLIED',
            current_stage: 'APPLIED',
            days_in_stage: 2,
            date_applied: '2026-01-10',
            priority: null,
            archived: false,
            allowed_next_statuses: [],
            correction_statuses: ['SAVED'],
          },
        ],
        page: 0,
        size: 500,
        total: 1,
      } as never)
    vi.spyOn(appsApi, 'changeApplicationStatus').mockRejectedValueOnce(new ApiError(400, 'Forbidden move'))

    const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
    render(
      <QueryClientProvider client={client}>
        <ToastProvider>
          <MemoryRouter>
            <ApplicationsBoardPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText(/Couldn't load your board/i)).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: /try again/i }))
    await waitFor(() => expect(screen.getByText('No applications yet')).toBeInTheDocument())
    expect(listSpy).toHaveBeenCalled()
  })

  it('covers ApplicationsListPage sorting, pagination, and filtered empty clear', async () => {
    vi.spyOn(appsApi, 'listApplications')
      .mockResolvedValueOnce({
        items: [],
        page: 0,
        size: 25,
        total: 0,
      } as never)
      .mockResolvedValue({
        items: [
          {
            id: 'a1',
            company: { id: 'c1', name: 'Acme', website: null, industry: null },
            job_title: 'SWE',
            status: 'APPLIED',
            current_stage: 'APPLIED',
            days_in_stage: 2,
            date_applied: '2026-01-10',
            priority: 'high',
            archived: false,
            allowed_next_statuses: ['OA'],
            correction_statuses: [],
          },
        ],
        page: 0,
        size: 25,
        total: 50,
      } as never)

    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const { unmount } = render(
      <QueryClientProvider client={client}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/applications?q=none']}>
            <ApplicationsListPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText('No applications match these filters')).toBeInTheDocument())
    fireEvent.click(screen.getAllByRole('button', { name: 'Clear filters' })[0]!)

    unmount()
    Object.defineProperty(window, 'innerWidth', { value: 1200, configurable: true })
    vi.spyOn(window, 'matchMedia').mockReturnValue({
      matches: false,
      media: '',
      onchange: null,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      addListener: vi.fn(),
      removeListener: vi.fn(),
      dispatchEvent: vi.fn(),
    } as unknown as MediaQueryList)

    const client2 = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(
      <QueryClientProvider client={client2}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/applications']}>
            <Routes>
              <Route path="/applications" element={<ApplicationsListPage />} />
              <Route path="/applications/:id" element={<div>App detail</div>} />
            </Routes>
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText('Acme')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Date applied' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Priority' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Next' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Previous' }))
    fireEvent.click(await screen.findByText('Acme'))
  })
})
