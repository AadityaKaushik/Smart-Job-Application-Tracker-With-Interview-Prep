import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { apiFetch, apiFetchBlob, ApiError, SESSION_EXPIRED_EVENT } from '@/lib/api-client'
import * as apiClient from '@/lib/api-client'
import {
  clearTokens,
  getAccessToken,
  getRefreshToken,
  setTokens,
} from '@/lib/auth-storage'
import {
  aiKeys,
  createContactDraft,
  createCoverLetterDraft,
  createEmailDraft,
  createPrepSummary,
  getAiStatus,
  getPrepPack,
  getResumeMatch,
} from '@/lib/ai-api'
import {
  getConversionRates,
  getFunnel,
  getRejectionDistribution,
  getTimeline,
} from '@/lib/analytics-api'
import {
  attachResumeToApplication,
  changeApplicationStatus,
  createApplication,
  deleteApplication,
  getApplication,
  listApplications,
  listStalledApplications,
  updateApplication,
} from '@/lib/applications-api'
import { importApplicationsCsv } from '@/lib/applications-import-api'
import {
  confirmEmailVerification,
  confirmPasswordReset,
  listOAuthProviders,
  loginRequest,
  logoutRequest,
  registerRequest,
  requestEmailVerification,
  requestPasswordReset,
} from '@/lib/auth-api'
import {
  addCompanyNote,
  companyKeys,
  deleteCompanyNote,
  getCompany,
  listCompanies,
  updateCompany,
} from '@/lib/companies-api'
import {
  contactKeys,
  createContact,
  deleteContact,
  listContacts,
  markContactContacted,
  updateContact,
} from '@/lib/contacts-api'
import {
  createContribution,
  directoryKeys,
  getDirectoryCompany,
  listDirectoryCompanies,
  listMyContributions,
  withdrawContribution,
} from '@/lib/directory-api'
import { getFlConsent, getFlSchema, listPrivacyLedger, optInFl, optOutFl } from '@/lib/fl-api'
import {
  featureLabel,
  getFlDemoStatus,
  resetFlDemo,
  runFlDemoRound,
  setSyntheticClients,
} from '@/lib/fl-demo-api'
import { deleteGoal, getActivity, listGoals, setGoal } from '@/lib/goals-api'
import {
  addInterviewQuestion,
  createInterview,
  deleteInterview,
  deleteInterviewQuestion,
  getInterview,
  getInterviewFeedbackOrNull,
  listInterviewQuestions,
  listInterviews,
  saveInterviewQuestionToBank,
  updateInterview,
  upsertInterviewFeedback,
} from '@/lib/interviews-api'
import {
  getUnreadNotificationCount,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  notificationHref,
  notificationKeys,
} from '@/lib/notifications-api'
import { countdownLabel, createOffer, deleteOffer, listOffers, updateOffer } from '@/lib/offers-api'
import {
  createPreparationTask,
  deletePreparationTask,
  getMockInterview,
  getPreparationProgress,
  getQuestion,
  getReadiness,
  getReviewQueue,
  listPracticeAttempts,
  listPreparationTasks,
  listQuestions,
  listTopics,
  recordPracticeAttempt,
  updatePreparationTask,
} from '@/lib/prep-api'
import {
  acceptRecommendation,
  dismissRecommendation,
  listHandledRecommendations,
  listRecommendations,
  restoreRecommendation,
  snoozeRecommendation,
} from '@/lib/recommendations-api'
import {
  addResumeSection,
  cloneResume,
  createResume,
  deleteResume,
  deleteResumeSection,
  downloadResumeFile,
  exportResumePdf,
  getResume,
  listResumes,
  listResumeSections,
  reorderResumeSections,
  updateResume,
  updateResumeSection,
  uploadResumeFile,
} from '@/lib/resumes-api'
import { getSampleData, loadSampleData, removeSampleData } from '@/lib/sample-data-api'
import { createStory, deleteStory, firstLine, getStory, listStories, storyKeys, updateStory } from '@/lib/stories-api'
import {
  changeMyPassword,
  completeOnboarding,
  deleteMyAccount,
  exportMyData,
  exportReportFile,
  getMyProfile,
  updateMyProfile,
} from '@/lib/users-api'

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('auth-storage edge cases', () => {
  afterEach(() => {
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('returns null on corrupted JSON and tolerates storage errors', () => {
    localStorage.setItem('cohort.auth.tokens', '{bad-json')
    expect(getAccessToken()).toBeNull()
    expect(getRefreshToken()).toBeNull()

    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('quota')
    })
    vi.spyOn(Storage.prototype, 'removeItem').mockImplementation(() => {
      throw new Error('blocked')
    })
    expect(() => setTokens('a', 'r')).not.toThrow()
    expect(() => clearTokens()).not.toThrow()
  })
})

describe('api-client full branches', () => {
  beforeEach(() => {
    clearTokens()
  })

  afterEach(() => {
    clearTokens()
    vi.restoreAllMocks()
  })

  it('handles 204 No Content, FormData bodies, non-JSON error responses, and missing refresh token', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(new Response(null, { status: 204 }))
    await expect(apiFetch('/empty')).resolves.toBeUndefined()

    const fd = new FormData()
    fd.append('x', '1')
    fetchMock.mockResolvedValueOnce(new Response('bad-json', { status: 500 }))
    await expect(apiFetch('/upload', { method: 'POST', body: fd })).rejects.toMatchObject({
      status: 500,
      message: 'Something went wrong. Please try again.',
    })
    const uploadHeaders = fetchMock.mock.calls[1]![1]?.headers as Record<string, string>
    expect(uploadHeaders['Content-Type']).toBeUndefined()

    const listener = vi.fn()
    window.addEventListener(SESSION_EXPIRED_EVENT, listener)
    fetchMock.mockResolvedValueOnce(jsonResponse({}, 401))
    await expect(apiFetch('/needs-auth')).rejects.toMatchObject({ code: 'SESSION_EXPIRED' })
    expect(listener).toHaveBeenCalledOnce()
    window.removeEventListener(SESSION_EXPIRED_EVENT, listener)
  })

  it('handles network error during token refresh', async () => {
    setTokens('expired', 'refresh-1')
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      if (String(input).endsWith('/auth/refresh')) {
        throw new Error('offline')
      }
      return jsonResponse({}, 401)
    })

    await expect(apiFetch('/applications')).rejects.toMatchObject({ status: 401, code: 'SESSION_EXPIRED' })
  })

  it('fetches blobs with quoted, UTF-8*, and missing Content-Disposition, plus error handling', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch')

    fetchMock.mockResolvedValueOnce(
      new Response('pdf-bytes', {
        status: 200,
        headers: { 'Content-Disposition': 'attachment; filename="resume%20final.pdf"' },
      }),
    )
    const r1 = await apiFetchBlob('/resumes/1/export')
    expect(r1.filename).toBe('resume final.pdf')
    expect(r1.blob.constructor.name).toBe('Blob')
    await expect(r1.blob.text()).resolves.toBe('pdf-bytes')

    fetchMock.mockResolvedValueOnce(new Response('csv-bytes', { status: 200 }))
    const r2 = await apiFetchBlob('/users/me/export', { method: 'GET' })
    expect(r2.filename).toBeNull()

    fetchMock.mockResolvedValueOnce(
      jsonResponse({ error: { code: 'NOT_FOUND', message: 'Missing file' } }, 404),
    )
    await expect(apiFetchBlob('/resumes/2/export')).rejects.toMatchObject({
      status: 404,
      code: 'NOT_FOUND',
      message: 'Missing file',
    })

    fetchMock.mockResolvedValueOnce(new Response('server broke', { status: 502 }))
    await expect(apiFetchBlob('/resumes/3/export')).rejects.toMatchObject({
      status: 502,
      message: 'Something went wrong. Please try again.',
    })
  })
})

describe('API modules', () => {
  let fetchSpy: ReturnType<typeof vi.spyOn>
  let blobSpy: ReturnType<typeof vi.spyOn>

  beforeEach(() => {
    fetchSpy = vi.spyOn(apiClient, 'apiFetch').mockResolvedValue({ ok: true } as never)
    blobSpy = vi
      .spyOn(apiClient, 'apiFetchBlob')
      .mockResolvedValue({ blob: new Blob(['data']), filename: 'file.pdf' })
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('covers ai-api', async () => {
    expect(aiKeys.match('app-1')).toEqual(['ai', 'match', 'app-1'])
    expect(aiKeys.prepPack('int-1')).toEqual(['ai', 'prep-pack', 'int-1'])
    await getAiStatus()
    await getResumeMatch('app-1')
    await createCoverLetterDraft('app-1')
    await getPrepPack('int-1')
    await createPrepSummary('int-1')
    await createEmailDraft('app-1', 'thank_you', 'int-1')
    await createContactDraft('c-1', 'reconnect')
    expect(fetchSpy).toHaveBeenCalledTimes(7)
  })

  it('covers analytics-api', async () => {
    await getFunnel()
    await getConversionRates()
    await getTimeline()
    await getTimeline({ from: '2026-01-01', to: '2026-02-01' })
    await getRejectionDistribution()
    expect(fetchSpy).toHaveBeenCalledWith('/analytics/timeline')
    expect(fetchSpy).toHaveBeenCalledWith('/analytics/timeline?from=2026-01-01&to=2026-02-01')
  })

  it('covers applications-api & applications-import-api', async () => {
    await listApplications()
    await listApplications({
      page: 1,
      size: 25,
      sort: 'priority',
      direction: 'asc',
      status: 'APPLIED',
      priority: 'high',
      work_mode: 'remote',
      date_from: '2026-01-01',
      date_to: '2026-02-01',
      q: 'stripe',
    })
    await getApplication('a1')
    await createApplication({ company_name: 'Acme', job_title: 'SWE' })
    await updateApplication('a1', { company_name: 'Acme', job_title: 'Staff' })
    await deleteApplication('a1')
    await changeApplicationStatus('a1', { to_status: 'INTERVIEW', note: 'moving' })
    await attachResumeToApplication('a1', 'r1')
    await listStalledApplications()
    await importApplicationsCsv(new File(['a,b'], 'apps.csv'), true)
    expect(fetchSpy).toHaveBeenCalledWith('/applications/stalled')
  })

  it('covers auth-api', async () => {
    await registerRequest({ email: 'a@b.com', password: 'pw', display_name: 'A' })
    await loginRequest({ email: 'a@b.com', password: 'pw' })
    await logoutRequest('rt')
    await requestPasswordReset('a@b.com')
    await confirmPasswordReset({ email: 'a@b.com', code: '123456', new_password: 'new' })
    await requestEmailVerification('a@b.com')
    await confirmEmailVerification({ email: 'a@b.com', code: '123456' })
    fetchSpy.mockResolvedValueOnce({ providers: ['google', 'github'] } as never)
    expect(await listOAuthProviders()).toEqual(['google', 'github'])
  })

  it('covers companies-api, contacts-api & directory-api', async () => {
    expect(companyKeys.list('a')).toEqual(['companies', 'list', 'a'])
    expect(companyKeys.detail('c1')).toEqual(['companies', 'detail', 'c1'])
    expect(contactKeys.list('all')).toEqual(['contacts', 'list', 'all'])
    expect(directoryKeys.list('s')).toEqual(['directory', 'list', 's'])
    expect(directoryKeys.detail('s')).toEqual(['directory', 'detail', 's'])
    await listCompanies()
    await listCompanies('  acme ')
    await getCompany('c1')
    await updateCompany('c1', { website: 'https://acme.com' })
    await addCompanyNote('c1', 'note')
    await deleteCompanyNote('c1', 'n1')

    await listContacts()
    await listContacts('referred' as never)
    await createContact({ name: 'Ada', email: 'ada@acme.com' })
    await updateContact('ct1', { name: 'Ada' })
    await markContactContacted('ct1')
    await deleteContact('ct1')

    await listDirectoryCompanies()
    await listDirectoryCompanies('stripe')
    await getDirectoryCompany('stripe labs')
    await createContribution({
      company_slug: 'stripe',
      role_family: 'swe',
      outcome: 'offer',
      rounds: [],
    } as never)
    await listMyContributions()
    await withdrawContribution('con1')
    expect(fetchSpy).toHaveBeenCalledWith('/directory/companies/stripe%20labs')
  })

  it('covers fl-api, fl-demo-api & goals-api', async () => {
    await getFlSchema()
    await getFlConsent()
    await optInFl()
    await optOutFl()
    await listPrivacyLedger()

    await getFlDemoStatus()
    await setSyntheticClients(10)
    await setSyntheticClients(5, 99)
    await runFlDemoRound(1.2)
    await resetFlDemo()
    expect(featureLabel('dsa_questions')).toBe('dsa questions')

    await listGoals()
    await setGoal('applications', 5)
    await deleteGoal('g1')
    await getActivity()
    await getActivity(12)
  })

  it('covers interviews-api', async () => {
    await listInterviews()
    await listInterviews({
      application_id: 'a1',
      upcoming: true,
      round_type: 'TECHNICAL',
      page: 0,
      size: 10,
      sort: 'scheduled_at',
      direction: 'desc',
    })
    await getInterview('i1')
    await createInterview({ application_id: 'a1', round_type: 'TECHNICAL', round_number: 1 } as never)
    await updateInterview('i1', { round_number: 2 })
    await deleteInterview('i1')
    await listInterviewQuestions('i1')
    await addInterviewQuestion('i1', { question_text: 'Reverse list' } as never)
    await deleteInterviewQuestion('q1')
    await saveInterviewQuestionToBank('q1', 't1')
    await saveInterviewQuestionToBank('q1', null)

    fetchSpy.mockResolvedValueOnce({ rating: 4 } as never)
    expect(await getInterviewFeedbackOrNull('i1')).toEqual({ rating: 4 })

    fetchSpy.mockRejectedValueOnce(new ApiError(404, 'Not found'))
    expect(await getInterviewFeedbackOrNull('i1')).toBeNull()

    fetchSpy.mockRejectedValueOnce(new ApiError(500, 'Boom'))
    await expect(getInterviewFeedbackOrNull('i1')).rejects.toMatchObject({ status: 500 })

    fetchSpy.mockRejectedValueOnce(new Error('network'))
    await expect(getInterviewFeedbackOrNull('i1')).rejects.toThrow('network')

    await upsertInterviewFeedback('i1', { rating: 4, outcome_perceived: 'pass' } as never)
  })

  it('covers notifications-api & offers-api', async () => {
    expect(notificationKeys.list('unread', 10)).toEqual(['notifications', 'list', 'unread', 10])
    await listNotifications()
    await listNotifications({ status: 'unread', page: 0, size: 5 })
    await getUnreadNotificationCount()
    await markNotificationRead('n1')
    await markAllNotificationsRead()
    expect(
      notificationHref({
        type: 'cold_contact',
        related_entity_type: 'contact',
        related_entity_id: 'c1',
      }),
    ).toBe('/contacts')

    await listOffers()
    await createOffer({ application_id: 'a1', company_name: 'Acme', job_title: 'SWE' } as never)
    await updateOffer('o1', { company_name: 'Acme', job_title: 'SWE' } as never)
    await deleteOffer('o1')

    expect(countdownLabel({ days_remaining: null, status: 'accepted' })).toBe('Accepted')
    expect(countdownLabel({ days_remaining: null, status: 'declined' })).toBe('Declined')
    expect(countdownLabel({ days_remaining: null, status: 'pending' })).toBe('No deadline')
    expect(countdownLabel({ days_remaining: -1, status: 'pending' })).toBe('Deadline passed 1 day ago')
    expect(countdownLabel({ days_remaining: -3, status: 'pending' })).toBe('Deadline passed 3 days ago')
    expect(countdownLabel({ days_remaining: 0, status: 'pending' })).toBe('Reply today')
    expect(countdownLabel({ days_remaining: 1, status: 'pending' })).toBe('1 day left')
    expect(countdownLabel({ days_remaining: 4, status: 'pending' })).toBe('4 days left')
  })

  it('covers prep-api, recommendations-api, resumes-api, sample-data-api, stories-api, users-api', async () => {
    await listTopics()
    await listQuestions()
    await listQuestions({
      category: 'dsa',
      topic_id: 't1',
      difficulty: 'medium',
      is_system: true,
      q: 'tree',
      page: 1,
      size: 20,
    })
    await recordPracticeAttempt('q1', { status: 'solved' as never, confidence: 4 })
    await listPracticeAttempts('q1')
    await listPreparationTasks()
    await createPreparationTask({ title: 'Study graphs' } as never)
    await updatePreparationTask('pt1', { status: 'completed' })
    await deletePreparationTask('pt1')
    await getPreparationProgress()
    await getReadiness('a1')
    await getReviewQueue()
    await getMockInterview(5)
    await getQuestion('q1')

    await listRecommendations()
    await listRecommendations(true)
    await acceptRecommendation('r1')
    await snoozeRecommendation('r1')
    await dismissRecommendation('r1', 'Not relevant')
    await listHandledRecommendations()
    await restoreRecommendation('r1')

    await listResumes()
    await listResumes({ page: 0, size: 10, sort: 'updated_at' as never, direction: 'desc' })
    await getResume('res1')
    await createResume({ title: 'Backend' } as never)
    await updateResume('res1', { title: 'Staff Backend' } as never)
    await deleteResume('res1')
    await uploadResumeFile('res1', new File(['pdf'], 'cv.pdf'))
    await downloadResumeFile('res1')
    await cloneResume('res1')
    await listResumeSections('res1')
    await addResumeSection('res1', { section_type: 'project', title: 'Cohort' })
    await updateResumeSection('res1', 's1', { section_type: 'project', title: 'Cohort 2' })
    await deleteResumeSection('res1', 's1')
    await reorderResumeSections('res1', ['s2', 's1'])
    await exportResumePdf('res1')
    expect(blobSpy).toHaveBeenCalledTimes(2)

    await getSampleData()
    await loadSampleData()
    await removeSampleData()

    expect(storyKeys.list('all')).toEqual(['stories', 'list', 'all'])
    expect(storyKeys.detail('st1')).toEqual(['stories', 'detail', 'st1'])
    await listStories()
    await listStories('leadership')
    await getStory('st1')
    await createStory({ title: 'Scale', situation: 'S', task: 'T', action: 'A', result: 'R', competencies: ['ownership'] })
    await updateStory('st1', { title: 'Scale', situation: 'S', task: 'T', action: 'A', result: 'R', competencies: ['ownership'] })
    await deleteStory('st1')
    expect(firstLine(null)).toBe('')
    expect(firstLine('\n  hello world  \nnext')).toBe('hello world')

    await getMyProfile()
    await updateMyProfile({ display_name: 'Anshul' })
    await changeMyPassword({ current_password: 'old', new_password: 'new' })
    await exportMyData()
    fetchSpy.mockResolvedValueOnce({ id: 'rep-1' } as never)
    await exportReportFile({ report_type: 'applications', format: 'pdf' })
    await deleteMyAccount('DELETE')
    await completeOnboarding({ skip: true })
    expect(blobSpy).toHaveBeenCalledWith('/reports/rep-1/file')
  })
})
