import { describe, it, expect, vi, beforeEach } from 'vitest'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { TooltipProvider } from '@/components/ui/tooltip'
import { ToastProvider } from '@/hooks/use-toast'
import { ApiError } from '@/lib/api-client'
import * as useAuthModule from '@/hooks/use-auth'
import * as appsApi from '@/lib/applications-api'
import * as companiesApi from '@/lib/companies-api'
import * as contactsApi from '@/lib/contacts-api'
import * as directoryApi from '@/lib/directory-api'
import * as interviewsApi from '@/lib/interviews-api'
import * as notifApi from '@/lib/notifications-api'
import * as prepApi from '@/lib/prep-api'
import * as recsApi from '@/lib/recommendations-api'
import * as resumesApi from '@/lib/resumes-api'
import * as sampleDataApi from '@/lib/sample-data-api'
import * as storiesApi from '@/lib/stories-api'
import * as usersApi from '@/lib/users-api'

import { ApplicationDetailPage } from '@/pages/applications/ApplicationDetailPage'
import { ApplicationsBoardPage } from '@/pages/applications/ApplicationsBoardPage'
import { ApplicationsListPage } from '@/pages/applications/ApplicationsListPage'
import { VerifyEmailPage } from '@/pages/auth/VerifyEmailPage'
import { CompaniesPage } from '@/pages/companies/CompaniesPage'
import { CompanyDetailPage } from '@/pages/companies/CompanyDetailPage'
import { ContactsPage } from '@/pages/contacts/ContactsPage'
import { DashboardPage } from '@/pages/dashboard/DashboardPage'
import { DirectoryProfilePage } from '@/pages/directory/DirectoryProfilePage'
import { InterviewDetailPage } from '@/pages/interviews/InterviewDetailPage'
import { InterviewFormPage } from '@/pages/interviews/InterviewFormPage'
import { NotificationsPage } from '@/pages/notifications/NotificationsPage'
import { OnboardingPage } from '@/pages/onboarding/OnboardingPage'
import { PrepPage } from '@/pages/prep/PrepPage'
import { QuestionBankPage } from '@/pages/prep/QuestionBankPage'
import { RecommendationsPage } from '@/pages/recommendations/RecommendationsPage'
import { ResumeDetailPage } from '@/pages/resumes/ResumeDetailPage'
import { ResumeFormPage } from '@/pages/resumes/ResumeFormPage'
import { ResumesListPage } from '@/pages/resumes/ResumesListPage'
import { StoryDetailPage } from '@/pages/stories/StoryDetailPage'
import { StoryFormPage } from '@/pages/stories/StoryFormPage'

function qc() {
  return new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
}

describe('pages final remaining branches coverage', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    localStorage.clear()
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: { id: 'u1', email: 'a@example.com', display_name: 'Anshul', onboarded: true },
      isLoading: false,
      isAuthenticated: true,
      confirmEmail: vi.fn(),
    } as never)
  })

  it('covers ApplicationDetailPage null details, empty interviews, and empty status note', async () => {
    vi.spyOn(appsApi, 'getApplication').mockResolvedValue({
      id: 'a1',
      company: { id: 'c1', name: 'Acme', website: null, notes: null, created_at: '' },
      job_title: 'SWE',
      status: 'APPLIED',
      current_stage: 'APPLIED',
      days_in_stage: 1,
      date_applied: '2026-01-10',
      priority: null,
      location: null,
      work_mode: null,
      job_url: null,
      notes: null,
      history: [],
      interviews: [],
    } as never)
    vi.spyOn(prepApi, 'getReadiness').mockResolvedValue({ score: null, formatted: '', sample_size: 0, sufficient_data: false, topics: [] } as never)
    const chg = vi.spyOn(appsApi, 'changeApplicationStatus').mockResolvedValue({ id: 'a1', status: 'OA' } as never)

    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/applications/a1']}>
          <Routes>
            <Route path="/applications/:id" element={<ApplicationDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('No interviews recorded for this application yet.')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('combobox'))
    fireEvent.click(await screen.findByRole('option', { name: 'OA' }))
    fireEvent.click(screen.getByRole('button', { name: 'Update status' }))
    await waitFor(() => expect(chg).toHaveBeenCalledWith('a1', { to_status: 'OA', note: undefined }))
  })

  it('covers ApplicationsBoardPage Escape closing correction dialog & ApplicationsListPage Priority asc toggle + Clear filters', async () => {
    vi.spyOn(appsApi, 'listApplications')
      .mockResolvedValueOnce({
        items: [
          {
            id: 'a1',
            company: { id: 'c1', name: 'Acme' },
            job_title: 'SWE',
            status: 'APPLIED',
            current_stage: 'APPLIED',
            days_in_stage: 1,
            date_applied: '2026-01-10',
            priority: 'medium',
            allowed_next_statuses: [],
            correction_statuses: ['SAVED'],
          },
        ],
        page: 0,
        size: 200,
        total: 1,
      } as never)
      .mockResolvedValue({ items: [], page: 0, size: 25, total: 0 } as never)

    const b = render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter>
            <ApplicationsBoardPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.change(await screen.findByLabelText('Move Acme to'), { target: { value: 'SAVED' } })
    expect(await screen.findByRole('dialog')).toBeInTheDocument()
    fireEvent.keyDown(screen.getByRole('dialog'), { key: 'Escape' })
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    b.unmount()

    const listView = render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/applications?q=acme&sort=priority&direction=asc']}>
            <ApplicationsListPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('No applications match these filters')).toBeInTheDocument())
    const clears = screen.getAllByRole('button', { name: 'Clear filters' })
    fireEvent.click(clears[clears.length - 1]!)
    listView.unmount()

    // Non-empty list with sort=priority&direction=asc so Priority column header toggles asc -> desc
    vi.spyOn(appsApi, 'listApplications').mockResolvedValue({
      items: [
        { id: 'a1', company: { id: 'c1', name: 'Acme' }, job_title: 'SWE', status: 'APPLIED', current_stage: 'APPLIED', days_in_stage: 1, date_applied: '2026-01-10', priority: 'medium', allowed_next_statuses: [], correction_statuses: [] },
      ],
      page: 0,
      size: 25,
      total: 1,
    } as never)
    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/applications?sort=priority&direction=asc']}>
            <ApplicationsListPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Priority' }))
  })

  it('covers VerifyEmailPage sendCode without email, confirmEmail undefined, and ApiError', async () => {
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: null,
      confirmEmail: undefined,
    } as never)
    const v1 = render(
      <MemoryRouter initialEntries={[{ pathname: '/verify-email', state: { sendCode: true } }]}>
        <Routes>
          <Route path="/verify-email" element={<VerifyEmailPage />} />
          <Route path="/" element={<div>Verified Dest</div>} />
        </Routes>
      </MemoryRouter>,
    )
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'a@b.com' } })
    screen.getAllByRole('textbox', { name: /Digit/i }).forEach((b, i) => fireEvent.change(b, { target: { value: String(i + 1) } }))
    fireEvent.click(screen.getByRole('button', { name: /Verify|Confirm/i }))
    await waitFor(() => expect(screen.getByText('Verified Dest')).toBeInTheDocument())
    v1.unmount()

    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: null,
      confirmEmail: vi.fn().mockRejectedValueOnce(new ApiError(400, 'Code mismatch')),
    } as never)
    render(
      <MemoryRouter initialEntries={[{ pathname: '/verify-email', state: { email: 'a@b.com' } }]}>
        <VerifyEmailPage />
      </MemoryRouter>,
    )
    screen.getAllByRole('textbox', { name: /Digit/i }).forEach((b, i) => fireEvent.change(b, { target: { value: String(i + 1) } }))
    fireEvent.click(screen.getByRole('button', { name: /Verify|Confirm/i }))
    await waitFor(() => expect(screen.getByText('Code mismatch')).toBeInTheDocument())
  })

  it('covers CompaniesPage non-null last_activity_at & CompanyDetailPage empty notes + SoftWarning Edit', async () => {
    vi.spyOn(companiesApi, 'listCompanies').mockResolvedValue([
      { id: 'c1', name: 'ActiveCo', industry: 'Tech', application_count: 2, active_application_count: 1, contact_count: 2, last_activity_at: new Date().toISOString() },
    ] as never)
    const cp = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <CompaniesPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText(/less than a minute ago/i)).toBeInTheDocument())
    cp.unmount()

    vi.spyOn(companiesApi, 'getCompany').mockResolvedValue({
      id: 'c1',
      name: 'ActiveCo',
      industry: 'Tech',
      website: null,
      stats: { applications: 1, active: 0, interviews: 0, offers: 0 },
      notes: [],
      contacts: [],
      applications: [],
    } as never)
    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/companies/c1']}>
          <Routes>
            <Route path="/companies/:id" element={<CompanyDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('No notes yet')).toBeInTheDocument())
    const noteBox = screen.getByLabelText('New note')
    fireEvent.change(noteBox, { target: { value: 'Call test@email.com' } })
    fireEvent.blur(noteBox)
    fireEvent.click(await screen.findByRole('button', { name: 'Edit' }))
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Save anyway' })).not.toBeInTheDocument())
  })

  it('covers ContactsPage blank optional fields submit & empty Add first contact button', async () => {
    vi.spyOn(appsApi, 'listApplications').mockResolvedValue({ items: [], page: 0, size: 100, total: 0 } as never)
    vi.spyOn(contactsApi, 'listContacts').mockResolvedValue([])
    const createSpy = vi.spyOn(contactsApi, 'createContact').mockResolvedValue({ id: 'ct1' } as never)

    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <ContactsPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Add your first contact' }))
    fireEvent.change(screen.getByLabelText('Name'), { target: { value: 'Solo' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save contact' }))
    await waitFor(() =>
      expect(createSpy).toHaveBeenCalledWith(
        expect.objectContaining({
          name: 'Solo',
          role_title: undefined,
          email: undefined,
          application_id: undefined,
          notes: undefined,
        }),
        expect.anything(),
      ),
    )
  })

  it('covers DashboardPage 1 offer singular and 1 active day activity strip', async () => {
    const today = new Date().toISOString().slice(0, 10)
    vi.spyOn(appsApi, 'listApplications').mockResolvedValue({
      items: [
        { id: 'a1', status: 'OFFER', archived: false, date_applied: today, company: { name: 'A' }, job_title: 'S', days_in_stage: 1, updated_at: new Date().toISOString() },
      ],
      page: 0,
      size: 500,
      total: 1,
    } as never)
    vi.spyOn(appsApi, 'listStalledApplications').mockResolvedValue([])
    vi.spyOn(interviewsApi, 'listInterviews').mockResolvedValue({ items: [], total: 0 } as never)
    vi.spyOn(prepApi, 'listPreparationTasks').mockResolvedValue([])

    render(
      <QueryClientProvider client={qc()}>
        <TooltipProvider>
          <MemoryRouter>
            <DashboardPage />
          </MemoryRouter>
        </TooltipProvider>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText(/1 offer on the table/i)).toBeInTheDocument())
    expect(screen.getByText(/1 active day in the last 14/i)).toBeInTheDocument()
  })

  it('covers DirectoryProfilePage pending topics/mine, pay.year present, 2 patterns, round.duration, and ContributionForm onDone', async () => {
    vi.spyOn(prepApi, 'listTopics').mockReturnValue(new Promise(() => {}))
    vi.spyOn(directoryApi, 'listMyContributions').mockReturnValue(new Promise(() => {}))
    vi.spyOn(directoryApi, 'getDirectoryCompany').mockResolvedValue({
      slug: 'two-co',
      name: 'TwoCo',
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
          rounds: [{ name: 'Phone', duration: '45m', format: null, tests: null }],
          experience_summary: null,
          notes: null,
          pay: { min: 100, max: 150, currency: 'USD', unit: 'k', level: 'L4', year: 2026, note: null },
          topic_slugs: [],
          sources: [],
          last_checked: '2026-01-01',
        },
        {
          role_family: 'data',
          level: 'L4',
          rounds: [],
          experience_summary: null,
          notes: null,
          pay: null,
          topic_slugs: [],
          sources: [],
          last_checked: '2026-01-01',
        },
      ],
    } as never)
    vi.spyOn(directoryApi, 'createContribution').mockResolvedValue({ id: 'dc1' } as never)

    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/directory/two-co']}>
            <Routes>
              <Route path="/directory/:slug" element={<DirectoryProfilePage />} />
            </Routes>
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText(/45m/)).toBeInTheDocument())
    expect(screen.getByText(/L4, 2026/)).toBeInTheDocument()

    // Open ContributionForm and submit it to hit onDone={() => setSharing(false)}
    fireEvent.click(screen.getByRole('button', { name: 'Share your experience' }))
    const cbs = await screen.findAllByRole('checkbox')
    fireEvent.click(cbs[0]!)
    fireEvent.click(cbs[cbs.length - 1]!)
    fireEvent.click(screen.getByRole('button', { name: 'Share my experience' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Share your experience' })).toBeInTheDocument())
  })

  it('covers InterviewDetailPage null optional fields, question without diff/rating, and pending Deleting', async () => {
    vi.spyOn(interviewsApi, 'getInterview').mockResolvedValue({
      id: 'i1',
      application_id: 'a1',
      company: { id: 'c1', name: 'Acme' },
      job_title: 'SWE',
      round_number: 1,
      round_type: 'OA',
      scheduled_at: null,
      mode: null,
      duration_minutes: null,
      interviewer_name: null,
      notes: null,
      outcome: 'PENDING',
      has_feedback: true,
    } as never)
    vi.spyOn(interviewsApi, 'listInterviewQuestions').mockResolvedValue([
      { id: 'q1', question_text: 'Basic Q', category: 'coding', difficulty: null, self_rating: null, saved_question_id: null },
    ] as never)
    vi.spyOn(interviewsApi, 'deleteInterview').mockReturnValue(new Promise(() => {}))

    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/interviews/i1']}>
            <Routes>
              <Route path="/interviews/:id" element={<InterviewDetailPage />} />
            </Routes>
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('Not scheduled')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))
    const btns = await screen.findAllByRole('button', { name: 'Delete' })
    fireEvent.click(btns[btns.length - 1]!)
    await waitFor(() => expect(screen.getByRole('button', { name: 'Deleting…' })).toBeDisabled())
  })

  it('covers InterviewFormPage roundNumber change, blank createInterview, ApiError no fieldErrors & applicationId fieldError', async () => {
    vi.spyOn(appsApi, 'listApplications').mockResolvedValue({
      items: [{ id: 'a1', company: { name: 'Acme' }, job_title: 'SWE' }],
      page: 0,
      size: 100,
      total: 1,
    } as never)
    vi.spyOn(interviewsApi, 'createInterview')
      .mockRejectedValueOnce(new ApiError(400, 'Plain', undefined, undefined))
      .mockRejectedValueOnce(new ApiError(422, 'Fields', undefined, { applicationId: 'Select application' }))
      .mockResolvedValue({ id: 'i-new', application_id: 'a1' } as never)

    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/interviews/new']}>
          <Routes>
            <Route path="/interviews/new" element={<InterviewFormPage />} />
            <Route path="/interviews/:id" element={<div>Created Int</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.click(screen.getByLabelText('Application'))
    fireEvent.click(await screen.findByRole('option', { name: /Acme — SWE/i }))
    fireEvent.change(screen.getByLabelText('Round number'), { target: { value: '3' } })
    fireEvent.click(screen.getByRole('button', { name: 'Record interview' }))
    await waitFor(() => expect(screen.getByText('Plain')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Record interview' }))
    await waitFor(() => expect(screen.getByText('Select application')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Record interview' }))
    await waitFor(() => expect(screen.getByText('Created Int')).toBeInTheDocument())
  })

  it('covers NotificationsPage read item click, OnboardingPage LoadSampleDataButton onLoaded, and PrepPage Add task + observation_count 2', async () => {
    vi.spyOn(notifApi, 'getUnreadNotificationCount').mockResolvedValue({ unread_count: 0 })
    vi.spyOn(notifApi, 'listNotifications').mockResolvedValue({
      items: [{ id: 'n1', title: 'Read Already', body: 'B', kind: 'general', is_read: true, link_path: '/offers', created_at: '2026-01-01T00:00:00Z' }],
      page: 0,
      size: 20,
      total: 1,
    } as never)
    const markSpy = vi.spyOn(notifApi, 'markNotificationRead')

    const np = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/notifications']}>
          <Routes>
            <Route path="/notifications" element={<NotificationsPage />} />
            <Route path="/offers" element={<div>Offers Dest</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByText('Read Already'))
    expect(markSpy).not.toHaveBeenCalled()
    np.unmount()

    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({ user: { id: 'u1', email: 'a@b.com', onboarded: false } } as never)
    vi.spyOn(sampleDataApi, 'loadSampleData').mockResolvedValue({} as never)
    const compSpy = vi.spyOn(usersApi, 'completeOnboarding').mockResolvedValue({} as never)
    const ob = render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter>
            <OnboardingPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.click(screen.getByRole('button', { name: 'Load sample data' }))
    await waitFor(() => expect(compSpy).toHaveBeenCalledWith({ skip: true }))
    ob.unmount()

    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({ user: { id: 'u1', email: 'a@b.com', onboarded: true } } as never)
    vi.spyOn(prepApi, 'getPreparationProgress').mockResolvedValue({
      categories: [],
      topics: [{ topic_id: 't1', topic_name: 'Graphs', slug: 'graphs', category: 'dsa', mastery_score: 0.7, observation_count: 2, sufficient_evidence: true }],
    })
    vi.spyOn(prepApi, 'listTopics').mockResolvedValue([{ id: 't1', name: 'Graphs', slug: 'graphs', category: 'dsa' } as never])
    vi.spyOn(prepApi, 'listPreparationTasks').mockResolvedValue([
      { id: 'pt1', topic_id: 't1', topic_name: 'Graphs', title: 'T', description: null, due_date: null, estimated_effort_minutes: null, status: 'open', completed_at: null, created_at: '2026-01-01T00:00:00Z', updated_at: '2026-01-01T00:00:00Z' },
    ])
    vi.spyOn(prepApi, 'getReviewQueue').mockResolvedValue({ as_of: '2026-01-01', items: [] })

    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter>
            <PrepPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: /Graphs/i }))
    expect(screen.getByText(/2 observations so far/i)).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Add task' }))
    expect(await screen.findByRole('dialog')).toBeInTheDocument()
  })

  it('covers QuestionBankPage insufficient evidence toast & RecommendationsPage ApiError toast', async () => {
    vi.spyOn(prepApi, 'listTopics').mockResolvedValue([{ id: 't1', name: 'Arrays', slug: 'arrays', category: 'dsa' } as never])
    vi.spyOn(prepApi, 'getPreparationProgress').mockResolvedValue({
      categories: [],
      topics: [{ topic_id: 't1', topic_name: 'Arrays', slug: 'arrays', category: 'dsa', mastery_score: 0.4, observation_count: 1, sufficient_evidence: false }],
    })
    vi.spyOn(prepApi, 'listQuestions').mockResolvedValue({
      items: [{ id: 'q1', topic_id: 't1', topic_name: 'Arrays', question_text: 'Two Sum', category: 'coding', difficulty: 'easy', is_system: false, latest_attempt: null, attempt_count: 0, created_at: '2026-01-01T00:00:00Z' }],
      page: 0,
      size: 20,
      total: 1,
    } as never)
    vi.spyOn(prepApi, 'recordPracticeAttempt').mockResolvedValue({ id: 'pa1' } as never)

    const qb = render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter>
            <QuestionBankPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Log attempt' }))
    const btns = screen.getAllByRole('button', { name: 'Log attempt' })
    fireEvent.click(btns[btns.length - 1]!)
    await waitFor(() => expect(screen.getByText(/needs one more attempt before mastery is shown/i)).toBeInTheDocument())
    qb.unmount()

    vi.spyOn(recsApi, 'listRecommendations').mockResolvedValue([
      { id: 'r1', kind: 'study_topic', title: 'Study Graphs', rationale: 'R', target_topic_id: 't1', evidence: [], observation_count: 1, status: 'pending', created_at: '2026-01-01T00:00:00Z' },
    ] as never)
    vi.spyOn(recsApi, 'listHandledRecommendations').mockResolvedValue([])
    vi.spyOn(recsApi, 'acceptRecommendation').mockRejectedValueOnce(new ApiError(500, 'Exact api error'))
    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter>
            <RecommendationsPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: /Accept and add/i }))
    await waitFor(() => expect(screen.getByText('Exact api error')).toBeInTheDocument())
  })

  it('covers ResumeDetailPage ApiError upload + pending Cloning/Downloading, ResumeFormPage create success, ResumesListPage Created toggle', async () => {
    vi.spyOn(resumesApi, 'listResumeSections').mockResolvedValue([])
    vi.spyOn(resumesApi, 'getResume').mockResolvedValue({
      id: 'r1',
      name: 'CV',
      version_label: 'v1',
      target_role: 'SWE',
      summary: null,
      is_default: false,
      has_file: true,
      file_original_name: 'cv.pdf',
      file_size_bytes: 1024,
      created_at: '2026-01-01T00:00:00Z',
    } as never)
    vi.spyOn(resumesApi, 'uploadResumeFile').mockRejectedValueOnce(new ApiError(413, 'File too big'))
    vi.spyOn(resumesApi, 'cloneResume').mockReturnValue(new Promise(() => {}))
    vi.spyOn(resumesApi, 'downloadResumeFile').mockReturnValue(new Promise(() => {}))

    const rd = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/resumes/r1']}>
          <Routes>
            <Route path="/resumes/:id" element={<ResumeDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.change(await screen.findByTestId('upload-dropzone-input'), { target: { files: [new File(['x'], 'big.pdf')] } })
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('File too big'))
    fireEvent.click(screen.getByRole('button', { name: 'Clone' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Cloning…' })).toBeDisabled())
    fireEvent.click(screen.getByRole('button', { name: 'Download' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Downloading…' })).toBeDisabled())
    rd.unmount()

    vi.spyOn(resumesApi, 'createResume').mockResolvedValue({ id: 'r-new' } as never)
    const rf = render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/resumes/new']}>
            <Routes>
              <Route path="/resumes/new" element={<ResumeFormPage />} />
              <Route path="/resumes/:id" element={<div>Created CV Dest</div>} />
            </Routes>
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.change(screen.getByLabelText('Name'), { target: { value: 'New CV' } })
    fireEvent.click(screen.getByRole('button', { name: 'Create resume' }))
    await waitFor(() => expect(screen.getByText('Created CV Dest')).toBeInTheDocument())
    rf.unmount()

    vi.spyOn(resumesApi, 'listResumes').mockResolvedValue({
      items: [{ id: 'r1', name: 'CV', version_label: 'v1', target_role: 'SWE', has_file: false, is_default: false, created_at: '2026-01-01T00:00:00Z' }],
      page: 0,
      size: 25,
      total: 1,
    } as never)
    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/resumes?sort=created_at&direction=desc']}>
          <ResumesListPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Created' }))
  })

  it('covers StoryDetailPage missing :id param fallback and StoryFormPage interview options + ApiError without fieldErrors', async () => {
    const sd = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <StoryDetailPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    expect(screen.getByText('Story not found')).toBeInTheDocument()
    sd.unmount()

    vi.spyOn(interviewsApi, 'listInterviews').mockResolvedValue({
      items: [{ id: 'i1', company_name: 'Acme', round_number: 2, job_title: 'SWE', round_type: 'OA', scheduled_at: null, outcome: 'PENDING', has_feedback: false }],
      total: 1,
    } as never)
    vi.spyOn(storiesApi, 'createStory').mockRejectedValueOnce(new ApiError(400, 'Plain story error', undefined, undefined))
    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/stories/new']}>
          <Routes>
            <Route path="/stories/new" element={<StoryFormPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.click(screen.getByLabelText('Interview'))
    fireEvent.click(await screen.findByRole('option', { name: /Acme - round 2/i }))
    fireEvent.change(screen.getByLabelText('Title'), { target: { value: 'My Story' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save story' }))
    await waitFor(() => expect(screen.getByText('Plain story error')).toBeInTheDocument())
  })
})
