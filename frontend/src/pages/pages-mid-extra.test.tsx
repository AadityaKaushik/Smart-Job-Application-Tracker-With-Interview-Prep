import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as useAuthModule from '@/hooks/use-auth'
import { ThemeProvider } from '@/hooks/use-theme'
import { ToastProvider } from '@/hooks/use-toast'
import { ApiError } from '@/lib/api-client'
import * as appsApi from '@/lib/applications-api'
import * as companiesApi from '@/lib/companies-api'
import * as contactsApi from '@/lib/contacts-api'
import * as directoryApi from '@/lib/directory-api'
import * as goalsApi from '@/lib/goals-api'
import * as interviewsApi from '@/lib/interviews-api'
import * as notifApi from '@/lib/notifications-api'
import * as offersApi from '@/lib/offers-api'
import * as prepApi from '@/lib/prep-api'
import * as recsApi from '@/lib/recommendations-api'
import * as usersApi from '@/lib/users-api'
import { CompaniesPage } from '@/pages/companies/CompaniesPage'
import { CompanyDetailPage } from '@/pages/companies/CompanyDetailPage'
import { ContactsPage } from '@/pages/contacts/ContactsPage'
import { DashboardPage } from '@/pages/dashboard/DashboardPage'
import { DirectoryPage } from '@/pages/directory/DirectoryPage'
import { DirectoryProfilePage } from '@/pages/directory/DirectoryProfilePage'
import { GoalsPage } from '@/pages/goals/GoalsPage'
import { HelpPage } from '@/pages/help/HelpPage'
import { LandingPage } from '@/pages/landing/LandingPage'
import { NotificationsPage } from '@/pages/notifications/NotificationsPage'
import { OffersPage } from '@/pages/offers/OffersPage'
import { OnboardingPage } from '@/pages/onboarding/OnboardingPage'
import { RecommendationsPage } from '@/pages/recommendations/RecommendationsPage'

function client() {
  return new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
}

describe('pages batch 4b white-box coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
    document.documentElement.className = ''
  })

  it('covers CompaniesPage & CompanyDetailPage error/empty/delete states', async () => {
    const listSpy = vi
      .spyOn(companiesApi, 'listCompanies')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValueOnce([])
      .mockResolvedValueOnce([])

    const c = client()
    const { unmount } = render(
      <QueryClientProvider client={c}>
        <MemoryRouter>
          <CompaniesPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText("Couldn't load companies")).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByText('No companies yet')).toBeInTheDocument())

    fireEvent.change(screen.getByLabelText('Search companies'), { target: { value: 'none' } })
    await waitFor(() => expect(screen.getByText('No companies match that search')).toBeInTheDocument())
    expect(listSpy).toHaveBeenCalledTimes(3)
    unmount()

    // CompanyDetailPage: error -> valid empty sections + directory pattern link + save anyway + delete note
    vi.spyOn(directoryApi, 'listDirectoryCompanies').mockResolvedValue([
      { slug: 'acme', name: 'Acme', industry: 'Tech', locations: null, size_band: null, role_families: [], pattern_count: 1, community_contributors: 0, community_rating: null },
    ] as never)
    const getCompSpy = vi
      .spyOn(companiesApi, 'getCompany')
      .mockRejectedValueOnce(new Error('missing'))
      .mockResolvedValueOnce({
        id: 'c1',
        name: 'Acme',
        website: 'https://acme.com',
        industry: 'SaaS',
        stats: { applications: 0, active: 0, interviews: 0, offers: 0, last_activity_at: null },
        applications: [],
        contacts: [],
        notes: [{ id: 'n1', body: 'Good team', created_at: '2026-01-01T00:00:00Z', updated_at: '2026-01-01T00:00:00Z' }],
      })
    const addNoteSpy = vi.spyOn(companiesApi, 'addCompanyNote').mockResolvedValue({
      id: 'n2',
      body: 'the tea was bad there yes',
      created_at: '2026-01-02T00:00:00Z',
      updated_at: '2026-01-02T00:00:00Z',
    })
    const delNoteSpy = vi.spyOn(companiesApi, 'deleteCompanyNote').mockResolvedValue(undefined)

    const c2 = client()
    const { unmount: u2 } = render(
      <QueryClientProvider client={c2}>
        <MemoryRouter initialEntries={['/companies/c1']}>
          <Routes>
            <Route path="/companies/:id" element={<CompanyDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('Company not found')).toBeInTheDocument())

    u2()
    render(
      <QueryClientProvider client={client()}>
        <MemoryRouter initialEntries={['/companies/c1']}>
          <Routes>
            <Route path="/companies/:id" element={<CompanyDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('General interview pattern')).toBeInTheDocument())
    expect(screen.getByText('No applications for this company.')).toBeInTheDocument()
    expect(screen.getByText(/No contacts here yet/i)).toBeInTheDocument()

    // Empty draft submit early return, off-topic warning -> edit -> save anyway, delete note
    const noteBox = screen.getByLabelText('New note')
    fireEvent.submit(noteBox.closest('form')!)
    fireEvent.change(noteBox, { target: { value: 'the tea there was not good today' } })
    fireEvent.click(screen.getByRole('button', { name: 'Add note' }))
    fireEvent.click(screen.getByRole('button', { name: /save anyway/i }))
    await waitFor(() => expect(addNoteSpy).toHaveBeenCalled())

    fireEvent.click(screen.getByRole('button', { name: 'Delete note' }))
    await waitFor(() => expect(delNoteSpy).toHaveBeenCalledWith('c1', 'n1'))
    expect(getCompSpy).toHaveBeenCalled()
  })

  it('covers ContactsPage error, filter empty, add dialog, relation update, mark contacted, draft dialog, and delete', async () => {
    vi.spyOn(appsApi, 'listApplications').mockResolvedValue({
      items: [
        {
          id: 'app-1',
          company: { id: 'c1', name: 'Acme', website: null, industry: null },
          job_title: 'SWE',
          status: 'APPLIED',
          current_stage: 'APPLIED',
          days_in_stage: 1,
          date_applied: '2026-01-01',
          priority: null,
          archived: false,
          allowed_next_statuses: [],
          correction_statuses: [],
        },
      ],
      page: 0,
      size: 100,
      total: 1,
    } as never)
    vi.spyOn(contactsApi, 'listContacts')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValue([
        {
          id: 'ct-1',
          name: 'Priya',
          role_title: null,
          company_name: null,
          email: 'priya@acme.com',
          relationship: 'referrer',
          referral_status: 'none',
          application_id: null,
          notes: 'Met at meetup',
          cold: true,
          last_contacted_at: null,
          created_at: '2026-01-01T00:00:00Z',
        },
      ] as never)
    const createSpy = vi
      .spyOn(contactsApi, 'createContact')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValueOnce({ id: 'ct-2' } as never)
    const updateSpy = vi.spyOn(contactsApi, 'updateContact').mockResolvedValue({} as never)
    const contactedSpy = vi.spyOn(contactsApi, 'markContactContacted').mockResolvedValue({} as never)
    const deleteSpy = vi.spyOn(contactsApi, 'deleteContact').mockResolvedValue(undefined)

    render(
      <QueryClientProvider client={client()}>
        <MemoryRouter>
          <ContactsPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText("Couldn't load contacts")).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByText('Priya')).toBeInTheDocument())
    expect(screen.getByText('Gone cold')).toBeInTheDocument()

    // Filter to non-matching relationship
    fireEvent.click(screen.getByRole('button', { name: 'Recruiter' }))
    expect(screen.getByText(/No recruiter contacts/i)).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'All' }))

    // Card actions: change relation, mark contacted, open draft dialog, delete
    fireEvent.change(screen.getByLabelText('Relation for Priya'), { target: { value: 'peer' } })
    await waitFor(() => expect(updateSpy).toHaveBeenCalledWith('ct-1', { relationship: 'peer' }))
    fireEvent.click(screen.getByRole('button', { name: 'Mark contacted' }))
    await waitFor(() => expect(contactedSpy).toHaveBeenCalledWith('ct-1'))

    fireEvent.click(screen.getByRole('button', { name: 'Draft a referral request' }))
    expect(screen.getByText('Referral request for Priya')).toBeInTheDocument()
    fireEvent.keyDown(screen.getByRole('dialog'), { key: 'Escape' })

    // Open Add Contact dialog -> submit error -> success
    fireEvent.click(screen.getByRole('button', { name: 'Add contact' }))
    fireEvent.change(screen.getByLabelText('Name'), { target: { value: 'Rohan' } })
    fireEvent.change(screen.getByLabelText('Role'), { target: { value: 'EM' } })
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'r@acme.com' } })
    fireEvent.change(screen.getByLabelText('Relation'), { target: { value: 'hiring_manager' } })
    fireEvent.change(screen.getByLabelText('Application'), { target: { value: 'app-1' } })
    fireEvent.change(screen.getByLabelText('Notes'), { target: { value: 'Connected' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save contact' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Could not save this contact.'))
    fireEvent.click(screen.getByRole('button', { name: 'Save contact' }))
    await waitFor(() => expect(createSpy).toHaveBeenCalledTimes(2))

    // Delete Priya
    fireEvent.click(screen.getByRole('button', { name: 'Delete Priya' }))
    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))
    await waitFor(() => expect(deleteSpy).toHaveBeenCalledWith('ct-1'))
  })

  it('covers DashboardPage upcoming interviews (scheduled + unscheduled) & activity strip', async () => {
    vi.spyOn(appsApi, 'listApplications').mockResolvedValue({ items: [], page: 0, size: 100, total: 0 } as never)
    vi.spyOn(appsApi, 'listStalledApplications').mockResolvedValue([])
    vi.spyOn(prepApi, 'listPreparationTasks').mockResolvedValue([])
    vi.spyOn(prepApi, 'getPreparationProgress').mockResolvedValue({ categories: [], topics: [] })
    vi.spyOn(interviewsApi, 'listInterviews').mockResolvedValue({
      items: [
        {
          id: 'i1',
          application_id: 'a1',
          company_name: 'Stripe',
          job_title: 'SWE',
          round_number: 1,
          round_type: 'TECHNICAL',
          scheduled_at: '2026-05-01T14:30:00Z',
          completed_at: null,
          mode: 'video',
          outcome: 'pending',
          has_feedback: false,
          created_at: '2026-04-01T00:00:00Z',
        },
        {
          id: 'i2',
          application_id: 'a2',
          company_name: 'Linear',
          job_title: 'SWE',
          round_number: 2,
          round_type: 'FINAL',
          scheduled_at: null,
          completed_at: null,
          mode: null,
          outcome: 'pending',
          has_feedback: false,
          created_at: '2026-04-01T00:00:00Z',
        },
      ],
      page: 0,
      size: 100,
      total: 2,
    } as never)

    render(
      <QueryClientProvider client={client()}>
        <MemoryRouter>
          <DashboardPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText('Stripe')).toBeInTheDocument())
    expect(screen.getByText('Linear')).toBeInTheDocument()
  })

  it('covers DirectoryPage & DirectoryProfilePage error, empty, search, and contribution flows', async () => {
    vi.spyOn(directoryApi, 'listDirectoryCompanies')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValueOnce([])
    const { unmount } = render(
      <QueryClientProvider client={client()}>
        <MemoryRouter>
          <DirectoryPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText("Couldn't load the directory")).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByText('No companies match')).toBeInTheDocument())
    fireEvent.change(screen.getByLabelText('Search directory'), { target: { value: 'stripe' } })
    unmount()

    // DirectoryProfilePage error + empty role patterns + pay without year + sharing form
    vi.spyOn(prepApi, 'listTopics').mockResolvedValue([])
    vi.spyOn(directoryApi, 'listMyContributions').mockResolvedValue([])
    vi.spyOn(directoryApi, 'getDirectoryCompany')
      .mockRejectedValueOnce(new Error('404'))
      .mockResolvedValueOnce({
        slug: 'stripe',
        name: 'Stripe',
        website: 'https://stripe.com',
        industry: 'Fintech',
        locations: 'Remote',
        size_band: '5000+',
        summary: 'Payments infra',
        last_checked: '2026-01-01',
        community_rating: 4,
        community_difficulty: 3,
        community_contributors: 5,
        community_min_contributors: 5,
        community_summaries: [
          {
            role_family: 'software_engineer',
            contributors: 5,
            rating: 4,
            difficulty: 3,
            common_rounds: [{ round_type: 'TECHNICAL', percent: 80, average_difficulty: 3.5 }],
            outcomes: { offer: 20 },
            tips: ['Know SQL'],
          } as never,
        ],
        role_patterns: [],
        pay_bands: [{ currency: 'USD', min: 100, max: 200, unit: 'k', level: 'L4', year: null }],
      } as never)

    const { unmount: u2 } = render(
      <QueryClientProvider client={client()}>
        <MemoryRouter initialEntries={['/directory/stripe']}>
          <Routes>
            <Route path="/directory/:slug" element={<DirectoryProfilePage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('Company not found')).toBeInTheDocument())
    u2()

    render(
      <QueryClientProvider client={client()}>
        <MemoryRouter initialEntries={['/directory/stripe']}>
          <Routes>
            <Route path="/directory/:slug" element={<DirectoryProfilePage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('No role pattern has been added for this company.')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Share your experience' }))
    expect(screen.getByRole('form', { name: 'Share your experience' })).toBeInTheDocument()
  })

  it('covers GoalsPage error, delete confirm, empty state, and past year activity selector', async () => {
    vi.spyOn(goalsApi, 'listGoals')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValueOnce([
        { id: 'g1', metric: 'applications', weekly_target: 5, progress: 2 },
      ] as never)
      .mockResolvedValueOnce([])
    vi.spyOn(goalsApi, 'getActivity').mockResolvedValue({
      days: [
        { date: '2025-01-05', count: 2 },
        { date: '2026-02-10', count: 0 },
      ],
      current_streak: 0,
      longest_streak: 2,
    })
    const delGoalSpy = vi.spyOn(goalsApi, 'deleteGoal').mockResolvedValueOnce(undefined)

    render(
      <QueryClientProvider client={client()}>
        <GoalsPage />
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText("Couldn't load goals")).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Remove Applications goal' })).toBeInTheDocument())

    // Switch activity range to 2025
    fireEvent.click(screen.getByRole('combobox', { name: 'Activity range' }))
    fireEvent.click(await screen.findByText('2025'))

    // Delete goal
    fireEvent.click(screen.getByRole('button', { name: 'Remove Applications goal' }))
    fireEvent.click(screen.getByRole('button', { name: 'Remove' }))
    await waitFor(() => expect(delGoalSpy).toHaveBeenCalledWith('g1'))
  })

  it('covers HelpPage hash scrolling and LandingPage dark mode', () => {
    const scrollSpy = vi.fn()
    Element.prototype.scrollIntoView = scrollSpy
    const anchor = document.createElement('div')
    anchor.id = 'bookmarklet'
    document.body.appendChild(anchor)
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: undefined,
      isLoading: false,
      isAuthenticated: false,
      sessionMessage: null,
      login: vi.fn(),
      register: vi.fn(),
      logout: vi.fn(),
    })

    render(
      <ThemeProvider>
        <MemoryRouter initialEntries={['/help#bookmarklet']}>
          <HelpPage />
          <LandingPage />
        </MemoryRouter>
      </ThemeProvider>,
    )
    expect(scrollSpy).toHaveBeenCalledOnce()
    anchor.remove()
  })

  it('covers NotificationsPage error, retry, markRead, and empty state', async () => {
    vi.spyOn(notifApi, 'getUnreadNotificationCount').mockResolvedValue({ unread_count: 1 })
    vi.spyOn(notifApi, 'listNotifications')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValueOnce({
        items: [
          {
            id: 'n1',
            type: 'stalled_application',
            title: 'Application stalled',
            body: 'Check Acme',
            related_entity_type: 'application',
            related_entity_id: 'a1',
            is_read: false,
            read_at: null,
            created_at: new Date().toISOString(),
          },
        ],
        page: 0,
        size: 20,
        total: 1,
      } as never)
    const markSpy = vi.spyOn(notifApi, 'markNotificationRead').mockResolvedValue({} as never)

    render(
      <QueryClientProvider client={client()}>
        <MemoryRouter>
          <NotificationsPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText("Couldn't load notifications")).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByText('Application stalled')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('link', { name: /application stalled/i }))
    await waitFor(() => expect(markSpy).toHaveBeenCalledWith('n1', expect.anything()))
  })

  it('covers OffersPage error, create form, update status, negotiation dialog, and delete', async () => {
    vi.spyOn(appsApi, 'listApplications').mockResolvedValue({
      items: [{ id: 'a1', company: { id: 'c1', name: 'Stripe' }, job_title: 'SWE' }],
      page: 0,
      size: 100,
      total: 1,
    } as never)
    vi.spyOn(offersApi, 'listOffers')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValueOnce([
        {
          id: 'o1',
          application_id: 'a1',
          company_name: 'Acme',
          job_title: 'SWE',
          base_salary: 120000,
          currency: 'USD',
          bonus: null,
          equity_value: null,
          signing_bonus: null,
          first_year_total: 120000,
          location: null,
          work_mode: null,
          start_date: null,
          response_deadline: null,
          days_remaining: null,
          status: 'pending',
          created_at: '2026-01-01T00:00:00Z',
        },
      ] as never)
      .mockResolvedValueOnce([
        {
          id: 'o1',
          application_id: 'a1',
          company_name: 'Acme',
          job_title: 'SWE',
          base_salary: 120000,
          currency: 'USD',
          bonus: null,
          equity_value: null,
          signing_bonus: null,
          first_year_total: 120000,
          location: null,
          work_mode: null,
          start_date: null,
          response_deadline: null,
          days_remaining: null,
          status: 'pending',
          created_at: '2026-01-01T00:00:00Z',
        },
      ] as never)
      .mockResolvedValue([])
    vi.spyOn(offersApi, 'createOffer').mockRejectedValueOnce(new Error('fail')).mockResolvedValueOnce({ id: 'o2' } as never)
    const statusSpy = vi.spyOn(offersApi, 'updateOffer').mockResolvedValue({} as never)
    const delSpy = vi.spyOn(offersApi, 'deleteOffer').mockResolvedValue(undefined)

    render(
      <QueryClientProvider client={client()}>
        <ToastProvider>
          <MemoryRouter>
            <OffersPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText("Couldn't load offers")).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByText('Acme')).toBeInTheDocument())

    fireEvent.change(screen.getByLabelText('Status for Acme'), { target: { value: 'accepted' } })
    await waitFor(() => expect(statusSpy).toHaveBeenCalledWith('o1', { status: 'accepted' }))

    fireEvent.click(screen.getByRole('button', { name: 'Draft negotiation email' }))
    expect(screen.getByText('Negotiation email for Acme')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Close' }))

    fireEvent.click(screen.getByRole('button', { name: 'Delete offer from Acme' }))
    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))
    await waitFor(() => expect(delSpy).toHaveBeenCalledWith('o1'))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())

    // Open Add Offer dialog and fill
    fireEvent.click(screen.getByRole('button', { name: 'Add offer' }))
    await waitFor(() => expect(screen.getByRole('option', { name: /Stripe/ })).toBeInTheDocument())
    fireEvent.change(screen.getByLabelText('Application'), { target: { value: 'a1' } })
    fireEvent.change(screen.getByLabelText('Base salary'), { target: { value: '150000' } })
    fireEvent.change(screen.getByLabelText('Bonus'), { target: { value: '10000' } })
    fireEvent.change(screen.getByLabelText('Currency'), { target: { value: 'usd' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save offer' }))
    await waitFor(() => expect(screen.getByRole('alert')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Save offer' }))
  })

  it('covers OnboardingPage onboarded redirect, error fallback, and sample/import triggers', async () => {
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: {
        id: 'u1',
        email: 'a@b.com',
        display_name: 'A',
        target_role: null,
        graduation_year: null,
        onboarded: false,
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
    vi.spyOn(usersApi, 'completeOnboarding')
      .mockRejectedValueOnce(new ApiError(400, 'Bad target'))
      .mockRejectedValueOnce(new Error('network'))

    render(
      <QueryClientProvider client={client()}>
        <ToastProvider>
          <ThemeProvider>
            <MemoryRouter>
              <OnboardingPage />
            </MemoryRouter>
          </ThemeProvider>
        </ToastProvider>
      </QueryClientProvider>,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Skip for now' }))
    await waitFor(() => expect(screen.getByText('Bad target')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Skip for now' }))
    await waitFor(() => expect(screen.getByText('Something went wrong. Please try again.')).toBeInTheDocument())

    fireEvent.click(screen.getByRole('button', { name: 'Import applications from a spreadsheet' }))
    expect(screen.getByLabelText('CSV file')).toBeInTheDocument()
  })

  it('covers RecommendationsPage error retry and unavailable federated banner', async () => {
    vi.spyOn(recsApi, 'listHandledRecommendations').mockResolvedValue([])
    vi.spyOn(recsApi, 'listRecommendations')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValue([
        {
          id: 'r1',
          type: 'prep_priority',
          tier: 'A',
          headline: 'Practise Graphs',
          explanation: 'Low score',
          evidence: [],
          observation_count: 2,
          target_topic_id: 't1',
          target_application_id: null,
          accepted_task_id: null,
          status: 'open',
          dismissed_reason: null,
          generated_at: '2026-01-01T00:00:00Z',
          federated_applied: false,
          rank_delta: 0,
          suppressed_until: null,
          handled_at: null,
        } as never,
      ])

    render(
      <QueryClientProvider client={client()}>
        <ToastProvider>
          <MemoryRouter>
            <RecommendationsPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText("Couldn't load recommendations")).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByText('Practise Graphs')).toBeInTheDocument())
  })
})
