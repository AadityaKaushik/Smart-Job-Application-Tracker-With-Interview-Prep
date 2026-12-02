import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { NotificationBell } from '@/components/notifications/NotificationBell'
import { NotificationItem } from '@/components/notifications/NotificationItem'
import * as notifApi from '@/lib/notifications-api'

describe('notifications components white-box coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('covers NotificationBell error state, refetch, and View all link', async () => {
    vi.spyOn(notifApi, 'getUnreadNotificationCount').mockResolvedValue({ unread_count: 1 })
    const listSpy = vi
      .spyOn(notifApi, 'listNotifications')
      .mockRejectedValueOnce(new Error('network'))
      .mockResolvedValueOnce({
        items: [],
        page: 0,
        size: 10,
        total_elements: 0,
        total_pages: 0,
      } as never)

    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })

    render(
      <QueryClientProvider client={client}>
        <MemoryRouter>
          <NotificationBell />
        </MemoryRouter>
      </QueryClientProvider>,
    )

    fireEvent.click(screen.getByRole('button', { name: /notifications/i }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent("We couldn't load your notifications"))

    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(listSpy).toHaveBeenCalledTimes(2))

    fireEvent.click(screen.getByRole('link', { name: 'View all notifications' }))
  })

  it('covers NotificationItem without href and unknown type fallback', () => {
    const onOpen = vi.fn()
    render(
      <MemoryRouter>
        <NotificationItem
          expanded
          onOpen={onOpen}
          notification={{
            id: 'n-null',
            type: 'unknown_type' as notifApi.NotificationType,
            title: 'Round updated',
            body: 'Details here',
            related_entity_type: null,
            related_entity_id: null,
            is_read: true,
            read_at: '2026-01-01T00:00:00Z',
            created_at: new Date().toISOString(),
          }}
        />
      </MemoryRouter>,
    )

    fireEvent.click(screen.getByRole('button', { name: /round updated/i }))
    expect(onOpen).toHaveBeenCalledOnce()
  })
})
