import { useEffect, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'
import type { ConversationSummary } from './useChatThread'

type AutomationKind = 'daily' | 'weekly' | 'cron' | 'once' | 'webhook' | 'event'

interface Automation {
  id: string
  botId: string
  name: string
  prompt: string
  workspacePath: string | null
  resultThreadId: string | null
  kind: AutomationKind
  runAt: string | null
  timeOfDay: string | null
  weekday: number | null
  cronExpression: string | null
  eventType: string | null
  payloadFilter: string | null
  triggerPath: string | null
  timezone: string
  enabled: boolean
  nextRunAt: number | null
  lastRunAt: number | null
  createdAt: number
  updatedAt: number
}

interface AutomationRun {
  id: string
  status: string
  triggerSource: string | null
  triggerPayload: string | null
  deliveryId: string | null
  threadId: string | null
  turnId: string | null
  scheduledFor: number
  startedAt: number
  finishedAt: number | null
  error: string | null
}

interface Draft {
  id: string | null
  name: string
  prompt: string
  workspacePath: string
  resultThreadId: string
  kind: AutomationKind
  runAt: string
  timeOfDay: string
  weekday: number
  cronExpression: string
  eventType: string
  payloadFilter: string
  timezone: string
  enabled: boolean
}

const browserZone = Intl.DateTimeFormat().resolvedOptions().timeZone || 'Asia/Shanghai'

function localDateTime(date: Date) {
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function defaultOnceAt() {
  const date = new Date(Date.now() + 60 * 60_000)
  date.setSeconds(0, 0)
  return localDateTime(date)
}

function emptyDraft(): Draft {
  return {
    id: null,
    name: '',
    prompt: '',
    workspacePath: '',
    resultThreadId: '',
    kind: 'daily',
    runAt: defaultOnceAt(),
    timeOfDay: '09:00',
    weekday: 1,
    cronExpression: '0 0 9 * * MON-FRI',
    eventType: '',
    payloadFilter: '',
    timezone: browserZone,
    enabled: false,
  }
}

function fromAutomation(automation: Automation): Draft {
  return {
    id: automation.id,
    name: automation.name,
    prompt: automation.prompt,
    workspacePath: automation.workspacePath ?? '',
    resultThreadId: automation.resultThreadId ?? '',
    kind: automation.kind,
    runAt: automation.runAt ?? defaultOnceAt(),
    timeOfDay: automation.timeOfDay ?? '09:00',
    weekday: automation.weekday ?? 1,
    cronExpression: automation.cronExpression ?? '0 0 9 * * MON-FRI',
    eventType: automation.eventType ?? '',
    payloadFilter: automation.payloadFilter ?? '',
    timezone: automation.timezone,
    enabled: automation.enabled,
  }
}

function formatTime(value: number | null) {
  if (!value) return '未安排'
  return new Intl.DateTimeFormat('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  }).format(new Date(value))
}

function automationLabel(automation: Automation) {
  if (automation.kind === 'daily') return `每天 ${automation.timeOfDay}`
  if (automation.kind === 'weekly') return `每周${['一', '二', '三', '四', '五', '六', '日'][(automation.weekday ?? 1) - 1]} ${automation.timeOfDay}`
  if (automation.kind === 'cron') return `Cron ${automation.cronExpression}`
  if (automation.kind === 'once') return `一次 · ${automation.runAt?.replace('T', ' ') ?? '未设置时间'}`
  if (automation.kind === 'webhook') return 'Webhook 触发'
  return `事件 · ${automation.eventType || '未设置类型'}`
}

function statusLabel(status: string) {
  if (status === 'completed') return '完成'
  if (status === 'failed') return '失败'
  if (status === 'cancelled') return '已停止'
  if (status === 'missed') return '错过'
  if (status === 'queued') return '排队中'
  if (status === 'waiting') return '等待处理'
  if (status === 'starting') return '启动中'
  if (status === 'manual') return '手动'
  return '运行中'
}

function endpointUrl(path: string | null) {
  return path ? `${window.location.origin}${path}` : ''
}

export default function BotAutomationSettings({ botId }: { botId: string }) {
  const base = `/api/bots/${encodeURIComponent(botId)}/automations`
  const [automations, setAutomations] = useState<Automation[]>([])
  const [conversations, setConversations] = useState<ConversationSummary[] | null>(null)
  const [conversationsError, setConversationsError] = useState('')
  const [draft, setDraft] = useState<Draft | null>(null)
  const [runsFor, setRunsFor] = useState<string | null>(null)
  const [runs, setRuns] = useState<AutomationRun[]>([])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [confirmDelete, setConfirmDelete] = useState(false)

  useEffect(() => {
    setAutomations([])
    setDraft(null)
    setRunsFor(null)
    void load()
  }, [botId])

  useEffect(() => {
    const controller = new AbortController()
    const url = `/api/bots/${encodeURIComponent(botId)}/threads`
    void apiRequest<ConversationSummary[]>(url, 'GET', controller.signal)
      .then(setConversations)
      .catch((cause) => {
        if (!controller.signal.aborted) setConversationsError(errorMessage(cause))
      })
    return () => controller.abort()
  }, [botId])

  async function load() {
    setError('')
    try {
      setAutomations(await apiRequest<Automation[]>(base))
    } catch (cause) {
      setError(errorMessage(cause))
    }
  }

  async function save() {
    if (!draft || busy || !draft.name.trim() || !draft.prompt.trim()) return
    setBusy(true)
    setError('')
    setNotice('')
    try {
      const currentDestination = automations.find((automation) => automation.id === draft.id)?.resultThreadId ?? ''
      const body = JSON.stringify({
        name: draft.name.trim(),
        prompt: draft.prompt.trim(),
        workspacePath: draft.workspacePath.trim() || null,
        ...(draft.resultThreadId !== currentDestination ? { resultThreadId: draft.resultThreadId || null } : {}),
        kind: draft.kind,
        runAt: draft.kind === 'once' ? draft.runAt : null,
        timeOfDay: draft.kind === 'daily' || draft.kind === 'weekly' ? draft.timeOfDay : null,
        weekday: draft.kind === 'weekly' ? draft.weekday : null,
        cronExpression: draft.kind === 'cron' ? draft.cronExpression.trim() : null,
        eventType: draft.kind === 'event' ? draft.eventType.trim() : null,
        payloadFilter: draft.kind === 'event' || draft.kind === 'webhook'
          ? draft.payloadFilter.trim() || null
          : null,
        timezone: draft.timezone.trim(),
        enabled: draft.enabled,
      })
      const saved = await apiRequest<Automation>(
        draft.id ? `${base}/${encodeURIComponent(draft.id)}` : base,
        draft.id ? 'PUT' : 'POST',
        undefined,
        body,
      )
      setAutomations((current) => draft.id
        ? current.map((automation) => automation.id === saved.id ? saved : automation)
        : [...current, saved])
      setDraft(null)
      setConfirmDelete(false)
      setNotice(saved.triggerPath ? '自动化已保存。请在列表中复制触发地址。' : '自动化已保存。')
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  async function toggle(automation: Automation) {
    setBusy(true)
    setError('')
    try {
      const updated = await apiRequest<Automation>(
        `${base}/${encodeURIComponent(automation.id)}/enabled`,
        'PATCH',
        undefined,
        JSON.stringify({ enabled: !automation.enabled }),
      )
      setAutomations((current) => current.map((item) => item.id === updated.id ? updated : item))
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  async function runNow(automation: Automation) {
    setBusy(true)
    setError('')
    try {
      await apiRequest<AutomationRun>(`${base}/${encodeURIComponent(automation.id)}/run`, 'POST')
      setRunsFor(automation.id)
      await loadRuns(automation.id)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  async function loadRuns(id: string) {
    try {
      setRuns(await apiRequest<AutomationRun[]>(`${base}/${encodeURIComponent(id)}/runs`))
    } catch (cause) {
      setError(errorMessage(cause))
    }
  }

  async function copyEndpoint(path: string) {
    try {
      await navigator.clipboard.writeText(endpointUrl(path))
      setNotice('触发地址已复制。')
    } catch {
      setError('无法复制，请手动选择触发地址。')
    }
  }

  async function remove() {
    if (!draft?.id || busy) return
    if (!confirmDelete) {
      setConfirmDelete(true)
      return
    }
    setBusy(true)
    setError('')
    try {
      await apiRequest<boolean>(`${base}/${encodeURIComponent(draft.id)}`, 'DELETE')
      setAutomations((current) => current.filter((automation) => automation.id !== draft.id))
      setDraft(null)
      setRunsFor(null)
      setConfirmDelete(false)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  const isTrigger = draft?.kind === 'webhook' || draft?.kind === 'event'

  return (
    <section className="mt-5 rounded-xl border border-[#d8d8d5] bg-[#e9e9e7] p-4">
      <div className="flex items-start justify-between gap-3">
        <div>
          <h4 className="text-[13px] font-semibold text-[#30302e]">自动化触发</h4>
          <p className="mt-0.5 text-[12px] leading-5 text-[#595957]">
            按时间、Webhook 或应用事件创建独立会话并运行当前 Bot。
          </p>
        </div>
        <button
          type="button"
          onClick={() => {
            setDraft(emptyDraft())
            setConfirmDelete(false)
            setError('')
            setNotice('')
          }}
          className="shrink-0 rounded-lg border border-[#d4d4cd] bg-white px-2.5 py-1.5 text-[11px] font-medium text-[#41443a] hover:bg-[#f6f6f2]"
        >
          新建自动化
        </button>
      </div>

      {automations.length > 0 && (
        <ul className="mt-3 space-y-2">
          {automations.map((automation) => (
            <li key={automation.id} className="rounded-xl border border-[#dcdcd5] bg-[#f5f5f1] p-3">
              <div className="flex items-start gap-2">
                <label className="mt-0.5 flex shrink-0 cursor-pointer items-center" title={automation.enabled ? '暂停自动化' : '启用自动化'}>
                  <input type="checkbox" checked={automation.enabled} disabled={busy} onChange={() => void toggle(automation)} className="accent-[#444442]" />
                </label>
                <button type="button" onClick={() => { setDraft(fromAutomation(automation)); setConfirmDelete(false); setError(''); setNotice('') }} className="min-w-0 flex-1 text-left">
                  <span className="block truncate text-[12px] font-semibold text-[#30322c]">{automation.name}</span>
                  <span className="mt-0.5 block text-[10px] text-[#686b62]">{automationLabel(automation)} · {automation.timezone}</span>
                  <span className="mt-1 block text-[10px] text-[#777a70]">
                    {automation.triggerPath ? '等待外部触发' : `下次：${formatTime(automation.nextRunAt)}`}
                  </span>
                </button>
                <button type="button" disabled={busy} onClick={() => void runNow(automation)} className="shrink-0 rounded-lg border border-[#d7d7d0] bg-white px-2 py-1 text-[10px] font-medium hover:bg-[#efefe9] disabled:opacity-50">立即运行</button>
                <button
                  type="button"
                  onClick={() => {
                    const next = runsFor === automation.id ? null : automation.id
                    setRunsFor(next)
                    if (next) void loadRuns(next)
                  }}
                  className="shrink-0 rounded-lg px-2 py-1 text-[10px] text-[#62655b] hover:bg-[#e5e5df]"
                >
                  {runsFor === automation.id ? '收起' : '历史'}
                </button>
              </div>
              {automation.triggerPath && (
                <div className="mt-2 flex items-center gap-2 rounded-lg bg-[#ecece7] px-2.5 py-2">
                  <code className="min-w-0 flex-1 truncate text-[10px] text-[#55584f]" title={endpointUrl(automation.triggerPath)}>
                    {endpointUrl(automation.triggerPath)}
                  </code>
                  <button type="button" onClick={() => void copyEndpoint(automation.triggerPath!)} className="shrink-0 rounded-md border border-[#d4d4cd] bg-white px-2 py-1 text-[10px] font-medium">复制地址</button>
                </div>
              )}
              {runsFor === automation.id && (
                <div className="mt-2 space-y-1 border-t border-[#e3e3dc] pt-2">
                  {runs.length === 0 && <p className="text-[10px] text-[#777a70]">还没有运行记录。</p>}
                  {runs.map((run) => (
                    <div key={run.id} className="flex items-center gap-2 text-[10px]">
                      <span className={`rounded-full px-1.5 py-0.5 ${run.status === 'completed' ? 'bg-[#e7eddf] text-[#52643b]' : run.status === 'failed' ? 'bg-[#f8eae6] text-[#8d3e35]' : 'bg-[#e5e5e0] text-[#686b62]'}`}>{statusLabel(run.status)}</span>
                      <span className="text-[#62655b]">{formatTime(run.startedAt)}</span>
                      <span className="min-w-0 flex-1 truncate text-[#85877e]" title={run.error ?? run.threadId ?? ''}>
                        {run.triggerSource ? `${run.triggerSource} · ` : ''}{run.error || run.threadId || ''}
                      </span>
                    </div>
                  ))}
                </div>
              )}
            </li>
          ))}
        </ul>
      )}

      {automations.length === 0 && !draft && <p className="mt-3 text-[11px] text-[#777a70]">还没有自动化。</p>}

      {draft && (
        <div className="mt-3 space-y-3 rounded-xl border border-[#deded7] bg-white p-3">
          <div className="grid gap-2 sm:grid-cols-2">
            <label className="block">
              <span className="text-[10px] font-medium text-[#55584f]">名称</span>
              <input aria-label="自动化名称" value={draft.name} onChange={(event) => setDraft({ ...draft, name: event.target.value })} className="mt-1 h-8 w-full rounded-md border border-[#d7d7d0] px-2 text-[11px] outline-none focus:border-[#899476]" />
            </label>
            <label className="block">
              <span className="text-[10px] font-medium text-[#55584f]">工作目录（可选）</span>
              <input aria-label="自动化工作目录" value={draft.workspacePath} onChange={(event) => setDraft({ ...draft, workspacePath: event.target.value })} placeholder="留空则使用 Bot 默认工作区" className="mt-1 h-8 w-full rounded-md border border-[#d7d7d0] px-2 font-mono text-[10px] outline-none focus:border-[#899476]" />
            </label>
          </div>
          <label className="block">
            <span className="text-[10px] font-medium text-[#55584f]">结果发到</span>
            <select
              value={draft.resultThreadId}
              disabled={conversations === null}
              onChange={(event) => setDraft({ ...draft, resultThreadId: event.target.value })}
              className="mt-1 h-8 w-full rounded-md border border-[#d7d7d0] bg-white px-2 text-[11px] disabled:opacity-60"
            >
              <option value="">{conversations === null && !conversationsError ? '正在加载会话…' : '仅保留在运行记录'}</option>
              {draft.resultThreadId && !conversations?.some((thread) => thread.id === draft.resultThreadId) && (
                <option value={draft.resultThreadId}>{conversations === null ? '当前目标会话' : '原目标会话已不可选'}</option>
              )}
              {conversations?.map((thread) => <option key={thread.id} value={thread.id}>{thread.title}</option>)}
            </select>
            {conversationsError && <span role="alert" className="mt-1 block text-[11px] text-[#8d3e35]">{conversationsError}</span>}
          </label>
          <label className="block">
            <span className="text-[10px] font-medium text-[#55584f]">任务指令</span>
            <textarea aria-label="自动化指令" value={draft.prompt} onChange={(event) => setDraft({ ...draft, prompt: event.target.value })} rows={5} className="mt-1 block w-full resize-y rounded-lg border border-[#d8d8d2] bg-[#fafaf7] px-2.5 py-2 text-[11px] leading-5 outline-none focus:border-[#899476]" />
          </label>
          <div className="grid gap-2 sm:grid-cols-3">
            <label className="block">
              <span className="text-[10px] font-medium text-[#55584f]">触发方式</span>
              <select value={draft.kind} onChange={(event) => setDraft({ ...draft, kind: event.target.value as AutomationKind })} className="mt-1 h-8 w-full rounded-md border border-[#d7d7d0] bg-white px-2 text-[11px]">
                <option value="daily">每天</option>
                <option value="weekly">每周</option>
                <option value="cron">Cron</option>
                <option value="once">一次性</option>
                <option value="webhook">Webhook</option>
                <option value="event">应用事件</option>
              </select>
            </label>
            {(draft.kind === 'daily' || draft.kind === 'weekly') && (
              <label className="block">
                <span className="text-[10px] font-medium text-[#55584f]">时间</span>
                <input type="time" aria-label="执行时间" value={draft.timeOfDay} onChange={(event) => setDraft({ ...draft, timeOfDay: event.target.value })} className="mt-1 h-8 w-full rounded-md border border-[#d7d7d0] px-2 text-[11px]" />
              </label>
            )}
            {draft.kind === 'once' && (
              <label className="block">
                <span className="text-[10px] font-medium text-[#55584f]">执行时间</span>
                <input type="datetime-local" aria-label="一次性执行时间" value={draft.runAt} onChange={(event) => setDraft({ ...draft, runAt: event.target.value })} className="mt-1 h-8 w-full rounded-md border border-[#d7d7d0] px-2 text-[11px]" />
              </label>
            )}
            {draft.kind === 'weekly' && (
              <label className="block">
                <span className="text-[10px] font-medium text-[#55584f]">星期</span>
                <select value={draft.weekday} onChange={(event) => setDraft({ ...draft, weekday: Number(event.target.value) })} className="mt-1 h-8 w-full rounded-md border border-[#d7d7d0] bg-white px-2 text-[11px]">
                  {['周一', '周二', '周三', '周四', '周五', '周六', '周日'].map((label, index) => <option key={label} value={index + 1}>{label}</option>)}
                </select>
              </label>
            )}
            <label className="block">
              <span className="text-[10px] font-medium text-[#55584f]">时区</span>
              <input aria-label="时区" value={draft.timezone} onChange={(event) => setDraft({ ...draft, timezone: event.target.value })} className="mt-1 h-8 w-full rounded-md border border-[#d7d7d0] px-2 font-mono text-[10px]" />
            </label>
          </div>
          {draft.kind === 'cron' && (
            <label className="block">
              <span className="text-[10px] font-medium text-[#55584f]">Cron（秒 分 时 日 月 周）</span>
              <input aria-label="Cron 表达式" value={draft.cronExpression} onChange={(event) => setDraft({ ...draft, cronExpression: event.target.value })} className="mt-1 h-8 w-full rounded-md border border-[#d7d7d0] px-2 font-mono text-[11px]" />
            </label>
          )}
          {draft.kind === 'event' && (
            <div className="grid gap-2 sm:grid-cols-2">
              <label className="block">
                <span className="text-[10px] font-medium text-[#55584f]">事件类型</span>
                <input aria-label="事件类型" value={draft.eventType} onChange={(event) => setDraft({ ...draft, eventType: event.target.value })} placeholder="例如 pull_request" className="mt-1 h-8 w-full rounded-md border border-[#d7d7d0] px-2 font-mono text-[10px]" />
              </label>
              <label className="block">
                <span className="text-[10px] font-medium text-[#55584f]">事件过滤 JSON（可选）</span>
                <input aria-label="事件过滤条件" value={draft.payloadFilter} onChange={(event) => setDraft({ ...draft, payloadFilter: event.target.value })} placeholder='{"action":"opened"}' className="mt-1 h-8 w-full rounded-md border border-[#d7d7d0] px-2 font-mono text-[10px]" />
              </label>
            </div>
          )}
          {draft.kind === 'webhook' && (
            <label className="block">
              <span className="text-[10px] font-medium text-[#55584f]">事件过滤 JSON（可选）</span>
              <input aria-label="事件过滤条件" value={draft.payloadFilter} onChange={(event) => setDraft({ ...draft, payloadFilter: event.target.value })} placeholder='{"repository.full_name":"org/repo"}' className="mt-1 h-8 w-full rounded-md border border-[#d7d7d0] px-2 font-mono text-[10px]" />
            </label>
          )}
          {isTrigger && (
            <p className="rounded-lg bg-[#f1f1ed] px-2.5 py-2 text-[10px] leading-4 text-[#686b62]">
              保存后会生成私有触发地址。外部系统向该地址 POST JSON；可发送 X-OpenBot-Event 或常见平台的事件头，使用 X-OpenBot-Delivery 进行重复投递去重。
            </p>
          )}
          <label className="flex items-center gap-2 text-[11px] text-[#55584f]">
            <input type="checkbox" checked={draft.enabled} onChange={(event) => setDraft({ ...draft, enabled: event.target.checked })} className="accent-[#444442]" />
            保存后启用
          </label>
          {error && <p role="alert" className="text-[10px] text-[#8d3e35]">{error}</p>}
          <div className="flex items-center justify-end gap-2">
            {draft.id && <button type="button" disabled={busy} onClick={() => void remove()} className={`rounded-lg px-2.5 py-1.5 text-[10px] font-medium ${confirmDelete ? 'bg-[#8d3e35] text-white' : 'text-[#8d3e35] hover:bg-[#fff0eb]'}`}>{confirmDelete ? '确认删除' : '删除'}</button>}
            <button type="button" onClick={() => { setDraft(null); setConfirmDelete(false) }} className="px-2 py-1.5 text-[10px] text-[#686b62]">取消</button>
            <button type="button" disabled={busy || !draft.name.trim() || !draft.prompt.trim() || (draft.kind === 'event' && !draft.eventType.trim())} onClick={() => void save()} className="rounded-lg bg-[#444641] px-3 py-1.5 text-[10px] font-medium text-white disabled:opacity-50">{busy ? '保存中…' : '保存自动化'}</button>
          </div>
        </div>
      )}

      {!draft && error && <p role="alert" className="mt-2 text-[10px] text-[#8d3e35]">{error}</p>}
      {!draft && notice && <p role="status" className="mt-2 text-[10px] text-[#526447]">{notice}</p>}
    </section>
  )
}
