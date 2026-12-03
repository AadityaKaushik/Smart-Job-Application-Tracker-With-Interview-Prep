import { afterEach, describe, expect, it, vi } from 'vitest'
import { act, render, screen } from '@testing-library/react'
import { buildActionQueue } from '@/lib/action-queue'
import { summariseActivity } from '@/lib/activity'
import { readTopics, withTopics } from '@/lib/debrief-topics'
import { breadcrumbsFor, pageTitleFor } from '@/lib/navigation'
import { isGuideSeen, markGuideSeen, resetAllGuides } from '@/lib/page-guide-state'
import { band, readinessLevel } from '@/lib/readiness'
import { textHints, textProblem } from '@/lib/text-quality'
import { clearTourDone, isTourDone, markTourDone, replayTour, TOUR_REPLAY_EVENT } from '@/lib/tour'
import { useInView } from '@/lib/use-in-view'
import { email, hasErrors, minLength, PASSWORD_HINT, passwordComplexity, positiveInteger, required, url, validate, cleanName } from '@/lib/validation'

describe('action-queue full branches', () => {
  it('handles null dates, null topic_names, and date sorting across types', () => {
    const queue = buildActionQueue({
      stalled: [],
      upcomingInterviews: [
        {
          id: 'u1',
          application_id: 'a1',
          company_name: 'NullOne',
          job_title: 'SWE',
          round_number: 1,
          round_type: 'TECHNICAL',
          scheduled_at: null,
          completed_at: null,
          mode: 'video',
          outcome: 'pending',
          has_feedback: false,
          created_at: '2026-01-01T00:00:00Z',
        },
        {
          id: 'u2',
          application_id: 'a2',
          company_name: 'Dated',
          job_title: 'SWE',
          round_number: 1,
          round_type: 'TECHNICAL',
          scheduled_at: '2026-02-10T10:00:00Z',
          completed_at: null,
          mode: 'video',
          outcome: 'pending',
          has_feedback: false,
          created_at: '2026-01-01T00:00:00Z',
        },
        {
          id: 'u0',
          application_id: 'a0',
          company_name: 'DatedZero',
          job_title: 'SWE',
          round_number: 1,
          round_type: 'TECHNICAL',
          scheduled_at: '2026-02-09T10:00:00Z',
          completed_at: null,
          mode: 'video',
          outcome: 'pending',
          has_feedback: false,
          created_at: '2026-01-01T00:00:00Z',
        },
        {
          id: 'u3',
          application_id: 'a3',
          company_name: 'NullTwo',
          job_title: 'SWE',
          round_number: 1,
          round_type: 'TECHNICAL',
          scheduled_at: null,
          completed_at: null,
          mode: 'video',
          outcome: 'pending',
          has_feedback: false,
          created_at: '2026-01-01T00:00:00Z',
        },
      ],
      missingDebriefs: [
        {
          id: 'd1',
          application_id: 'a1',
          company_name: 'Unscheduled',
          job_title: 'SWE',
          round_number: 1,
          round_type: 'HR',
          scheduled_at: null,
          completed_at: null,
          mode: 'phone',
          outcome: 'pending',
          has_feedback: false,
          created_at: '2026-01-01T00:00:00Z',
        },
      ],
      dueTasks: [
        {
          id: 't1',
          topic_id: null as unknown as string,
          topic_name: null,
          title: 'Task null both',
          description: null,
          due_date: null,
          estimated_effort_minutes: null,
          status: 'open',
          completed_at: null,
          created_at: '2026-01-01T00:00:00Z',
          updated_at: '2026-01-01T00:00:00Z',
        },
        {
          id: 't2',
          topic_id: null as unknown as string,
          topic_name: null,
          title: 'Task dated no topic',
          description: null,
          due_date: '2026-02-01',
          estimated_effort_minutes: null,
          status: 'open',
          completed_at: null,
          created_at: '2026-01-01T00:00:00Z',
          updated_at: '2026-01-01T00:00:00Z',
        },
      ],
    })

    expect(queue.find((x) => x.id === 'upcoming-u1')?.subtitle).toBe('Scheduled soon')
    expect(queue.find((x) => x.id === 'debrief-d1')?.subtitle).toBe('No debrief yet')
    expect(queue.find((x) => x.id === 'task-t1')?.subtitle).toBe('Prep task')
    expect(queue.find((x) => x.id === 'task-t2')?.subtitle).toContain('Prep task')
    expect(queue.findIndex((x) => x.id === 'upcoming-u2')).toBeLessThan(queue.findIndex((x) => x.id === 'upcoming-u1'))
  })
})

describe('activity full branches', () => {
  it('handles today active streak, completed and future interviews, and pending tasks', () => {
    const now = new Date('2026-03-10T12:00:00')
    const summary = summariseActivity(
      {
        applications: [
          {
            id: 'a1',
            company: { id: 'c1', name: 'Acme', website: null, industry: null },
            job_title: 'SWE',
            status: 'APPLIED',
            current_stage: 'APPLIED',
            days_in_stage: 0,
            date_applied: '2026-03-10',
            priority: null,
            archived: false,
            allowed_next_statuses: [],
            correction_statuses: [],
          },
        ],
        interviews: [
          {
            id: 'i1',
            application_id: 'a1',
            company_name: 'Acme',
            job_title: 'SWE',
            round_number: 1,
            round_type: 'TECHNICAL',
            scheduled_at: '2026-03-09T10:00:00',
            completed_at: null,
            mode: 'video',
            outcome: 'pending',
            has_feedback: false,
            created_at: '2026-03-01T00:00:00Z',
          },
          {
            id: 'i2',
            application_id: 'a1',
            company_name: 'Acme',
            job_title: 'SWE',
            round_number: 2,
            round_type: 'FINAL',
            scheduled_at: '2026-03-20T10:00:00',
            completed_at: null,
            mode: 'video',
            outcome: 'pending',
            has_feedback: false,
            created_at: '2026-03-01T00:00:00Z',
          },
          {
            id: 'i3',
            application_id: 'a1',
            company_name: 'Acme',
            job_title: 'SWE',
            round_number: 3,
            round_type: 'HR',
            scheduled_at: null,
            completed_at: null,
            mode: 'phone',
            outcome: 'pending',
            has_feedback: false,
            created_at: '2026-03-01T00:00:00Z',
          },
        ],
        tasks: [
          {
            id: 't1',
            topic_id: null as unknown as string,
            topic_name: null,
            title: 'Open task',
            description: null,
            due_date: null,
            estimated_effort_minutes: null,
            status: 'open',
            completed_at: null,
            created_at: '2026-03-01T00:00:00Z',
            updated_at: '2026-03-01T00:00:00Z',
          },
        ],
      },
      now,
    )

    expect(summary.streak).toBe(2)
    expect(summary.total).toBe(2)
  })
})

describe('debrief-topics, navigation, readiness, text-quality, storage states, validation', () => {
  afterEach(() => {
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('covers debrief-topics empty & null cases', () => {
    expect(withTopics('Came up: Arrays\nGood round', [])).toBe('Good round')
    expect(withTopics('Good round', ['Arrays'])).toBe('Good round\nCame up: Arrays')
    expect(readTopics(null)).toBeNull()
    expect(readTopics('Just notes')).toBeNull()
    expect(readTopics('Came up: Arrays, Graphs')).toEqual(['Arrays', 'Graphs'])
  })

  it('covers navigation unknown section & non-record page titles', () => {
    expect(breadcrumbsFor('/')).toEqual([{ label: 'Dashboard' }])
    expect(breadcrumbsFor('/unknown')).toEqual([{ label: 'Cohort' }])
    expect(breadcrumbsFor('/unknown/step/edit')).toEqual([
      { label: 'Cohort', path: '/unknown' },
      { label: 'Details', path: '/unknown/step' },
      { label: 'Edit' },
    ])
    expect(pageTitleFor('/')).toBe('Dashboard')
    expect(pageTitleFor('/applications/board')).toBe('Application board')
    expect(pageTitleFor('/unknown/sub')).toBe('Details')
    expect(pageTitleFor('/applications/new')).toBe('New application')
    expect(pageTitleFor('/applications/123/edit')).toBe('Edit application')
    expect(pageTitleFor('/applications/123')).toBe('Application details')
  })

  it('covers page-guide-state & tour storage errors', () => {
    markGuideSeen('u1', 'prep')
    expect(isGuideSeen('u1', 'prep')).toBe(true)
    resetAllGuides('u1')
    expect(isGuideSeen('u1', 'prep')).toBe(false)

    markTourDone('u1')
    expect(isTourDone('u1')).toBe(true)
    clearTourDone('u1')
    expect(isTourDone('u1')).toBe(false)

    const onReplay = vi.fn()
    window.addEventListener(TOUR_REPLAY_EVENT, onReplay)
    replayTour()
    expect(onReplay).toHaveBeenCalledOnce()
    window.removeEventListener(TOUR_REPLAY_EVENT, onReplay)

    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('denied')
    })
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('denied')
    })
    vi.spyOn(Storage.prototype, 'removeItem').mockImplementation(() => {
      throw new Error('denied')
    })

    expect(isGuideSeen('u1', 'prep')).toBe(true)
    expect(() => markGuideSeen('u1', 'prep')).not.toThrow()
    expect(() => resetAllGuides('u1')).not.toThrow()
    expect(isTourDone('u1')).toBe(false)
    expect(() => markTourDone('u1')).not.toThrow()
    expect(() => clearTourDone('u1')).not.toThrow()
  })

  it('covers readiness bands and edge scores', () => {
    expect(readinessLevel(0.9, false)).toBe(0)
    expect(readinessLevel(0.2, true)).toBe(1)
    expect(readinessLevel(0.5, true)).toBe(2)
    expect(readinessLevel(0.8, true)).toBe(3)
    expect(band(0.1).label).toBe('Needs work')
  })

  it('covers text-quality uncovered lines', () => {
    expect(textProblem('hello')).toBeNull()
    expect(textProblem('abc\u0001')).toEqual({
      code: 'CONTROL_CHARACTERS',
      message: 'This contains characters that cannot be saved. Remove them and try again.',
    })
    expect(textHints('   ', true)).toEqual([])
    expect(textHints('the and or but', false).map((h) => h.code)).toEqual(['STOPWORDS_ONLY'])
  })

  it('covers validation helpers and validate()', () => {
    expect(required('Name')('')).toBe('Name is required.')
    expect(required('Name')('ok')).toBeNull()
    expect(email('')).toBeNull()
    expect(email('a@b.com')).toBeNull()
    expect(email('bad-email')).toMatch(/valid email/)
    expect(minLength('Password', 8)('short')).toMatch(/at least 8/)
    expect(minLength('Password', 8)('longenough')).toBeNull()
    expect(url('')).toBeNull()
    expect(url('https://example.com')).toBeNull()
    expect(url('http://example.com')).toBeNull()
    expect(url('ftp://example.com')).toMatch(/http:\/\/ or https:\/\//)
    expect(url('not a url')).toMatch(/full link/)
    expect(positiveInteger('Goal')('')).toBeNull()
    expect(positiveInteger('Goal')('5')).toBeNull()
    expect(positiveInteger('Goal')('0')).toMatch(/above zero/)
    expect(positiveInteger('Goal')('abc')).toMatch(/above zero/)
    expect(cleanName('Company')('')).toBeNull()

    const errors = validate({ extra: 'ok' } as Record<'name' | 'extra', string>, {
      name: [required('Name'), minLength('Name', 3)],
      extra: undefined,
    })
    expect(errors).toEqual({ name: 'Name is required.' })
    expect(hasErrors(errors)).toBe(true)
    expect(hasErrors({})).toBe(false)

    expect(PASSWORD_HINT).toBe('At least 10 characters, with uppercase, lowercase, a digit, and a special character.')
    const complexityError = 'Password must include uppercase, lowercase, a digit, and a special character.'
    expect(passwordComplexity('Short1!')).toBe(complexityError)
    expect(passwordComplexity('UPPERCASE1!')).toBe(complexityError)
    expect(passwordComplexity('lowercase1!')).toBe(complexityError)
    expect(passwordComplexity('NoDigitsHere!')).toBe(complexityError)
    expect(passwordComplexity('NoSpecialChar1')).toBe(complexityError)
    expect(passwordComplexity('ValidPass1!')).toBeNull()
  })
})

describe('useInView hook', () => {
  afterEach(() => {
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
  })

  it('observes element, sets inView on intersection, and disconnects on unmount', () => {
    let observerCallback: IntersectionObserverCallback | undefined
    const observe = vi.fn()
    const disconnect = vi.fn()

    class MockIntersectionObserver {
      constructor(cb: IntersectionObserverCallback) {
        observerCallback = cb
      }
      observe = observe
      disconnect = disconnect
      unobserve = vi.fn()
      takeRecords = () => []
      root = null
      rootMargin = ''
      thresholds = []
    }

    vi.stubGlobal('IntersectionObserver', MockIntersectionObserver)
    vi.spyOn(window, 'matchMedia').mockReturnValue({
      matches: false,
      media: '',
      onchange: null,
      addEventListener: () => {},
      removeEventListener: () => {},
      addListener: () => {},
      removeListener: () => {},
      dispatchEvent: () => false,
    })

    function Probe() {
      const { ref, inView } = useInView<HTMLDivElement>(0.5)
      return <div ref={ref}>{inView ? 'visible' : 'hidden'}</div>
    }

    const { unmount } = render(<Probe />)
    expect(screen.getByText('hidden')).toBeInTheDocument()
    expect(observe).toHaveBeenCalledOnce()

    act(() => {
      observerCallback?.([{ isIntersecting: false } as IntersectionObserverEntry], {} as IntersectionObserver)
    })
    expect(screen.getByText('hidden')).toBeInTheDocument()

    act(() => {
      observerCallback?.([{ isIntersecting: true } as IntersectionObserverEntry], {} as IntersectionObserver)
    })
    expect(screen.getByText('visible')).toBeInTheDocument()
    expect(disconnect).toHaveBeenCalled()

    unmount()
  })
})
