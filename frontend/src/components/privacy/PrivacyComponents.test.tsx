import { fireEvent, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { FlAccuracyChart } from '@/components/privacy/FlAccuracyChart'
import { FlWeightsChart } from '@/components/privacy/FlWeightsChart'
import { PrivacyLedgerTable } from '@/components/privacy/PrivacyLedgerTable'
import { VectorInspector } from '@/components/privacy/VectorInspector'

vi.mock('recharts', async () => {
  const actual = await vi.importActual<typeof import('recharts')>('recharts')
  return {
    ...actual,
    Tooltip: (props: { formatter?: (value: unknown) => [string, string] }) => {
      const formatted = props.formatter ? props.formatter(72.5) : null
      return <div data-testid="recharts-tooltip-probe">{formatted ? formatted.join(':') : null}</div>
    },
  }
})

describe('privacy components white-box coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('covers FlAccuracyChart with ceiling present and null', () => {
    const { rerender } = render(
      <FlAccuracyChart
        versions={[
          { version: 0, check_accuracy: null },
          { version: 1, check_accuracy: 0.725 },
        ] as never}
        ceiling={0.78}
      />,
    )
    expect(screen.getByTestId('recharts-tooltip-probe')).toHaveTextContent('72.5%:Accuracy')

    rerender(<FlAccuracyChart versions={[]} ceiling={null} />)
  })

  it('covers FlWeightsChart mouseEnter/Leave, focus/blur, and zero weights message', () => {
    const { rerender } = render(
      <FlWeightsChart
        weights={[
          { feature: 'share_dsa_questions', value: 0.42 },
          { feature: 'hours_per_week', value: -0.15 },
        ]}
      />,
    )

    const items = screen.getAllByRole('listitem')
    fireEvent.mouseEnter(items[0]!)
    expect(screen.getByRole('tooltip')).toHaveTextContent('+0.420')
    fireEvent.mouseLeave(items[0]!)
    expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()

    fireEvent.focus(items[1]!)
    expect(screen.getByRole('tooltip')).toHaveTextContent('-0.150')
    fireEvent.blur(items[1]!)

    rerender(
      <FlWeightsChart
        weights={[
          { feature: 'f1', value: 0 },
          { feature: 'f2', value: 0 },
        ]}
      />,
    )
    expect(screen.getByText(/Every weight is 0/i)).toBeInTheDocument()
  })

  it('covers PrivacyLedgerTable mobile toggle and VectorInspector mismatched featureNames', () => {
    Object.defineProperty(window, 'innerWidth', { value: 400, configurable: true })
    vi.spyOn(window, 'matchMedia').mockReturnValue({
      matches: true,
      media: '(max-width: 767px)',
      onchange: null,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      addListener: vi.fn(),
      removeListener: vi.fn(),
      dispatchEvent: vi.fn(),
    } as unknown as MediaQueryList)

    render(
      <div>
        <PrivacyLedgerTable
          entries={[
            {
              id: 'e1',
              round_number: 1,
              schema_version: 1,
              pre_clip_norm: 1.0,
              post_clip_norm: 0.9,
              noise_multiplier: 1.1,
              cohort_size: 4,
              epsilon: 0.5,
              transmitted_vector: [0.25],
              created_at: '2026-01-01T00:00:00Z',
            },
          ]}
        />
        <VectorInspector vector={[0.5, 0.25]} featureNames={['only_one', 'two', 'three']} />
      </div>,
    )

    const expandBtn = screen.getByRole('button', { name: /expand vector for round 1/i })
    fireEvent.click(expandBtn)
    expect(screen.getByRole('button', { name: /collapse vector for round 1/i })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: /collapse vector for round 1/i }))

    expect(screen.getByText('[0]')).toBeInTheDocument()
  })
})
