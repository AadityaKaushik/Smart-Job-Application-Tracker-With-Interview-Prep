import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { DraftEditor } from '@/components/ai/DraftEditor'
import { EmailDraftPanel } from '@/components/ai/EmailDraftPanel'
import { ToastProvider } from '@/hooks/use-toast'
import * as aiApi from '@/lib/ai-api'

describe('AI components white-box coverage', () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.restoreAllMocks()
  })

  it('covers DraftEditor editing, clipboard copy success timer, and clipboard failure toast', async () => {
    const writeText = vi.fn().mockResolvedValueOnce(undefined).mockRejectedValueOnce(new Error('denied'))
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    })

    render(
      <ToastProvider>
        <DraftEditor
          label="Cover letter"
          draft={{ draft: 'Initial text', source: 'model', ai_available: true }}
          actions={(text) => <span>Len: {text.length}</span>}
        />
      </ToastProvider>,
    )

    const textarea = screen.getByLabelText('Cover letter')
    fireEvent.change(textarea, { target: { value: 'Updated text' } })
    expect(screen.getByText('Len: 12')).toBeInTheDocument()

    vi.useFakeTimers()
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'Copy' }))
    })
    expect(screen.getByRole('button', { name: 'Copied' })).toBeInTheDocument()
    act(() => {
      vi.advanceTimersByTime(2000)
    })
    expect(screen.getByRole('button', { name: 'Copy' })).toBeInTheDocument()
    vi.useRealTimers()

    // Clipboard error -> error toast
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'Copy' }))
    })
    expect(screen.getByText('Could not copy to the clipboard')).toBeInTheDocument()
  })

  it('covers EmailDraftPanel autoDraft, contactDraft mode, interview selector, error state, and subject editing/copy', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    })

    const appDraftSpy = vi.spyOn(aiApi, 'createEmailDraft').mockResolvedValue({
      kind: 'thank_you',
      subject: 'Thanks for today',
      body: 'Body line',
      source: 'template',
      ai_available: false,
    })
    const contactDraftSpy = vi.spyOn(aiApi, 'createContactDraft').mockRejectedValueOnce(new Error('fail'))

    const client = new QueryClient({
      defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
    })

    const { unmount } = render(
      <QueryClientProvider client={client}>
        <ToastProvider>
          <EmailDraftPanel
            applicationId="app-1"
            interviews={[{ id: 'int-1', round_number: 1, round_type: 'TECHNICAL' }]}
            autoDraft
          />
        </ToastProvider>
      </QueryClientProvider>,
    )

    await waitFor(() => expect(appDraftSpy).toHaveBeenCalledWith('app-1', 'thank_you', undefined))
    expect(screen.getByLabelText('Email subject')).toHaveValue('Thanks for today')

    fireEvent.change(screen.getByLabelText('Email subject'), { target: { value: 'Edited subject' } })
    fireEvent.click(screen.getByRole('button', { name: 'Copy subject' }))
    expect(writeText).toHaveBeenCalledWith('Edited subject')

    // Change interview and email kind
    fireEvent.change(screen.getByLabelText('Interview'), { target: { value: 'int-1' } })
    fireEvent.change(screen.getByLabelText('Email type'), { target: { value: 'follow_up' } })

    unmount()
    render(
      <QueryClientProvider client={client}>
        <ToastProvider>
          <EmailDraftPanel contactId="c-1" kinds={['reconnect']} />
        </ToastProvider>
      </QueryClientProvider>,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Create a draft' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Could not create a draft'))
    expect(contactDraftSpy).toHaveBeenCalledWith('c-1', 'reconnect')
  })
})
