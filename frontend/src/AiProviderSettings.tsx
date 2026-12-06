import { useCallback, useEffect, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'
import AiSetupWizard from './AiSetupWizard'

export interface AiModel {
  id: string
  label: string
}

export interface AiProvider {
  id: 'codex' | 'kimi'
  name: string
  installed: boolean
  authenticated: boolean | null
  state: 'ready' | 'needs-sign-in' | 'needs-attention' | 'not-installed'
  version: string | null
  accountLabel: string | null
  reason: string | null
  models: AiModel[]
  defaultModel: string
  modelsSource: 'live' | 'fallback' | 'manifest'
  authMethod: 'device-code'
  canSignIn: boolean
  canSignOut: boolean
}

interface AiProviderList {
  providers: AiProvider[]
  checkedAt: string
}

export interface AiAuth {
  flowId: string | null
  providerId: 'codex' | 'kimi'
  phase: 'waiting' | 'succeeded' | 'failed' | 'expired' | 'cancelled'
  verificationUrl: string | null
  userCode: string | null
  message: string | null
  expiresAt: string | null
}

const providerIcons = {
  codex: '/icons/openai.svg',
  kimi: '/icons/kimi.svg',
}

const providerDocs = {
  codex: 'https://github.com/openai/codex',
  kimi: 'https://code.kimi.com',
}

function statusText(provider: AiProvider): string {
  if (provider.state === 'ready') {
    return provider.version ? `就绪 · v${provider.version}` : '就绪'
  }
  if (provider.state === 'needs-sign-in') {
    return '未登录 · 使用你的账号'
  }
  if (provider.state === 'not-installed') {
    return provider.reason ?? '未安装 · 没有找到 CLI'
  }
  return provider.reason ?? '需要处理'
}

function statusTone(provider: AiProvider): string {
  if (provider.state === 'ready') return 'bg-[#4f7c4f]'
  if (provider.state === 'needs-sign-in') return 'bg-[#a37a25]'
  if (provider.state === 'needs-attention') return 'bg-[#a45b50]'
  return 'bg-[#a4a59c]'
}

export default function AiProviderSettings() {
  const [providers, setProviders] = useState<AiProvider[]>([])
  const [checkedAt, setCheckedAt] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [checking, setChecking] = useState(false)
  const [busyProvider, setBusyProvider] = useState<string | null>(null)
  const [expanded, setExpanded] = useState<string | null>(null)
  const [wizardProviderId, setWizardProviderId] = useState<'codex' | 'kimi' | null>(null)
  const [auth, setAuth] = useState<AiAuth | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [copiedCode, setCopiedCode] = useState<string | null>(null)
  const address = typeof window === 'undefined' ? 'localhost' : window.location.host

  const load = useCallback(async (fresh = false) => {
    if (fresh) setChecking(true)
    setError(null)
    try {
      const result = await apiRequest<AiProviderList>(`/api/ai/providers${fresh ? '?fresh=true' : ''}`)
      setProviders(result.providers)
      setCheckedAt(result.checkedAt)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setLoading(false)
      setChecking(false)
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  useEffect(() => {
    if (!auth?.flowId || auth.phase !== 'waiting') return
    let active = true
    const timer = window.setTimeout(() => {
      void apiRequest<AiAuth>(
        `/api/ai/providers/${auth.providerId}/auth/status?flowId=${encodeURIComponent(auth.flowId!)}`,
      ).then((next) => {
        if (!active) return
        setAuth(next)
        if (next.phase === 'succeeded') {
          void load(true)
        }
      }).catch((cause) => {
        if (active) setError(errorMessage(cause))
      })
    }, 1_000)
    return () => {
      active = false
      window.clearTimeout(timer)
    }
  }, [auth, load])

  async function check(providerId: string): Promise<AiProvider | null> {
    setBusyProvider(providerId)
    setError(null)
    try {
      const result = await apiRequest<AiProviderList>(`/api/ai/providers/${providerId}/check`, 'POST', undefined, '{}')
      setProviders(result.providers)
      setCheckedAt(result.checkedAt)
      return result.providers.find((provider) => provider.id === providerId) ?? null
    } catch (cause) {
      setError(errorMessage(cause))
      return null
    } finally {
      setBusyProvider(null)
    }
  }

  async function startAuth(providerId: 'codex' | 'kimi'): Promise<AiAuth | null> {
    setBusyProvider(providerId)
    setError(null)
    setCopiedCode(null)
    try {
      const next = await apiRequest<AiAuth>(`/api/ai/providers/${providerId}/auth/start`, 'POST', undefined, '{}')
      setAuth(next)
      if (next.phase === 'succeeded') await load(true)
      return next
    } catch (cause) {
      setError(errorMessage(cause))
      return null
    } finally {
      setBusyProvider(null)
    }
  }

  async function cancelAuth(): Promise<AiAuth | null> {
    if (!auth?.flowId) return null
    try {
      const next = await apiRequest<AiAuth>(
        `/api/ai/providers/${auth.providerId}/auth/cancel?flowId=${encodeURIComponent(auth.flowId)}`,
        'POST',
        undefined,
        '{}',
      )
      setAuth(next)
      return next
    } catch (cause) {
      setError(errorMessage(cause))
      return null
    }
  }

  async function pollAuth(): Promise<AiAuth | null> {
    if (!auth?.flowId || auth.phase !== 'waiting') return auth
    try {
      const next = await apiRequest<AiAuth>(
        `/api/ai/providers/${auth.providerId}/auth/status?flowId=${encodeURIComponent(auth.flowId)}`,
      )
      setAuth(next)
      if (next.phase === 'succeeded') await load(true)
      return next
    } catch (cause) {
      setError(errorMessage(cause))
      return null
    }
  }

  async function signOut(providerId: 'codex' | 'kimi') {
    setBusyProvider(providerId)
    setError(null)
    try {
      const result = await apiRequest<AiProviderList>(
        `/api/ai/providers/${providerId}/auth/sign-out`,
        'POST',
        undefined,
        '{}',
      )
      setProviders(result.providers)
      setCheckedAt(result.checkedAt)
      setExpanded(null)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusyProvider(null)
    }
  }

  async function refreshModels(providerId: string) {
    setBusyProvider(providerId)
    setError(null)
    try {
      const result = await apiRequest<AiProviderList>(
        `/api/ai/providers/${providerId}/refresh-models`,
        'POST',
        undefined,
        '{}',
      )
      setProviders(result.providers)
      setCheckedAt(result.checkedAt)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusyProvider(null)
    }
  }

  async function copyCode() {
    if (!auth?.userCode) return
    try {
      await navigator.clipboard.writeText(auth.userCode)
      setCopiedCode(auth.userCode)
      window.setTimeout(() => setCopiedCode(null), 1_800)
    } catch {
      setCopiedCode(null)
    }
  }

  const wizardProvider = providers.find((provider) => provider.id === wizardProviderId) ?? null

  return (
    <>
      <div className="mx-auto max-w-[590px]">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h3 className="text-[18px] font-semibold tracking-tight">AI</h3>
          <p className="mt-1 text-[13px] leading-5 text-[#686b62]">适用于 {address || '本地 OpenBot 工作区'}</p>
        </div>
        <button
          type="button"
          disabled={checking}
          onClick={() => void load(true)}
          className="rounded-lg px-2 py-1 text-[12px] text-[#55594e] hover:bg-[#ecece5] disabled:cursor-wait disabled:opacity-60"
        >
          {checking ? '检查中…' : '重新检查'}
        </button>
      </div>

      {error && (
        <p role="alert" className="mt-4 rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] leading-5 text-[#8d3e35]">
          {error}
        </p>
      )}

      <section aria-labelledby="ai-providers-title" className="mt-6">
        <div className="mb-2 flex items-center justify-between">
          <h4 id="ai-providers-title" className="text-[13px] font-semibold">提供方</h4>
          {checkedAt && <span className="text-[11px] text-[#85877e]">最近检查 {new Date(checkedAt).toLocaleTimeString()}</span>}
        </div>

        <div className="overflow-hidden rounded-xl border border-[#dfded7] bg-[#fffefa]">
          {loading && (
            <div className="px-4 py-8 text-center text-[12px] text-[#777a70]">正在检查 AI 提供方…</div>
          )}
          {!loading && providers.map((provider) => {
            const providerBusy = busyProvider === provider.id
            const providerAuth = auth?.providerId === provider.id ? auth : null
            const open = expanded === provider.id
            return (
              <div key={provider.id} data-ai-provider={provider.id} className="border-b border-[#ecebe5] last:border-b-0">
                <div className="flex items-center gap-3 px-4 py-4">
                  <span aria-hidden="true" className="grid size-10 shrink-0 place-items-center rounded-full bg-[#f0efeb]">
                    <img
                      src={providerIcons[provider.id]}
                      alt=""
                      className={`${provider.id === 'codex' ? 'size-[23px]' : 'size-[22px]'} object-contain text-[#4d5148]`}
                    />
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="text-[14px] font-medium leading-5 text-[#30322c]">{provider.name}</p>
                    <p className="mt-0.5 flex items-center gap-1.5 text-[12px] leading-[18px] text-[#696c63]">
                      <span aria-hidden="true" className={`size-1.5 shrink-0 rounded-full ${statusTone(provider)}`} />
                      <span className="truncate">{statusText(provider)}</span>
                    </p>
                  </div>
                  <button
                    type="button"
                    disabled={providerBusy}
                    onClick={() => {
                      if (provider.state !== 'ready') {
                        setWizardProviderId(provider.id)
                      } else {
                        setExpanded(open ? null : provider.id)
                      }
                    }}
                    className="shrink-0 rounded-full bg-[#f1f0ec] px-4 py-1.5 text-[12px] font-medium text-[#3e4139] hover:bg-[#e8e7e1] disabled:cursor-wait disabled:opacity-60"
                  >
                    {providerBusy
                      ? '处理中…'
                      : provider.state === 'ready'
                        ? '管理'
                        : provider.state === 'needs-sign-in'
                          ? '登录'
                          : '设置'}
                  </button>
                </div>

                {open && (
                  <div className="border-t border-[#efeee8] bg-[#faf9f5] px-4 py-4">
                    <div className="grid grid-cols-2 gap-x-4 gap-y-2 text-[12px] text-[#686b62]">
                      <span>安装状态</span>
                      <span className="text-right text-[#34372f]">{provider.installed ? '已安装' : '未安装'}</span>
                      <span>版本</span>
                      <span className="text-right text-[#34372f]">{provider.version ?? '—'}</span>
                      <span>模型</span>
                      <span className="text-right text-[#34372f]">
                        {provider.models.length} 个 · {provider.modelsSource === 'live' ? '实时读取' : provider.modelsSource === 'manifest' ? '内置清单' : '离线备用'}
                      </span>
                      <span>默认模型</span>
                      <span className="truncate text-right text-[#34372f]">{provider.defaultModel || '—'}</span>
                    </div>

                    {!provider.installed && (
                      <div className="mt-4 rounded-lg border border-[#e4e2d9] bg-[#f5f4ef] px-3 py-2.5 text-[12px] leading-5 text-[#62655b]">
                        <p>安装 {provider.name} CLI 后点击“重新检查”。</p>
                        <a
                          href={providerDocs[provider.id]}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="mt-1 inline-block font-medium text-[#46552c] underline underline-offset-2"
                        >
                          查看安装说明
                        </a>
                      </div>
                    )}

                    {providerAuth && providerAuth.phase === 'waiting' && (
                      <div className="mt-4 rounded-lg border border-[#d9dfcf] bg-[#f7f8f3] px-3 py-3 text-[12px] leading-5 text-[#51594a]">
                        <p className="font-medium text-[#343a2e]">在浏览器中完成 {provider.name} 登录</p>
                        {providerAuth.verificationUrl && (
                          <a
                            href={providerAuth.verificationUrl}
                            target="_blank"
                            rel="noopener noreferrer"
                            className="mt-1 inline-block font-medium text-[#46552c] underline underline-offset-2"
                          >
                            打开登录页面
                          </a>
                        )}
                        {providerAuth.userCode && (
                          <div className="mt-2 flex items-center gap-2">
                            <span>验证码</span>
                            <code className="rounded bg-white px-2 py-1 font-mono text-[13px] font-semibold tracking-wide text-[#2f3429]">
                              {providerAuth.userCode}
                            </code>
                            <button
                              type="button"
                              onClick={() => void copyCode()}
                              className="rounded-md border border-[#d9d9d0] px-2 py-1 text-[11px] hover:bg-[#ecece5]"
                            >
                              {copiedCode === providerAuth.userCode ? '已复制' : '复制'}
                            </button>
                          </div>
                        )}
                        <p className="mt-2 text-[#777a70]">页面会自动检查登录结果。</p>
                        <button
                          type="button"
                          onClick={() => void cancelAuth()}
                          className="mt-2 text-[11px] underline underline-offset-2"
                        >
                          取消登录
                        </button>
                      </div>
                    )}

                    {providerAuth && providerAuth.phase !== 'waiting' && (
                      <p
                        role="status"
                        className={`mt-4 rounded-lg px-3 py-2 text-[12px] ${providerAuth.phase === 'succeeded' ? 'bg-[#edf3e9] text-[#48613a]' : 'bg-[#fff4ef] text-[#8d3e35]'}`}
                      >
                        {providerAuth.message ?? (providerAuth.phase === 'succeeded' ? '登录成功' : '登录未完成')}
                      </p>
                    )}

                    <div className="mt-4 flex flex-wrap gap-2">
                      <button
                        type="button"
                        disabled={providerBusy}
                        onClick={() => void check(provider.id)}
                        className="rounded-lg border border-[#d9d9d0] bg-[#fffefa] px-3 py-1.5 text-[12px] hover:bg-[#f0efe9] disabled:opacity-60"
                      >
                        重新检查
                      </button>
                      {provider.installed && (
                        <button
                          type="button"
                          disabled={providerBusy}
                          onClick={() => void refreshModels(provider.id)}
                          className="rounded-lg border border-[#d9d9d0] bg-[#fffefa] px-3 py-1.5 text-[12px] hover:bg-[#f0efe9] disabled:opacity-60"
                        >
                          刷新模型
                        </button>
                      )}
                      {provider.canSignOut && (
                        <button
                          type="button"
                          disabled={providerBusy}
                          onClick={() => void signOut(provider.id)}
                          className="rounded-lg px-3 py-1.5 text-[12px] text-[#8d3e35] hover:bg-[#fff0eb] disabled:opacity-60"
                        >
                          退出登录
                        </button>
                      )}
                    </div>
                  </div>
                )}
              </div>
            )
          })}
        </div>
      </section>
      </div>
      {wizardProvider && (
        <AiSetupWizard
          provider={wizardProvider}
          auth={auth?.providerId === wizardProvider.id ? auth : null}
          onClose={() => setWizardProviderId(null)}
          onCheck={() => check(wizardProvider.id)}
          onStartAuth={() => startAuth(wizardProvider.id)}
          onPollAuth={pollAuth}
          onCancelAuth={cancelAuth}
        />
      )}
    </>
  )
}
