import { useEffect, useState } from 'react'
import { Button } from '@/components/ui/button'
import { OAUTH_PROVIDER_LABELS, listOAuthProviders, oauthStartUrl, type OAuthProvider } from '@/lib/auth-api'

function isKnownProvider(value: string): value is OAuthProvider {
  return value in OAUTH_PROVIDER_LABELS
}

/** "Continue with Google / GitHub / LinkedIn" for whichever providers the API has credentials for. Renders nothing when there are none. */
export function OAuthButtons() {
  const [providers, setProviders] = useState<OAuthProvider[]>([])

  useEffect(() => {
    let cancelled = false
    listOAuthProviders()
      .then((available) => {
        if (!cancelled) {
          setProviders(available.filter(isKnownProvider))
        }
      })
      .catch(() => undefined)
    return () => {
      cancelled = true
    }
  }, [])

  if (providers.length === 0) {
    return null
  }

  return (
    <div className="mt-5 space-y-3">
      <div className="flex items-center gap-3 text-xs uppercase tracking-wide text-muted-foreground" aria-hidden="true">
        <span className="h-px flex-1 bg-border" />
        or
        <span className="h-px flex-1 bg-border" />
      </div>
      {providers.map((provider) => (
        <Button key={provider} asChild variant="outline" size="xl" className="w-full">
          <a href={oauthStartUrl(provider)}>Continue with {OAUTH_PROVIDER_LABELS[provider]}</a>
        </Button>
      ))}
    </div>
  )
}
