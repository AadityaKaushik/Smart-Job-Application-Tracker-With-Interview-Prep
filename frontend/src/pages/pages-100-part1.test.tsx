import { describe, it, expect, vi, beforeEach } from 'vitest'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { TooltipProvider } from '@/components/ui/tooltip'
import { ToastProvider } from '@/hooks/use-toast'
import { ApiError } from '@/lib/api-client'
import * as useAuthModule from '@/hooks/use-auth'
import * as appsApi from '@/lib/applications-api'
import * as authApi from '@/lib/auth-api'
import * as companiesApi from '@/lib/companies-api'
import * as contactsApi from '@/lib/contacts-api'
import * as directoryApi from '@/lib/directory-api'
import * as goalsApi from '@/lib/goals-api'
import * as interviewsApi from '@/lib/interviews-api'
import * as notifApi from '@/lib/notifications-api'
import * as prepApi from '@/lib/prep-api'
import * as usersApi from '@/lib/users-api'
import * as inViewHook from '@/lib/use-in-view'

import { RegisterPage } from '@/pages/RegisterPage'
import { AccountPage } from '@/pages/account/AccountPage'
import { ApplicationDetailPage } from '@/pages/applications/ApplicationDetailPage'
import { ApplicationFormPage } from '@/pages/applications/ApplicationFormPage'
import { ApplicationsBoardPage } from '@/pages/applications/ApplicationsBoardPage'
import { ApplicationsListPage } from '@/pages/applications/ApplicationsListPage'
import { ResetPasswordPage } from '@/pages/auth/ResetPasswordPage'
import { VerifyEmailPage } from '@/pages/auth/VerifyEmailPage'
import { CompaniesPage } from '@/pages/companies/CompaniesPage'
import { CompanyDetailPage } from '@/pages/companies/CompanyDetailPage'
import { ContactsPage } from '@/pages/contacts/ContactsPage'
import { DashboardPage } from '@/pages/dashboard/DashboardPage'
import { DirectoryPage } from '@/pages/directory/DirectoryPage'
import { DirectoryProfilePage } from '@/pages/directory/DirectoryProfilePage'
import { GoalsPage } from '@/pages/goals/GoalsPage'
import { LandingPage } from '@/pages/landing/LandingPage'
import { NotificationsPage } from '@/pages/notifications/NotificationsPage'

function qc() {
  return new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
}

const sampleUser = {
  id: 'u1',
  email: 'a@example.com',
  display_name: 'Anshul',
  target_role: 'SWE',
  target_date: null,
  fl_opt_in: false,
  fl_privacy_posture: 'balanced',
  onboarded: true,
  has_sample_data: false,
  created_at: '2026-01-01T00:00:00Z',
}

describe('pages part 1 white-box 100% coverage', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    localStorage.clear()
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: sampleUser,
      isLoading: false,
      isAuthenticated: true,
      login: vi.fn(),
      register: vi.fn(),
      logout: vi.fn(),
      confirmEmail: vi.fn(),
    } as never)
  })

  it('covers RegisterPage fieldErrors display', async () => {
    const regMock = vi.fn().mockRejectedValueOnce(
      new ApiError(422, 'Invalid', undefined, { displayName: 'Too short', email: 'Already taken' }),
    )
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: null,
      isLoading: false,
      isAuthenticated: false,
      register: regMock,
    } as never)

    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <RegisterPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.change(screen.getByLabelText('Display name'), { target: { value: 'Ab' } })
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'x@y.com' } })
    fireEvent.change(screen.getByLabelText('Password'), { target: { value: 'password1234' } })
    fireEvent.click(screen.getByRole('button', { name: /Create account/i }))
    await waitFor(() => {
      expect(screen.getByText('Too short')).toBeInTheDocument()
      expect(screen.getByText('Already taken')).toBeInTheDocument()
    })
  })

  it('covers AccountPage export pending state', async () => {
    vi.spyOn(usersApi, 'exportMyData').mockReturnValue(new Promise(() => {}))
    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter>
            <AccountPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.click(screen.getByRole('button', { name: 'Download my data' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Download' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Preparing...' })).toBeDisabled())
  })

  it('covers ApplicationDetailPage all optional details, non-empty note update, and pending states', async () => {
    vi.spyOn(appsApi, 'getApplication').mockResolvedValue({
      id: 'a1',
      company: { id: 'c1', name: 'Acme', website: null, notes: null, created_at: '' },
      job_title: 'Backend Engineer',
      status: 'APPLIED',
      current_stage: 'APPLIED',
      days_in_stage: 2,
      date_applied: '2026-01-10',
      priority: 'high',
      location: 'Remote',
      work_mode: 'remote',
      job_url: 'https://acme.example/job',
      notes: 'Great team',
      history: [],
      interviews: [{ id: 'i1', round_number: 1, round_type: 'TECHNICAL', scheduled_at: null, outcome: 'PENDING' }],
    } as never)
    vi.spyOn(prepApi, 'getReadiness').mockResolvedValue({ score: null, formatted: '', sample_size: 0, sufficient_data: false, topics: [] } as never)
    vi.spyOn(appsApi, 'changeApplicationStatus').mockReturnValue(new Promise(() => {}))
    vi.spyOn(appsApi, 'deleteApplication').mockReturnValue(new Promise(() => {}))

    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/applications/a1']}>
          <Routes>
            <Route path="/applications/:id" element={<ApplicationDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('Backend Engineer')).toBeInTheDocument())
    expect(screen.getByText('https://acme.example/job')).toBeInTheDocument()
    expect(screen.getByText('Great team')).toBeInTheDocument()
    expect(screen.getByText(/Round 1/)).toBeInTheDocument()

    // Select a new status + enter note + click Update status -> pending 'Updating…'
    fireEvent.change(screen.getByPlaceholderText(/Optional note/i), { target: { value: 'Moving forward' } })
    fireEvent.click(screen.getByRole('combobox'))
    fireEvent.click(await screen.findByRole('option', { name: 'OA' }))
    fireEvent.click(screen.getByRole('button', { name: 'Update status' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Updating…' })).toBeDisabled())

    // Open Delete dialog and trigger pending 'Deleting…'
    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))
    const delBtns = await screen.findAllByRole('button', { name: 'Delete' })
    fireEvent.click(delBtns[delBtns.length - 1]!)
    await waitFor(() => expect(screen.getByRole('button', { name: 'Deleting…' })).toBeDisabled())
  })

  it('covers ApplicationFormPage edit null fields, fieldErrors, Selects, and Cancel button', async () => {
    vi.spyOn(appsApi, 'getApplication').mockResolvedValue({
      id: 'a1',
      company: { id: 'c1', name: 'Acme', website: null, notes: null, created_at: '' },
      job_title: 'SWE',
      date_applied: '2026-01-10',
      location: null,
      priority: null,
      work_mode: null,
      job_url: null,
      notes: null,
    } as never)
    vi.spyOn(appsApi, 'updateApplication')
      .mockRejectedValueOnce(new ApiError(422, 'Bad', undefined, { companyName: 'Bad Co', jobTitle: 'Bad Title', dateApplied: 'Bad Date' }))
      .mockRejectedValueOnce(new ApiError(400, 'Plain error'))

    const v1 = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/applications/a1/edit']}>
          <Routes>
            <Route path="/applications/:id/edit" element={<ApplicationFormPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByLabelText('Company')).toHaveValue('Acme'))
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => {
      expect(screen.getByText('Bad Co')).toBeInTheDocument()
      expect(screen.getByText('Bad Title')).toBeInTheDocument()
      expect(screen.getByText('Bad Date')).toBeInTheDocument()
    })
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(screen.getByText('Plain error')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    v1.unmount()

    // Create mode: status, priority NONE/high, workMode NONE/remote
    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/applications/new']}>
          <Routes>
            <Route path="/applications/new" element={<ApplicationFormPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.click(screen.getByLabelText('Status'))
    fireEvent.click(await screen.findByRole('option', { name: 'APPLIED' }))
    fireEvent.click(screen.getByLabelText('Priority'))
    fireEvent.click(await screen.findByRole('option', { name: 'High' }))
    fireEvent.click(screen.getByLabelText('Priority'))
    fireEvent.click(await screen.findByRole('option', { name: 'Not set' }))
    fireEvent.click(screen.getByLabelText('Work mode'))
    fireEvent.click(await screen.findByRole('option', { name: 'Remote' }))
    fireEvent.click(screen.getByLabelText('Work mode'))
    fireEvent.click(await screen.findByRole('option', { name: 'Not set' }))
  })

  it('covers ApplicationsBoardPage non-ApiError toast and correction dialog cancel/confirm', async () => {
    vi.spyOn(appsApi, 'listApplications').mockResolvedValue({
      items: [
        {
          id: 'a1',
          company: { id: 'c1', name: 'Acme', website: null, notes: null, created_at: '' },
          job_title: 'SWE',
          status: 'APPLIED',
          current_stage: 'APPLIED',
          days_in_stage: 1,
          date_applied: '2026-01-10',
          priority: 'medium',
          allowed_next_statuses: ['OA'],
          correction_statuses: ['SAVED'],
        },
      ],
      page: 0,
      size: 200,
      total: 1,
    } as never)
    vi.spyOn(appsApi, 'changeApplicationStatus')
      .mockRejectedValueOnce(new Error('network'))
      .mockResolvedValue({ id: 'a1', status: 'SAVED' } as never)

    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter>
            <ApplicationsBoardPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    const select = await screen.findByLabelText('Move Acme to')
    fireEvent.change(select, { target: { value: 'OA' } })
    await waitFor(() => expect(screen.getByText(/The card stayed where it was/i)).toBeInTheDocument())

    // Trigger correction dialog -> Cancel closes it
    fireEvent.change(select, { target: { value: 'SAVED' } })
    expect(await screen.findByText(/Move back to Saved\?/i)).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())

    // Trigger correction dialog -> fill note -> confirm Move back
    fireEvent.change(select, { target: { value: 'SAVED' } })
    fireEvent.change(screen.getByLabelText('Correction note'), { target: { value: 'Fix stage' } })
    fireEvent.click(screen.getByRole('button', { name: 'Move back' }))
  })

  it('covers ApplicationsListPage same-column asc toggle and Clear filters', async () => {
    vi.spyOn(appsApi, 'listApplications').mockResolvedValue({
      items: [],
      page: 0,
      size: 25,
      total: 0,
    } as never)
    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/applications?q=acme&sort=priority&direction=asc']}>
            <ApplicationsListPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Clear filters' }))
  })

  it('covers ResetPasswordPage non-ApiError and VerifyEmailPage sendCode error & non-ApiError confirm', async () => {
    vi.spyOn(authApi, 'confirmPasswordReset').mockRejectedValueOnce(new Error('boom'))
    const r = render(
      <MemoryRouter>
        <ResetPasswordPage />
      </MemoryRouter>,
    )
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'a@b.com' } })
    const boxes = screen.getAllByRole('textbox', { name: /Digit/i })
    boxes.forEach((b, i) => fireEvent.change(b, { target: { value: String(i + 1) } }))
    fireEvent.change(screen.getByLabelText(/New password/i), { target: { value: 'password1234' } })
    fireEvent.click(screen.getByRole('button', { name: /Reset password|Update password|Save password/i }))
    await waitFor(() => expect(screen.getByText('Something went wrong. Please try again.')).toBeInTheDocument())
    r.unmount()

    vi.spyOn(authApi, 'requestEmailVerification').mockRejectedValueOnce(new Error('fail'))
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: null,
      confirmEmail: vi.fn().mockRejectedValueOnce(new Error('confirm fail')),
    } as never)
    render(
      <MemoryRouter initialEntries={[{ pathname: '/verify-email', state: { email: 'a@b.com', sendCode: true } }]}>
        <VerifyEmailPage />
      </MemoryRouter>,
    )
    const vBoxes = screen.getAllByRole('textbox', { name: /Digit/i })
    vBoxes.forEach((b, i) => fireEvent.change(b, { target: { value: String(i + 1) } }))
    fireEvent.click(screen.getByRole('button', { name: /Verify|Confirm/i }))
    await waitFor(() => expect(screen.getByText('Something went wrong. Please try again.')).toBeInTheDocument())
  })

  it('covers CompaniesPage singular counts & null fields, CompanyDetailPage SoftWarning Save anyway & referral', async () => {
    vi.spyOn(companiesApi, 'listCompanies').mockResolvedValue([
      { id: 'c1', name: 'SoloCo', industry: null, application_count: 1, active_application_count: 1, contact_count: 1, last_activity_at: null },
    ] as never)
    const cList = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <CompaniesPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('Industry not set')).toBeInTheDocument())
    expect(screen.getByText(/1 application · 1 active · 1 contact$/)).toBeInTheDocument()
    cList.unmount()

    vi.spyOn(companiesApi, 'getCompany').mockResolvedValue({
      id: 'c1',
      name: 'SoloCo',
      industry: null,
      website: null,
      stats: { applications: 1, active: 1, interviews: 0, offers: 0 },
      notes: [{ id: 'n1', body: 'Remember this', created_at: '2026-01-01T00:00:00Z' }],
      contacts: [
        { id: 'ct1', name: 'Jane', role_title: 'Recruiter', relationship: 'recruiter', referral_status: 'requested' },
      ],
      applications: [],
    } as never)
    vi.spyOn(companiesApi, 'addCompanyNote').mockResolvedValue({ id: 'n2' } as never)

    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/companies/c1']}>
          <Routes>
            <Route path="/companies/:id" element={<CompanyDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText(/Jane/)).toBeInTheDocument())
    expect(screen.getByText(/Referral requested/i)).toBeInTheDocument()
    expect(screen.getByText('Remember this')).toBeInTheDocument()

    // Trigger soft warning via PII/email on blur, then Save anyway
    const noteBox = screen.getByLabelText('New note')
    fireEvent.change(noteBox, { target: { value: 'Reach out to secret@private.com 555-123-4567' } })
    fireEvent.blur(noteBox)
    const saveAnyway = await screen.findByRole('button', { name: /Save anyway/i })
    fireEvent.click(saveAnyway)
  })

  it('covers ContactsPage full form create, pending Saving, last_contacted_at, and filtered empty state', async () => {
    vi.spyOn(appsApi, 'listApplications').mockResolvedValue({
      items: [{ id: 'a1', company: { id: 'c1', name: 'Acme' }, job_title: 'SWE' }],
      page: 0,
      size: 100,
      total: 1,
    } as never)
    vi.spyOn(contactsApi, 'listContacts')
      .mockResolvedValueOnce([
        {
          id: 'ct1',
          name: 'Bob',
          role_title: 'EM',
          company_name: 'Acme',
          relationship: 'manager',
          cold: false,
          last_contacted_at: '2026-01-01T00:00:00Z',
          notes: null,
        },
      ] as never)
      .mockResolvedValueOnce([])
    vi.spyOn(contactsApi, 'createContact').mockReturnValue(new Promise(() => {}))

    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <ContactsPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText(/Last contacted/i)).toBeInTheDocument())

    // Open Add contact and fill optional fields -> pending Saving…
    fireEvent.click(screen.getByRole('button', { name: 'Add contact' }))
    fireEvent.change(screen.getByLabelText('Name'), { target: { value: 'Alice' } })
    fireEvent.change(screen.getByLabelText('Role'), { target: { value: 'SWE' } })
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'alice@co.com' } })
    fireEvent.change(screen.getByLabelText('Relation'), { target: { value: 'recruiter' } })
    await waitFor(() => expect(screen.getByRole('option', { name: /Acme/ })).toBeInTheDocument())
    fireEvent.change(screen.getByLabelText('Application'), { target: { value: 'a1' } })
    fireEvent.change(screen.getByLabelText('Notes'), { target: { value: 'Met at conf' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save contact' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Saving…' })).toBeDisabled())
    fireEvent.click(screen.getByRole('button', { name: 'Close' }))

    // Switch filter tab to hit filtered empty state (no Add your first contact button)
    const recTab = screen.getByRole('button', { name: 'Recruiter' })
    fireEvent.click(recTab)
    await waitFor(() => expect(screen.getByText(/No recruiter contacts/i)).toBeInTheDocument())
  })

  it('covers DashboardPage error states, today/tomorrow interviews, plural offers, and 1 active day', async () => {
    vi.spyOn(appsApi, 'listApplications').mockRejectedValueOnce(new Error('fail')).mockResolvedValue({
      items: [{ id: 'a1', status: 'OFFER', updated_at: new Date().toISOString() }, { id: 'a2', status: 'ACCEPTED', updated_at: '2026-01-01T00:00:00Z' }],
      page: 0,
      size: 200,
      total: 2,
    } as never)
    vi.spyOn(appsApi, 'listStalledApplications').mockResolvedValue([])
    let intMode = 0
    vi.spyOn(interviewsApi, 'listInterviews').mockImplementation(({ upcoming } = {}) => {
      if (!upcoming) return Promise.resolve({ items: [], total: 0 } as never)
      const now = intMode === 0 ? new Date().toISOString() : new Date(Date.now() + 86400000).toISOString()
      return Promise.resolve({
        items: [{ id: 'i1', scheduled_at: now, company_name: 'A', job_title: 'S', round_number: 1, round_type: 'OA', outcome: 'PENDING' }],
        total: 1,
      } as never)
    })
    vi.spyOn(prepApi, 'listPreparationTasks').mockResolvedValue([])

    const d1 = render(
      <QueryClientProvider client={qc()}>
        <TooltipProvider>
          <MemoryRouter>
            <DashboardPage />
          </MemoryRouter>
        </TooltipProvider>
      </QueryClientProvider>,
    )
    expect((await screen.findAllByText('Could not load data.')).length).toBeGreaterThanOrEqual(1)
    d1.unmount()

    // Second render: today interview + 2 offers ('offers on the table') + 1 active day
    intMode = 0
    const d2 = render(
      <QueryClientProvider client={qc()}>
        <TooltipProvider>
          <MemoryRouter>
            <DashboardPage />
          </MemoryRouter>
        </TooltipProvider>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText(/today at/i)).toBeInTheDocument())
    expect(screen.getByText(/2 offers on the table/i)).toBeInTheDocument()
    d2.unmount()

    // Third render: tomorrow interview
    intMode = 1
    const d3 = render(
      <QueryClientProvider client={qc()}>
        <TooltipProvider>
          <MemoryRouter>
            <DashboardPage />
          </MemoryRouter>
        </TooltipProvider>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText(/tomorrow at/i)).toBeInTheDocument())
    d3.unmount()
  })

  it('covers DirectoryPage singular/empty role families and DirectoryProfilePage null pay year & matching topics', async () => {
    vi.spyOn(directoryApi, 'listDirectoryCompanies').mockResolvedValue([
      { slug: 'empty-co', name: 'EmptyCo', role_families: [], last_checked: '2026-01-01' },
      { slug: 'one-co', name: 'OneCo', role_families: ['swe'], last_checked: '2026-01-01' },
    ] as never)
    const dirView = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <DirectoryPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('No role pattern yet')).toBeInTheDocument())
    expect(screen.getByText('1 role covered')).toBeInTheDocument()
    dirView.unmount()

    vi.spyOn(directoryApi, 'getDirectoryCompany').mockResolvedValue({
      slug: 'one-co',
      name: 'OneCo',
      industry: null,
      locations: null,
      size_band: null,
      website: null,
      summary: null,
      last_checked: '2026-01-01',
      community_rating: null,
      community_min_contributors: 5,
      community_summaries: [],
      role_patterns: [
        {
          role_family: 'swe',
          level: 'L4',
          rounds: [{ name: 'Screen', duration: null, format: null, tests: null }],
          experience_summary: null,
          notes: 'Extra note',
          pay: { min: 100, max: 150, currency: 'USD', unit: 'k', level: 'L4', year: null, note: 'Plus bonus' },
          topic_slugs: ['arrays'],
          sources: [],
          last_checked: '2026-01-01',
        },
      ],
    } as never)
    vi.spyOn(prepApi, 'listTopics').mockResolvedValue([{ id: 't1', slug: 'arrays', name: 'Arrays' }] as never)
    vi.spyOn(directoryApi, 'listMyContributions').mockResolvedValue([
      { id: 'mc1', company_slug: 'one-co', role_family: 'swe', year: 2026 },
    ] as never)

    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/directory/one-co']}>
            <Routes>
              <Route path="/directory/:slug" element={<DirectoryProfilePage />} />
            </Routes>
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText(/year not stated/)).toBeInTheDocument())
    expect(screen.getByText('Plus bonus')).toBeInTheDocument()
    expect(screen.getByText('Extra note')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Arrays' })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Share your experience' }))
    expect(await screen.findByRole('form', { name: 'Share your experience' })).toBeInTheDocument()
  })

  it('covers GoalsPage heatmap intensity levels (1, 2, 5) and streak 1 day', async () => {
    vi.spyOn(goalsApi, 'listGoals').mockResolvedValue([
      { id: 'g1', metric: 'applications', weekly_target: 5, progress: 2 },
    ] as never)
    vi.spyOn(goalsApi, 'getActivity').mockResolvedValue({
      current_streak: 1,
      longest_streak: 3,
      days: [
        { date: '2026-01-01', count: 0 },
        { date: '2026-01-02', count: 1 },
        { date: '2026-01-03', count: 2 },
        { date: '2026-01-04', count: 5 },
      ],
    } as never)
    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <GoalsPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText(/Current streak 1 day ·/i)).toBeInTheDocument())
  })

  it('covers LandingPage Section with inView=true and inView=false', () => {
    const spy = vi.spyOn(inViewHook, 'useInView').mockReturnValue({ ref: { current: null }, inView: false })
    const { unmount } = render(
      <MemoryRouter>
        <LandingPage />
      </MemoryRouter>,
    )
    unmount()
    spy.mockReturnValue({ ref: { current: null }, inView: true })
    render(
      <MemoryRouter>
        <LandingPage />
      </MemoryRouter>,
    )
    expect(screen.getByRole('heading', { level: 1 })).toBeInTheDocument()
  })

  it('covers NotificationsPage pending Marking label and all-filter empty link', async () => {
    vi.spyOn(notifApi, 'getUnreadNotificationCount').mockResolvedValue({ unread_count: 1 })
    vi.spyOn(notifApi, 'listNotifications')
      .mockResolvedValueOnce({ items: [{ id: 'n1', title: 'Hi', body: 'B', kind: 'general', is_read: false, link_path: null, created_at: '2026-01-01T00:00:00Z' }], page: 0, size: 25, total: 1 } as never)
      .mockResolvedValueOnce({ items: [], page: 0, size: 25, total: 0 } as never)
    vi.spyOn(notifApi, 'markAllNotificationsRead').mockReturnValue(new Promise(() => {}))

    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <NotificationsPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('Hi')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Mark all as read' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Marking…' })).toBeDisabled())

    fireEvent.click(screen.getByRole('button', { name: 'All' }))
    expect(await screen.findByRole('link', { name: 'View applications' })).toBeInTheDocument()
  })
})
