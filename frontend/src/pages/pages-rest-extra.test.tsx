import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '@/hooks/use-toast'
import { ApiError } from '@/lib/api-client'
import * as appsApi from '@/lib/applications-api'
import * as flApi from '@/lib/fl-api'
import * as flDemoApi from '@/lib/fl-demo-api'
import * as interviewsApi from '@/lib/interviews-api'
import * as prepApi from '@/lib/prep-api'
import * as resumesApi from '@/lib/resumes-api'
import * as storiesApi from '@/lib/stories-api'
import { InterviewDebriefPage } from '@/pages/interviews/InterviewDebriefPage'
import { InterviewDetailPage } from '@/pages/interviews/InterviewDetailPage'
import { InterviewFormPage } from '@/pages/interviews/InterviewFormPage'
import { InterviewsListPage } from '@/pages/interviews/InterviewsListPage'
import { MockInterviewPage } from '@/pages/prep/MockInterviewPage'
import { PrepPage } from '@/pages/prep/PrepPage'
import { QuestionBankPage } from '@/pages/prep/QuestionBankPage'
import { FederatedLearningDemoPage } from '@/pages/privacy/FederatedLearningDemoPage'
import { PrivacyPage } from '@/pages/privacy/PrivacyPage'
import { ResumeDetailPage } from '@/pages/resumes/ResumeDetailPage'
import { ResumeFormPage } from '@/pages/resumes/ResumeFormPage'
import { ResumesListPage } from '@/pages/resumes/ResumesListPage'
import { StoriesListPage } from '@/pages/stories/StoriesListPage'
import { StoryDetailPage } from '@/pages/stories/StoryDetailPage'
import { StoryFormPage } from '@/pages/stories/StoryFormPage'

function qc() {
  return new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
}

describe('pages batch 4c white-box coverage', () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.restoreAllMocks()
  })

  it('covers InterviewDebriefPage not-found, detail inputs, topic toggle, and draft save', async () => {
    vi.spyOn(interviewsApi, 'getInterview')
      .mockRejectedValueOnce(new Error('404'))
      .mockResolvedValue({
        id: 'i1',
        application_id: 'a1',
        company: { id: 'c1', name: 'Acme', website: null, industry: null },
        job_title: 'SWE',
        round_number: 1,
        round_type: 'TECHNICAL',
        scheduled_at: null,
        completed_at: null,
        mode: 'video',
        outcome: 'pending',
        duration_minutes: 45,
        interviewer_name: 'Priya',
        notes: 'Notes',
        has_feedback: false,
      } as never)
    const fbSpy = vi
      .spyOn(interviewsApi, 'getInterviewFeedbackOrNull')
      .mockResolvedValueOnce(null)
      .mockResolvedValueOnce({
        id: 'f1',
        interview_id: 'i1',
        self_rating: 4,
        what_went_well: 'Good clarity',
        what_went_poorly: null,
        improvement_areas: 'Came up: Algorithms',
        external_feedback: null,
        is_draft: true,
        submitted_at: null,
        created_at: '2026-01-01T00:00:00Z',
        updated_at: '2026-01-01T00:00:00Z',
      })
    const upsertSpy = vi.spyOn(interviewsApi, 'upsertInterviewFeedback').mockResolvedValue({
      id: 'f1',
      interview_id: 'i1',
      self_rating: 3,
      what_went_well: 'Okay',
      what_went_poorly: 'Timing',
      improvement_areas: 'Practice speed',
      external_feedback: null,
      is_draft: true,
      submitted_at: null,
      created_at: '2026-01-01T00:00:00Z',
      updated_at: '2026-01-01T00:00:00Z',
    })

    const { unmount } = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/interviews/i1/debrief']}>
          <Routes>
            <Route path="/interviews/:id/debrief" element={<InterviewDebriefPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('Interview not found')).toBeInTheDocument())

    unmount()
    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/interviews/i1/debrief']}>
          <Routes>
            <Route path="/interviews/:id/debrief" element={<InterviewDebriefPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('Draft in progress')).toBeInTheDocument())
    fireEvent.change(screen.getByLabelText('What went well?'), { target: { value: 'Okay' } })
    fireEvent.change(screen.getByLabelText('What went poorly?'), { target: { value: 'Timing' } })
    fireEvent.change(screen.getByLabelText('What would you improve next time?'), { target: { value: 'Practice speed' } })
    fireEvent.click(screen.getByRole('button', { name: 'Complexity' }))
    fireEvent.click(screen.getByRole('button', { name: 'Save draft' }))
    await waitFor(() => expect(upsertSpy).toHaveBeenCalled())
    expect(fbSpy).toHaveBeenCalled()
  })

  it('covers InterviewDetailPage loading, not-found, outcome change, inline question add/delete, and interview delete', async () => {
    vi.spyOn(interviewsApi, 'getInterview')
      .mockRejectedValueOnce(new Error('404'))
      .mockResolvedValue({
        id: 'i1',
        application_id: 'a1',
        company: { id: 'c1', name: 'Acme', website: null, industry: null },
        job_title: 'SWE',
        round_number: 2,
        round_type: 'SYSTEM_DESIGN',
        scheduled_at: '2026-02-01T10:00:00Z',
        completed_at: null,
        mode: 'video',
        outcome: 'pending',
        duration_minutes: 60,
        interviewer_name: 'Sam',
        notes: 'Bring diagram',
        has_feedback: true,
      } as never)
    vi.spyOn(interviewsApi, 'listInterviewQuestions').mockResolvedValue([
      {
        id: 'iq1',
        interview_id: 'i1',
        question_text: 'Design Twitter',
        category: 'system_design',
        difficulty: 'hard',
        topic_id: 't1',
        topic_name: 'Scaling',
        self_rating: 4,
        linked_question_id: null,
        created_at: '2026-01-01T00:00:00Z',
      } as never,
    ])
    const updSpy = vi.spyOn(interviewsApi, 'updateInterview').mockResolvedValue({} as never)
    const addQSpy = vi.spyOn(interviewsApi, 'addInterviewQuestion').mockResolvedValue({ id: 'iq2' } as never)
    const delQSpy = vi.spyOn(interviewsApi, 'deleteInterviewQuestion').mockResolvedValue(undefined)
    const delSpy = vi.spyOn(interviewsApi, 'deleteInterview').mockResolvedValue(undefined)

    const { unmount } = render(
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
    await waitFor(() => expect(screen.getByText('Interview not found')).toBeInTheDocument())

    unmount()
    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/interviews/i1']}>
            <Routes>
              <Route path="/interviews/:id" element={<InterviewDetailPage />} />
              <Route path="/interviews" element={<div>Interviews home</div>} />
            </Routes>
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('Design Twitter')).toBeInTheDocument())

    // Empty question submit no-op then real add
    const qBox = screen.getByPlaceholderText(/what were you asked/i)
    fireEvent.submit(qBox.closest('form')!)
    fireEvent.change(qBox, { target: { value: 'Design URL shortener' } })
    fireEvent.click(screen.getByRole('button', { name: 'Add question' }))
    await waitFor(() => expect(addQSpy).toHaveBeenCalled())

    // Change outcome
    fireEvent.click(screen.getAllByRole('combobox')[0]!)
    fireEvent.click(await screen.findByText('passed'))
    await waitFor(() => expect(updSpy).toHaveBeenCalledWith('i1', { outcome: 'passed' }))

    // Delete question & interview
    fireEvent.click(screen.getByRole('button', { name: 'Delete question' }))
    await waitFor(() => expect(delQSpy).toHaveBeenCalledWith('iq1'))

    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))
    const deletes = screen.getAllByRole('button', { name: 'Delete' })
    fireEvent.click(deletes[deletes.length - 1]!)
    await waitFor(() => expect(delSpy).toHaveBeenCalledWith('i1'))
  })

  it('covers InterviewFormPage edit loading/error/submit and InterviewsListPage error/row click/debrief link', async () => {
    vi.spyOn(appsApi, 'listApplications').mockResolvedValue({ items: [], page: 0, size: 100, total: 0 } as never)
    vi.spyOn(interviewsApi, 'getInterview')
      .mockRejectedValueOnce(new Error('404'))
      .mockResolvedValue({
        id: 'i1',
        application_id: 'a1',
        company: { id: 'c1', name: 'Acme', website: null, industry: null },
        job_title: 'SWE',
        round_number: 2,
        round_type: 'TECHNICAL',
        scheduled_at: '2026-02-01T10:00:00Z',
        mode: 'video',
        duration_minutes: 45,
        interviewer_name: 'Ana',
        notes: 'Notes',
      } as never)
    const updSpy = vi
      .spyOn(interviewsApi, 'updateInterview')
      .mockRejectedValueOnce(new Error('network'))
      .mockResolvedValueOnce({ id: 'i1', application_id: 'a1' } as never)

    const { unmount } = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/interviews/i1/edit']}>
          <Routes>
            <Route path="/interviews/:id/edit" element={<InterviewFormPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText("Couldn't load this interview")).toBeInTheDocument())

    unmount()
    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/interviews/i1/edit']}>
          <Routes>
            <Route path="/interviews/:id/edit" element={<InterviewFormPage />} />
            <Route path="/interviews/:id" element={<div>Interview detail</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByLabelText('Interviewer name')).toHaveValue('Ana'))
    fireEvent.change(screen.getByLabelText('Duration (minutes)'), { target: { value: '60' } })
    fireEvent.change(screen.getByLabelText('Notes'), { target: { value: 'New notes' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Something went wrong'))
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(updSpy).toHaveBeenCalledTimes(2))

    // InterviewsListPage error + retry + Start debrief click
    vi.spyOn(interviewsApi, 'listInterviews')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValue({
        items: [
          {
            id: 'i1',
            application_id: 'a1',
            company_name: 'Acme',
            job_title: 'SWE',
            round_number: 1,
            round_type: 'TECHNICAL',
            scheduled_at: '2026-02-01T10:00:00Z',
            completed_at: null,
            mode: 'video',
            outcome: 'pending',
            has_feedback: false,
            created_at: '2026-01-01T00:00:00Z',
          },
        ],
        page: 0,
        size: 50,
        total: 1,
      } as never)

    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <InterviewsListPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getAllByRole('button', { name: 'Try again' }).length).toBeGreaterThanOrEqual(1))
    fireEvent.click(screen.getAllByRole('button', { name: 'Try again' })[0]!)
    await waitFor(() => expect(screen.getAllByRole('button', { name: 'Start debrief' }).length).toBeGreaterThanOrEqual(1))
    fireEvent.click(screen.getAllByRole('button', { name: 'Start debrief' })[0]!)
  })

  it('covers MockInterviewPage error/empty/timer, PrepPage error/create/toggle/delete/topic, QuestionBankPage filters/history/practise', async () => {
    vi.spyOn(prepApi, 'getMockInterview')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValueOnce({ questions: [] })
      .mockResolvedValueOnce({
        questions: [
          { question_id: 'q1', question_text: 'Two Sum', topic_id: 't1', topic_name: 'Arrays', difficulty: 'easy', mastery_score: 0.4, reason: 'Due' },
        ],
      })
    vi.spyOn(prepApi, 'recordPracticeAttempt')
      .mockRejectedValueOnce(new Error('save fail'))
      .mockResolvedValueOnce({ id: 'pa1' } as never)

    const { unmount } = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <MockInterviewPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.change(screen.getByLabelText(/number of questions/i), { target: { value: '3' } })
    fireEvent.change(screen.getByLabelText(/minutes per question/i), { target: { value: '5' } })
    fireEvent.click(screen.getByRole('button', { name: 'Start' }))
    await waitFor(() => expect(screen.getByText(/Could not load the questions/i)).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Start' }))
    await waitFor(() => expect(screen.getByText('No questions available')).toBeInTheDocument())

    unmount()
    vi.useFakeTimers()
    const m2 = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <MockInterviewPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    fireEvent.change(screen.getByLabelText(/number of questions/i), { target: { value: '3' } })
    fireEvent.change(screen.getByLabelText(/minutes per question/i), { target: { value: '1' } })
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'Start' }))
    })
    expect(screen.getByText('Two Sum')).toBeInTheDocument()
    act(() => vi.advanceTimersByTime(62000))
    expect(screen.getByText('Time is up')).toBeInTheDocument()
    vi.useRealTimers()

    fireEvent.click(screen.getByRole('button', { name: /3\s*Partly/i }))
    fireEvent.click(screen.getByRole('button', { name: 'Finish' }))
    await waitFor(() => expect(screen.getByText(/Could not save this answer/i)).toBeInTheDocument())
    m2.unmount()

    // PrepPage errors, toggle, delete, topic click, create task dialog
    vi.spyOn(prepApi, 'getPreparationProgress').mockResolvedValue({
      categories: [],
      topics: [{ topic_id: 't1', topic_name: 'Arrays', slug: 'arrays', category: 'dsa', mastery_score: 0.8, observation_count: 1, sufficient_evidence: true }],
    })
    vi.spyOn(prepApi, 'listTopics').mockResolvedValue([{ id: 't1', name: 'Arrays', slug: 'arrays', category: 'dsa' } as never])
    vi.spyOn(prepApi, 'listPreparationTasks')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValueOnce([
        { id: 'pt1', topic_id: 't1', topic_name: 'Arrays', title: 'Overdue Task', description: null, due_date: '2020-01-01', estimated_effort_minutes: null, status: 'open', completed_at: null, created_at: '2026-01-01T00:00:00Z', updated_at: '2026-01-01T00:00:00Z' },
      ])
    const updTask = vi.spyOn(prepApi, 'updatePreparationTask').mockResolvedValue({} as never)
    const delTask = vi.spyOn(prepApi, 'deletePreparationTask').mockResolvedValue(undefined)
    vi.spyOn(prepApi, 'createPreparationTask').mockResolvedValue({ id: 'pt2' } as never)
    vi.spyOn(prepApi, 'getReviewQueue').mockResolvedValue({ as_of: '2026-01-01', items: [] })

    const prepView = render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter>
            <PrepPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText("Couldn't load your tasks")).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByText('Overdue Task')).toBeInTheDocument())
    expect(screen.getAllByText('Overdue').length).toBeGreaterThanOrEqual(1)

    fireEvent.click(screen.getByRole('button', { name: /Arrays/i }))
    expect(screen.getByText(/1 observation so far/i)).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Mark as completed' }))
    await waitFor(() => expect(updTask).toHaveBeenCalledWith('pt1', { status: 'completed' }))
    fireEvent.click(screen.getByRole('button', { name: 'Delete task' }))
    await waitFor(() => expect(delTask).toHaveBeenCalledWith('pt1'))
    prepView.unmount()

    // QuestionBankPage empty match, search, filter, practise query param, history error
    vi.spyOn(prepApi, 'getQuestion').mockResolvedValue({
      id: 'q1', topic_id: 't1', topic_name: 'Arrays', question_text: 'Two Sum', category: 'dsa', difficulty: 'easy', is_system: false, source_question_id: null, created_at: '2026-01-01T00:00:00Z', updated_at: '2026-01-01T00:00:00Z',
    })
    vi.spyOn(prepApi, 'listQuestions').mockResolvedValue({ items: [], page: 0, size: 20, total: 0 } as never)
    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/prep/questions?practise=q1&topic_id=t1']}>
            <QuestionBankPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('Log an attempt')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    fireEvent.change(screen.getByLabelText('Search questions'), { target: { value: 'graph' } })
    fireEvent.change(screen.getByLabelText('Topic'), { target: { value: 't1' } })
    fireEvent.change(screen.getByLabelText('Category'), { target: { value: 'dsa' } })
    fireEvent.change(screen.getByLabelText('Difficulty'), { target: { value: 'easy' } })
    await waitFor(() => expect(screen.getByRole('button', { name: 'Clear filters' })).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Clear filters' }))
  })

  it('covers FederatedLearningDemoPage & PrivacyPage error states', async () => {
    vi.spyOn(flDemoApi, 'getFlDemoStatus')
      .mockRejectedValueOnce(new ApiError(404, 'Not found'))
      .mockResolvedValueOnce({ available: false, rounds: [] } as never)
      .mockResolvedValueOnce({
        available: true,
        synthetic_clients: 1,
        opted_in: true,
        your_rated_rounds: 0,
        minimum_rated_rounds: 3,
        central_ceiling: 0.78,
        your_predicted_confidence: 0.65,
        noise_levels: [0.5, 1],
        model: { version: 1, round_number: 1, participant_count: 4, check_accuracy: 0.7, weights: [{ feature: 'bias', value: 0.2 }] },
        versions: [{ version: 1, check_accuracy: 0.7 }],
        rounds: [
          { round_number: 1, created_at: '2026-01-01T10:00:00Z', accepted: false, reason: 'round 1 refused: too small', cohort_size: 1, sat_out_count: 1, noise_multiplier: null, model_version: null, check_accuracy: null },
        ],
      } as never)

    const { unmount } = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <FederatedLearningDemoPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('This page only exists in the dev profile')).toBeInTheDocument())

    unmount()
    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <FederatedLearningDemoPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('The federated learning service is not running')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByText(/sit out/i)).toBeInTheDocument())
    fireEvent.change(screen.getByLabelText('Noise'), { target: { value: '0.5' } })

    // PrivacyPage schema error + ledger error + retries
    vi.spyOn(flApi, 'getFlConsent').mockResolvedValue({ opted_in: true })
    vi.spyOn(flApi, 'getFlSchema').mockRejectedValueOnce(new Error('fail'))
    vi.spyOn(flApi, 'listPrivacyLedger').mockRejectedValueOnce(new Error('fail'))
    render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter>
            <PrivacyPage />
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText("Couldn't load the feature schema")).toBeInTheDocument())
    for (const btn of screen.getAllByRole('button', { name: 'Try again' })) {
      fireEvent.click(btn)
    }
  })

  it('covers ResumeDetailPage, ResumeFormPage, ResumesListPage, StoriesListPage, StoryDetailPage, StoryFormPage', async () => {
    const resumeObj = {
      id: 'r1',
      name: 'Backend CV',
      version_label: 'v2',
      target_role: 'Backend Engineer',
      summary: 'Go and Java',
      is_default: true,
      has_file: true,
      file_original_name: 'cv.pdf',
      file_size_bytes: 512,
      created_at: '2026-01-01T00:00:00Z',
    }
    vi.spyOn(resumesApi, 'getResume')
      .mockRejectedValueOnce(new Error('404'))
      .mockResolvedValue(resumeObj as never)
    vi.spyOn(resumesApi, 'uploadResumeFile').mockRejectedValueOnce(new Error('upload err')).mockResolvedValueOnce(resumeObj as never)
    vi.spyOn(resumesApi, 'downloadResumeFile').mockResolvedValueOnce({ blob: new Blob(['pdf']), filename: 'cv.pdf' })
    vi.spyOn(resumesApi, 'cloneResume').mockResolvedValueOnce({ id: 'r2' } as never)
    vi.spyOn(resumesApi, 'deleteResume').mockResolvedValueOnce(undefined)
    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:cv')
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {})
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})

    const { unmount } = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/resumes/r1']}>
          <Routes>
            <Route path="/resumes/:id" element={<ResumeDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('Resume not found')).toBeInTheDocument())

    unmount()
    const { unmount: u2 } = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/resumes/r1']}>
          <Routes>
            <Route path="/resumes/:id" element={<ResumeDetailPage />} />
            <Route path="/resumes" element={<div>Resumes home</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('Backend CV')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Download' }))
    fireEvent.change(screen.getByTestId('upload-dropzone-input'), { target: { files: [new File(['x'], 'a.pdf')] } })
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Upload failed'))
    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))
    const delResBtns = screen.getAllByRole('button', { name: 'Delete' })
    fireEvent.click(delResBtns[delResBtns.length - 1]!)
    u2()

    // ResumeFormPage create + validation + edit
    vi.spyOn(resumesApi, 'createResume').mockRejectedValueOnce(new ApiError(400, 'Bad')).mockResolvedValueOnce(resumeObj as never)
    const rForm = render(
      <QueryClientProvider client={qc()}>
        <ToastProvider>
          <MemoryRouter initialEntries={['/resumes/new']}>
            <Routes>
              <Route path="/resumes/new" element={<ResumeFormPage />} />
              <Route path="/resumes/:id" element={<div>Created resume</div>} />
            </Routes>
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.click(screen.getByRole('button', { name: 'Create resume' }))
    expect(screen.getByText('Name is required.')).toBeInTheDocument()
    fireEvent.change(screen.getByLabelText('Name'), { target: { value: 'ML CV' } })
    fireEvent.click(screen.getByRole('button', { name: 'Create resume' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Bad'))
    rForm.unmount()

    // ResumesListPage error + sort + pagination + row click
    vi.spyOn(resumesApi, 'listResumes')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValue({
        items: [resumeObj],
        page: 0,
        size: 25,
        total: 50,
      } as never)
    const rList = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/resumes']}>
          <Routes>
            <Route path="/resumes" element={<ResumesListPage />} />
            <Route path="/resumes/:id" element={<div>Row clicked</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText("Couldn't load your resumes")).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByText('Backend CV')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Name' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Next' }))
    fireEvent.click(await screen.findByText('Backend CV'))
    rList.unmount()

    // StoriesListPage error + StoryDetailPage not found & delete + StoryFormPage edit
    vi.spyOn(storiesApi, 'listStories').mockRejectedValueOnce(new Error('fail'))
    const sList = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter>
          <StoriesListPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText("Couldn't load your stories")).toBeInTheDocument())
    sList.unmount()

    vi.spyOn(storiesApi, 'getStory')
      .mockRejectedValueOnce(new Error('404'))
      .mockResolvedValue({
        id: 'st1',
        title: 'Migration',
        situation: 'Old DB',
        task: 'Migrate',
        action: null,
        result: null,
        competencies: ['ownership'],
        interview_id: 'i1',
        created_at: '2026-01-01T00:00:00Z',
        updated_at: '2026-01-01T00:00:00Z',
      } as never)
    vi.spyOn(storiesApi, 'deleteStory').mockResolvedValue(undefined)
    const { unmount: u3 } = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/stories/st1']}>
          <Routes>
            <Route path="/stories/:id" element={<StoryDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('Story not found')).toBeInTheDocument())
    u3()

    const sDet = render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/stories/st1']}>
          <Routes>
            <Route path="/stories/:id" element={<StoryDetailPage />} />
            <Route path="/stories" element={<div>Stories home</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByText('Migration')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))
    const stDel = screen.getAllByRole('button', { name: 'Delete' })
    fireEvent.click(stDel[stDel.length - 1]!)
    sDet.unmount()

    vi.spyOn(storiesApi, 'updateStory').mockRejectedValueOnce(new Error('fail'))
    render(
      <QueryClientProvider client={qc()}>
        <MemoryRouter initialEntries={['/stories/st1/edit']}>
          <Routes>
            <Route path="/stories/:id/edit" element={<StoryFormPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    )
    await waitFor(() => expect(screen.getByLabelText('Title')).toHaveValue('Migration'))
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(screen.getByText('Something went wrong. Please try again.')).toBeInTheDocument())
  })
})
