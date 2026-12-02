import { describe, it, expect, vi, beforeEach } from 'vitest'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { ToastProvider } from '@/hooks/use-toast'
import { ApiError } from '@/lib/api-client'
import * as useAuthModule from '@/hooks/use-auth'
import * as appsApi from '@/lib/applications-api'
import * as flApi from '@/lib/fl-api'
import * as flDemoApi from '@/lib/fl-demo-api'
import * as interviewsApi from '@/lib/interviews-api'
import * as offersApi from '@/lib/offers-api'
import * as prepApi from '@/lib/prep-api'
import * as recsApi from '@/lib/recommendations-api'
import * as resumesApi from '@/lib/resumes-api'
import * as storiesApi from '@/lib/stories-api'
import * as usersApi from '@/lib/users-api'

import { InterviewDebriefPage } from '@/pages/interviews/InterviewDebriefPage'
import { InterviewDetailPage } from '@/pages/interviews/InterviewDetailPage'
import { InterviewFormPage } from '@/pages/interviews/InterviewFormPage'
import { InterviewsListPage } from '@/pages/interviews/InterviewsListPage'
import { OffersPage } from '@/pages/offers/OffersPage'
import { OnboardingPage } from '@/pages/onboarding/OnboardingPage'
import { PrepPage } from '@/pages/prep/PrepPage'
import { QuestionBankPage } from '@/pages/prep/QuestionBankPage'
import { FederatedLearningDemoPage } from '@/pages/privacy/FederatedLearningDemoPage'
import { PrivacyPage } from '@/pages/privacy/PrivacyPage'
import { RecommendationsPage } from '@/pages/recommendations/RecommendationsPage'
import { ResumeDetailPage } from '@/pages/resumes/ResumeDetailPage'
import { ResumeFormPage } from '@/pages/resumes/ResumeFormPage'
import { ResumesListPage } from '@/pages/resumes/ResumesListPage'
import { StoriesListPage } from '@/pages/stories/StoriesListPage'
import { StoryDetailPage } from '@/pages/stories/StoryDetailPage'
import { StoryFormPage } from '@/pages/stories/StoryFormPage'

function qc() {
  return new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
}

describe('pages part 2 white-box 100% coverage', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    localStorage.clear()
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: { id: 'u1', email: 'a@example.com', display_name: 'Anshul', onboarded: true },
      isLoading: false,
      isAuthenticated: true,
    } as never)
  })

  it('covers InterviewDebriefPage unknown round_type fallback and pending save state', async () => {
    vi.spyOn(interviewsApi, 'getInterview').mockResolvedValue({
      id: 'i1',
      application_id: 'a1',
      company: { id: 'c1', name: 'Acme' },
      job_title: 'SWE',
      round_number: 1,
      round_type: 'UNKNOWN_TYPE',
      outcome: 'PENDING',
      has_feedback: false,
    } as never)
    vi.spyOn(interviewsApi, 'getInterviewFeedbackOrNull').mockResolvedValue(null)
    vi.spyOn(interviewsApi, 'upsertInterviewFeedback').mockReturnValue(new Promise(() => {}))

    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/interviews/i1/debrief']}>
            <Routes>
              <Route path="/interviews/:id/debrief" element={<InterviewDebriefPage />} />
            </Routes>
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Went well' }))
    fireEvent.click(screen.getByRole('button', { name: 'Save draft' }))
    await waitFor(() => expect(screen.getAllByRole('button', { name: 'Saving…' }).length).toBeGreaterThanOrEqual(3))
  })

  it('covers InterviewDetailPage has_feedback=false, non-null fields, delete Cancel, Selects, and empty questions', async () => {
    vi.spyOn(interviewsApi, 'getInterview').mockResolvedValue({
      id: 'i1',
      application_id: 'a1',
      company: { id: 'c1', name: 'Acme' },
      job_title: 'SWE',
      round_number: 2,
      round_type: 'SYSTEM_DESIGN',
      scheduled_at: '2026-02-01T10:00:00Z',
      mode: 'video',
      duration_minutes: 45,
      interviewer_name: 'Sam',
      notes: 'Focus on scale',
      outcome: 'PENDING',
      has_feedback: false,
    } as never)
    vi.spyOn(interviewsApi, 'listInterviewQuestions')
      .mockResolvedValueOnce([])
      .mockResolvedValueOnce([
        { id: 'q1', question_text: 'Design cache', category: 'system_design', difficulty: 'hard', self_rating: 4, saved_question_id: null },
      ] as never)
    vi.spyOn(interviewsApi, 'deleteInterview').mockReturnValue(new Promise(() => {}))

    const d1 = render(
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
    await waitFor(() => expect(screen.getByText('Start debrief')).toBeInTheDocument())
    expect(screen.getByText('45 min')).toBeInTheDocument()
    expect(screen.getByText('Sam')).toBeInTheDocument()
    expect(screen.getByText('No questions recorded yet.')).toBeInTheDocument()

    // Delete dialog Cancel
    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Cancel' }))

    // Question category & difficulty Selects
    const combos = screen.getAllByRole('combobox')
    fireEvent.click(combos[1]!)
    const catOpts = await screen.findAllByRole('option')
    fireEvent.click(catOpts[catOpts.length - 1]!)
    fireEvent.click(combos[2]!)
    fireEvent.click(await screen.findByRole('option', { name: 'hard' }))
    d1.unmount()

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
    await waitFor(() => expect(screen.getByText(/hard · self-rating 4\/5/)).toBeInTheDocument())
  })

  it('covers InterviewFormPage create/edit modes, optional fields, validation errors, and Cancel', async () => {
    vi.spyOn(appsApi, 'listApplications').mockResolvedValue({
      items: [{ id: 'a1', company: { id: 'c1', name: 'Acme' }, job_title: 'SWE' }],
      page: 0,
      size: 100,
      total: 1,
    } as never)
    vi.spyOn(interviewsApi, 'createInterview').mockRejectedValueOnce(
      new ApiError(422, 'Bad', undefined, { roundNumber: 'Invalid round', scheduledAt: 'Invalid date' }),
    )

    const cView = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/interviews/new']}>
          <Routes>
            <Route path="/interviews/new" element={<InterviewFormPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.click(screen.getByLabelText('Application'))
    fireEvent.click(await screen.findByRole('option', { name: /Acme — SWE/i }))
    fireEvent.change(screen.getByLabelText('Scheduled at'), { target: { value: '2026-03-01T10:00' } })
    fireEvent.click(screen.getByLabelText('Mode'))
    fireEvent.click(await screen.findByRole('option', { name: 'video' }))
    fireEvent.change(screen.getByLabelText('Duration (minutes)'), { target: { value: '60' } })
    fireEvent.change(screen.getByLabelText('Interviewer name'), { target: { value: 'Alex' } })
    fireEvent.change(screen.getByLabelText('Notes'), { target: { value: 'Review DSA' } })
    fireEvent.click(screen.getByRole('button', { name: 'Record interview' }))
    await waitFor(() => {
      expect(screen.getByText('Invalid round')).toBeInTheDocument()
      expect(screen.getByText('Invalid date')).toBeInTheDocument()
    })
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    cView.unmount()

    // Edit mode with null optionals -> Saving… pending state
    vi.spyOn(interviewsApi, 'getInterview').mockResolvedValue({
      id: 'i1',
      application_id: 'a1',
      round_number: 2,
      round_type: 'OA',
      scheduled_at: null,
      mode: null,
      duration_minutes: null,
      interviewer_name: null,
      notes: null,
    } as never)
    vi.spyOn(interviewsApi, 'updateInterview').mockReturnValue(new Promise(() => {}))

    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/interviews/i1/edit']}>
          <Routes>
            <Route path="/interviews/:id/edit" element={<InterviewFormPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByLabelText('Round number')).toHaveValue(2))
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Saving…' })).toBeDisabled())
  })

  it('covers InterviewsListPage not scheduled, has_feedback Done badge, and row navigation', async () => {
    vi.spyOn(interviewsApi, 'listInterviews').mockResolvedValue({
      items: [
        { id: 'i1', company_name: 'Acme', job_title: 'SWE', round_number: 1, round_type: 'OA', scheduled_at: null, outcome: 'PENDING', has_feedback: true },
      ],
      total: 1,
    } as never)
    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/interviews']}>
          <Routes>
            <Route path="/interviews" element={<InterviewsListPage />} />
            <Route path="/interviews/:id" element={<div>Interview Dest</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    const cells = await screen.findAllByText('Not scheduled')
    expect(cells.length).toBeGreaterThanOrEqual(1)
    expect(screen.getAllByText('Done').length).toBeGreaterThanOrEqual(1)
    fireEvent.click(screen.getAllByText('Acme')[0]!)
    await waitFor(() => expect(screen.getByText('Interview Dest')).toBeInTheDocument())
  })

  it('covers OffersPage CompareTable toggle, empty Add an offer button, and optional fields pending', async () => {
    vi.spyOn(appsApi, 'listApplications').mockResolvedValue({
      items: [{ id: 'a1', company: { id: 'c1', name: 'Acme' }, job_title: 'SWE' }],
      page: 0,
      size: 100,
      total: 1,
    } as never)
    vi.spyOn(offersApi, 'listOffers')
      .mockResolvedValueOnce([])
      .mockResolvedValue([
        {
          id: 'o1',
          application_id: 'a1',
          company_name: 'Acme',
          job_title: 'SWE',
          base_salary: 150000,
          currency: 'USD',
          bonus: 10000,
          equity_value: 20000,
          signing_bonus: 5000,
          first_year_total: 185000,
          location: 'NYC',
          work_mode: 'hybrid',
          start_date: '2026-06-01',
          response_deadline: '2026-05-01',
          days_remaining: 5,
          status: 'pending',
          created_at: '2026-01-01T00:00:00Z',
        },
        {
          id: 'o2',
          application_id: 'a2',
          company_name: 'Beta',
          job_title: 'SWE',
          base_salary: 140000,
          currency: 'USD',
          bonus: null,
          equity_value: null,
          signing_bonus: null,
          first_year_total: 140000,
          location: null,
          work_mode: null,
          start_date: null,
          response_deadline: null,
          days_remaining: null,
          status: 'pending',
          created_at: '2026-01-01T00:00:00Z',
        },
      ] as never)
    vi.spyOn(offersApi, 'createOffer').mockReturnValue(new Promise(() => {}))

    const oEmpty = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <OffersPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Add an offer' }))
    await waitFor(() => expect(screen.getByRole('option', { name: /Acme/ })).toBeInTheDocument())
    fireEvent.change(screen.getByLabelText('Application'), { target: { value: 'a1' } })
    fireEvent.change(screen.getByLabelText('Base salary'), { target: { value: '150000' } })
    fireEvent.change(screen.getByLabelText('Equity per year'), { target: { value: '20000' } })
    fireEvent.change(screen.getByLabelText('Signing bonus'), { target: { value: '5000' } })
    fireEvent.change(screen.getByLabelText('Reply by'), { target: { value: '2026-06-01' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save offer' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Saving…' })).toBeDisabled())
    oEmpty.unmount()

    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <OffersPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    const cmp1 = await screen.findByLabelText('Compare Acme')
    const cmp2 = screen.getByLabelText('Compare Beta')
    fireEvent.click(cmp1)
    fireEvent.click(cmp2)
    expect(screen.getByText('Offer comparison')).toBeInTheDocument()
    fireEvent.click(cmp2)
  })

  it('covers OnboardingPage onboarded redirect and past targetDate validation', () => {
    const r = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/onboarding']}>
          <Routes>
            <Route path="/onboarding" element={<OnboardingPage />} />
            <Route path="/" element={<div>Already onboarded</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    expect(screen.getByText('Already onboarded')).toBeInTheDocument()
    r.unmount()

    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: { id: 'u1', email: 'a@example.com', onboarded: false },
    } as never)
    vi.spyOn(usersApi, 'completeOnboarding').mockResolvedValue({} as never)
    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter>
            <OnboardingPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.change(screen.getByLabelText('Target role'), { target: { value: 'SWE' } })
    fireEvent.change(screen.getByLabelText('Be interview-ready by'), { target: { value: '2020-01-01' } })
    fireEvent.click(screen.getByRole('button', { name: 'Create my plan' }))
    expect(screen.getByText('Choose a date in the future.')).toBeInTheDocument()
  })

  it('covers PrepPage progress error, completed task reopen, create task empty/Cancel/pending', async () => {
    vi.spyOn(prepApi, 'getPreparationProgress')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValue({ categories: [], topics: [] })
    vi.spyOn(prepApi, 'listTopics').mockResolvedValue([{ id: 't1', name: 'Arrays', slug: 'arrays', category: 'dsa' } as never])
    vi.spyOn(prepApi, 'listPreparationTasks')
      .mockResolvedValueOnce([])
      .mockResolvedValueOnce([
        { id: 'pt1', topic_id: 't1', topic_name: 'Arrays', title: 'Done Task', description: null, due_date: '2099-01-01', estimated_effort_minutes: null, status: 'completed', completed_at: '2026-01-01T00:00:00Z', created_at: '2026-01-01T00:00:00Z', updated_at: '2026-01-01T00:00:00Z' },
      ])
    const updSpy = vi.spyOn(prepApi, 'updatePreparationTask').mockResolvedValue({} as never)
    vi.spyOn(prepApi, 'createPreparationTask').mockReturnValue(new Promise(() => {}))
    vi.spyOn(prepApi, 'getReviewQueue').mockResolvedValue({ as_of: '2026-01-01', items: [] })

    const p1 = render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter>
            <PrepPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Try again' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Add your first task' }))

    // Submit directly when blank (hits L92-93 early return)
    const form = screen.getByLabelText('Task').closest('form')!
    fireEvent.submit(form)
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))

    fireEvent.click(screen.getByRole('button', { name: 'Add your first task' }))
    fireEvent.change(screen.getByLabelText('Task'), { target: { value: 'Practice DP' } })
    fireEvent.click(screen.getByLabelText('Topic'))
    fireEvent.click(await screen.findByRole('option', { name: 'Arrays' }))
    fireEvent.change(screen.getByLabelText('Due date (optional)'), { target: { value: '2027-01-01' } })
    fireEvent.submit(screen.getByLabelText('Task').closest('form')!)
    await waitFor(() => expect(screen.getByRole('button', { name: 'Adding...' })).toBeDisabled())
    p1.unmount()

    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter>
            <PrepPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Mark as open' }))
    await waitFor(() => expect(updSpy).toHaveBeenCalledWith('pt1', { status: 'open' }))
  })

  it('covers QuestionBankPage error, attempt log variants, history states, and pagination', async () => {
    vi.spyOn(prepApi, 'listTopics').mockResolvedValue([{ id: 't1', name: 'Arrays', slug: 'arrays', category: 'dsa' } as never])
    vi.spyOn(prepApi, 'getPreparationProgress')
      .mockResolvedValueOnce({ categories: [], topics: [{ topic_id: 't1', topic_name: 'Arrays', category: 'dsa', mastery_score: 0.4, observation_count: 1, sufficient_evidence: false }] } as never)
      .mockResolvedValueOnce({ categories: [], topics: [{ topic_id: 't1', topic_name: 'Arrays', category: 'dsa', mastery_score: 0.8, observation_count: 2, sufficient_evidence: true }] } as never)
      .mockResolvedValue({ categories: [], topics: [] } as never)
    vi.spyOn(prepApi, 'getQuestion').mockRejectedValueOnce(new Error('not found'))
    vi.spyOn(prepApi, 'listQuestions')
      .mockRejectedValueOnce(new Error('q fail'))
      .mockResolvedValue({
        items: [
          { id: 'q1', topic_id: 't1', topic_name: null, question_text: 'System Q', category: 'coding', difficulty: null, is_system: true, latest_attempt: null, attempt_count: 0, created_at: '2026-01-01T00:00:00Z' },
          { id: 'q2', topic_id: 't99', topic_name: 'Graphs', question_text: 'User Q', category: 'coding', difficulty: 'easy', is_system: false, latest_attempt: null, attempt_count: 1, created_at: '2026-01-01T00:00:00Z' },
        ],
        page: 0,
        size: 20,
        total: 40,
      } as never)
    vi.spyOn(prepApi, 'listPracticeAttempts')
      .mockRejectedValueOnce(new Error('hist fail'))
      .mockResolvedValueOnce([])
      .mockResolvedValue([
        { id: 'pa1', status: 'solved', confidence: 4, attempted_at: '2026-01-01T00:00:00Z' },
        { id: 'pa2', status: 'attempted', confidence: null, attempted_at: '2026-01-02T00:00:00Z' },
      ] as never)
    vi.spyOn(prepApi, 'recordPracticeAttempt')
      .mockRejectedValueOnce(new ApiError(400, 'Bad attempt'))
      .mockRejectedValueOnce(new Error('network'))
      .mockResolvedValue({ id: 'pa3' } as never)

    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/prep/questions?practise=bad']}>
            <QuestionBankPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )

    fireEvent.click(await screen.findByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByText('System Q')).toBeInTheDocument())

    // Form submit preventDefault + clear param + pagination Next
    fireEvent.submit(screen.getByRole('search'))
    fireEvent.change(screen.getByLabelText('Search questions'), { target: { value: 'abc' } })
    fireEvent.change(screen.getByLabelText('Search questions'), { target: { value: '' } })
    fireEvent.click(screen.getByRole('button', { name: 'Next' }))

    // Toggle History -> error, then empty, then populated (with confidence & null confidence)
    const historyBtns = await screen.findAllByRole('button', { name: 'History' })
    fireEvent.click(historyBtns[0]!)
    await waitFor(() => expect(screen.getByText("Couldn't load the history.")).toBeInTheDocument())
    fireEvent.click(historyBtns[1]!)
    await waitFor(() => expect(screen.getByText('No attempts yet.')).toBeInTheDocument())
    fireEvent.click(historyBtns[0]!)
    await waitFor(() => expect(screen.getByText(/Confidence 4\/5/)).toBeInTheDocument())
    fireEvent.click(historyBtns[0]!)

    // Log attempts: ApiError, Error, sufficient_evidence=false, sufficient_evidence=true, missing topic
    const logBtns = screen.getAllByRole('button', { name: 'Log attempt' })
    fireEvent.click(logBtns[0]!)
    const submitAttempt = () => {
      const all = screen.getAllByRole('button', { name: 'Log attempt' })
      fireEvent.click(all[all.length - 1]!)
    }
    submitAttempt() // ApiError
    await waitFor(() => expect(screen.getByText('Bad attempt')).toBeInTheDocument())
    submitAttempt() // Error
    await waitFor(() => expect(screen.getByText('Please try again.')).toBeInTheDocument())
    submitAttempt() // success -> sufficient_evidence=true (2nd call since fetchQuery was once? Check!)
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())

    // Second question -> missing topic
    fireEvent.click(screen.getAllByRole('button', { name: 'Log attempt' })[1]!)
    const all2 = screen.getAllByRole('button', { name: 'Log attempt' })
    fireEvent.click(all2[all2.length - 1]!)
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('covers FederatedLearningDemoPage non-404 error, v0 opted-out/opted-in, mutations error, and RoundResult variants', async () => {
    vi.spyOn(flDemoApi, 'getFlDemoStatus')
      .mockRejectedValueOnce(new Error('500'))
      .mockResolvedValue({
        available: true,
        synthetic_clients: 0,
        opted_in: false,
        your_rated_rounds: 3,
        minimum_rated_rounds: 3,
        central_ceiling: null,
        your_predicted_confidence: null,
        noise_levels: [0.5, 1],
        model: { version: 0, round_number: 0, participant_count: 0, check_accuracy: null, weights: [] },
        versions: [],
        rounds: [
          { round_number: 1, created_at: '2026-01-01T10:00:00Z', accepted: true, reason: null, cohort_size: 4, sat_out_count: 0, noise_multiplier: 1, model_version: 1, check_accuracy: 0.7 },
          { round_number: 2, created_at: '2026-01-01T10:05:00Z', accepted: false, reason: null, cohort_size: 1, sat_out_count: 0, noise_multiplier: null, model_version: null, check_accuracy: null },
        ],
      } as never)
    vi.spyOn(flDemoApi, 'runFlDemoRound')
      .mockRejectedValueOnce(new ApiError(500, 'FL err'))
      .mockRejectedValueOnce(new Error('plain err'))
      .mockResolvedValueOnce({ round_ran: false, export_failures: 1 } as never)
      .mockResolvedValueOnce({ round_ran: false, export_failures: 0 } as never)
      .mockResolvedValueOnce({ round_ran: true, accepted: true, round_number: 2, cohort_size: 5, sat_out_count: 1, model_version: 2, check_accuracy: 0.75 } as never)
      .mockResolvedValueOnce({ round_ran: true, accepted: true, round_number: 3, cohort_size: 5, sat_out_count: 0, model_version: 3, check_accuracy: 0.76 } as never)
      .mockResolvedValueOnce({ round_ran: true, accepted: false, round_number: 4, reason: null } as never)

    const f1 = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <FederatedLearningDemoPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByText('v0')).toBeInTheDocument())
    expect(screen.getByText(/You are not opted in/i)).toBeInTheDocument()

    const runOne = () => fireEvent.click(screen.getByRole('button', { name: 'Run a round' }))
    runOne() // ApiError
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('FL err'))
    runOne() // plain err
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Something went wrong. Please try again.'))
    runOne() // round_ran false, export_failures > 0
    await waitFor(() => expect(screen.getByText(/could not be reached/i)).toBeInTheDocument())
    runOne() // round_ran false, export_failures 0
    await waitFor(() => expect(screen.getByText(/nobody real is opted in/i)).toBeInTheDocument())
    runOne() // accepted true with sat_out_count=1
    await waitFor(() => expect(screen.getByText(/1 sat out/i)).toBeInTheDocument())
    runOne() // accepted true with sat_out_count=0
    await waitFor(() => expect(screen.getByText(/now version 3/i)).toBeInTheDocument())
    runOne() // accepted false with reason null
    await waitFor(() => expect(screen.getByText(/Round 4 refused/i)).toBeInTheDocument())
    f1.unmount()

    // Opted in with >= minimum_rated_rounds + pending roundMutation spinner
    vi.spyOn(flDemoApi, 'getFlDemoStatus').mockResolvedValue({
      available: true,
      synthetic_clients: 3,
      opted_in: true,
      your_rated_rounds: 5,
      minimum_rated_rounds: 3,
      central_ceiling: 0.8,
      your_predicted_confidence: 0.7,
      noise_levels: [1],
      model: { version: 1, round_number: 1, participant_count: 4, check_accuracy: 0.7, weights: [] },
      versions: [],
      rounds: [],
    } as never)
    vi.spyOn(flDemoApi, 'runFlDemoRound').mockReturnValue(new Promise(() => {}))
    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <FederatedLearningDemoPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText(/so you train in every round too/i)).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Run a round' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Run a round' })).toBeDisabled())
  })

  it('covers PrivacyPage optOutMutation & RecommendationsPage non-ApiError toast', async () => {
    vi.spyOn(flApi, 'getFlConsent').mockResolvedValue({ opted_in: true, minimum_rated_rounds: 3, your_rated_rounds: 0 } as never)
    vi.spyOn(flApi, 'getFlSchema').mockResolvedValue({ feature_count: 1, features: [{ name: 'f1', lower_bound: 0, upper_bound: 1 }], not_collected: ['notes'] } as never)
    vi.spyOn(flApi, 'listPrivacyLedger').mockResolvedValue([])
    const outSpy = vi.spyOn(flApi, 'optOutFl').mockResolvedValue({ opted_in: false } as never)

    const pView = render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter>
            <PrivacyPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Withdraw from federation' }))
    await waitFor(() => expect(outSpy).toHaveBeenCalled())
    pView.unmount()

    vi.spyOn(recsApi, 'listRecommendations').mockResolvedValue([
      { id: 'r1', kind: 'study_topic', title: 'Study Graphs', rationale: 'Why', target_topic_id: 't1', evidence: [], observation_count: 2, status: 'pending', created_at: '2026-01-01T00:00:00Z' },
    ] as never)
    vi.spyOn(recsApi, 'listHandledRecommendations').mockResolvedValue([])
    vi.spyOn(recsApi, 'acceptRecommendation').mockRejectedValueOnce(new Error('net'))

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
    await waitFor(() => expect(screen.getByText('Please try again.')).toBeInTheDocument())
  })

  it('covers ResumeDetailPage formatBytes, clone, Cancel delete, and non-ApiError upload error', async () => {
    vi.spyOn(resumesApi, 'listResumeSections').mockResolvedValue([])
    vi.spyOn(resumesApi, 'getResume')
      .mockResolvedValueOnce({
        id: 'r1',
        name: 'Base CV',
        version_label: null,
        target_role: null,
        summary: null,
        is_default: false,
        has_file: true,
        file_original_name: 'cv.pdf',
        file_size_bytes: null,
        created_at: '2026-01-01T00:00:00Z',
      } as never)
      .mockResolvedValue({
        id: 'r1',
        name: 'Small CV',
        version_label: 'v1',
        target_role: 'SWE',
        summary: null,
        is_default: true,
        has_file: true,
        file_original_name: 'small.pdf',
        file_size_bytes: 512,
        created_at: '2026-01-01T00:00:00Z',
      } as never)
    vi.spyOn(resumesApi, 'cloneResume').mockResolvedValue({ id: 'r2' } as never)
    vi.spyOn(resumesApi, 'downloadResumeFile').mockResolvedValue({ blob: new Blob(['x']), filename: null } as never)
    vi.spyOn(resumesApi, 'uploadResumeFile').mockRejectedValueOnce(new Error('plain upload err'))
    window.URL.createObjectURL = vi.fn().mockReturnValue('blob:u')
    window.URL.revokeObjectURL = vi.fn()

    const r1 = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/resumes/r1']}>
          <Routes>
            <Route path="/resumes/:id" element={<ResumeDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('No version label')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Cancel' }))
    fireEvent.click(screen.getByRole('button', { name: 'Download' }))
    fireEvent.click(screen.getByRole('button', { name: 'Clone' }))
    await waitFor(() => expect(screen.getByText('Small CV')).toBeInTheDocument())
    expect(screen.getByText('512 B')).toBeInTheDocument()
    r1.unmount()

    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/resumes/r1']}>
          <Routes>
            <Route path="/resumes/:id" element={<ResumeDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.change(await screen.findByTestId('upload-dropzone-input'), { target: { files: [new File(['a'], 'cv.pdf')] } })
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Upload failed. Please try again.'))
  })

  it('covers ResumeFormPage edit mode (loading, error, retry, update, Cancel, pending) & ResumesListPage sort toggle', async () => {
    vi.spyOn(resumesApi, 'getResume')
      .mockRejectedValueOnce(new Error('load err'))
      .mockResolvedValueOnce({ id: 'r1', name: 'Old CV', version_label: null, target_role: null, summary: null, is_default: false } as never)
    vi.spyOn(resumesApi, 'updateResume')
      .mockRejectedValueOnce(new Error('plain err'))
      .mockResolvedValueOnce({ id: 'r1' } as never)

    const rf = render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/resumes/r1/edit']}>
            <Routes>
              <Route path="/resumes/:id/edit" element={<ResumeFormPage />} />
              <Route path="/resumes/:id" element={<div>Resume Dest</div>} />
            </Routes>
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByLabelText('Name')).toHaveValue('Old CV'))
    fireEvent.change(screen.getByLabelText('Version label'), { target: { value: 'v2' } })
    fireEvent.change(screen.getByLabelText('Target role'), { target: { value: 'Backend' } })
    fireEvent.change(screen.getByLabelText('Summary'), { target: { value: 'Summary text' } })
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Something went wrong. Please try again.'))
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(screen.getByText('Resume Dest')).toBeInTheDocument())
    rf.unmount()

    vi.spyOn(resumesApi, 'listResumes').mockResolvedValue({
      items: [{ id: 'r1', name: 'Plain CV', version_label: null, target_role: null, has_file: false, is_default: false, created_at: '2026-01-01T00:00:00Z' }],
      page: 0,
      size: 25,
      total: 1,
    } as never)
    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/resumes?sort=name&direction=asc']}>
          <ResumesListPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Name' }))
  })

  it('covers StoriesListPage retry/filtered empty, StoryDetailPage cancel/no interview, and StoryFormPage edit/retry/checkboxes', async () => {
    vi.spyOn(storiesApi, 'listStories').mockRejectedValueOnce(new Error('s fail')).mockResolvedValue([])
    const sl = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <StoriesListPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Try again' }))
    fireEvent.click(await screen.findByRole('button', { name: /Ownership/i }))
    await waitFor(() => expect(screen.getByText(/No ownership stories/i)).toBeInTheDocument())
    sl.unmount()

    vi.spyOn(storiesApi, 'getStory')
      .mockResolvedValueOnce({
        id: 'st1',
        title: 'Story 1',
        situation: null,
        task: null,
        action: 'Act',
        result: 'Res',
        competencies: ['ownership'],
        interview_id: null,
        created_at: '2026-01-01T00:00:00Z',
        updated_at: '2026-01-01T00:00:00Z',
      } as never)
      .mockRejectedValueOnce(new Error('load err'))
      .mockResolvedValue({
        id: 'st1',
        title: 'Story 1',
        situation: null,
        task: null,
        action: 'Act',
        result: 'Res',
        competencies: ['ownership'],
        interview_id: null,
        created_at: '2026-01-01T00:00:00Z',
        updated_at: '2026-01-01T00:00:00Z',
      } as never)
    vi.spyOn(interviewsApi, 'listInterviews').mockResolvedValue({ items: [], total: 0 } as never)
    vi.spyOn(storiesApi, 'updateStory')
      .mockRejectedValueOnce(new ApiError(422, 'Err', undefined, { title: 'Bad title' }))
      .mockReturnValue(new Promise(() => {}))

    const sd = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/stories/st1']}>
          <Routes>
            <Route path="/stories/:id" element={<StoryDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Delete' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Cancel' }))
    sd.unmount()

    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/stories/st1/edit']}>
          <Routes>
            <Route path="/stories/:id/edit" element={<StoryFormPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.click(await screen.findByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByLabelText('Title')).toHaveValue('Story 1'))
    fireEvent.click(screen.getByLabelText('Ownership'))
    fireEvent.click(screen.getByLabelText('Ownership'))
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(screen.getByText('Bad title')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Saving...' })).toBeDisabled())
  })
})
