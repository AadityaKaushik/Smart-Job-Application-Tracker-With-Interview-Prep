import { useEffect, useRef } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { AuthFrame, AuthIntro } from '@/components/layout/AuthFrame'
import { useAuth } from '@/hooks/use-auth'

/**
 * Where the API sends the browser after a provider sign-in: /oauth/callback#access_token=…&refresh_token=….
 * The tokens are kept in the URL fragment so they never reach a server log. They are stored, then the page is
 * replaced so they don't stay in the address bar or the history.
 */
export function OAuthCallbackPage() {
  const { completeOAuthSignIn } = useAuth()
  const navigate = useNavigate()
  const { hash } = useLocation()
  const handled = useRef(false)

  useEffect(() => {
    if (handled.current) {
      return
    }
    handled.current = true
    const params = new URLSearchParams(hash.replace(/^#/, ''))
    if (completeOAuthSignIn?.(params.get('access_token'), params.get('refresh_token'))) {
      navigate('/', { replace: true })
    } else {
      navigate('/login?oauth_error=failed', { replace: true })
    }
  }, [hash, completeOAuthSignIn, navigate])

  return (
    <AuthFrame>
      <AuthIntro title="Signing you in…" subtitle="One moment while we finish." />
    </AuthFrame>
  )
}
