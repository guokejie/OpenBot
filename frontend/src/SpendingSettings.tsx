import { useEffect, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'
import TurnDiagnosticsDialog from './TurnDiagnosticsDialog'

const periods = [
  { id: '7d', label: '最近 7 天' },
  { id: '30d', label: '最近 30 天' },
  { id: 'month', label: '本月' },
] as const

type Period = typeof periods[number]['id']
type Metric = 'cost' | 'tokens'
const groups = [
  { id: 'bots', label: 'Bot' },
  { id: 'models', label: '模型' },
  { id: 'engines', label: '引擎' },
  { id: 'origins', label: '来源' },
] as const
type Group = typeof groups[number]['id']

interface SpendingTotals {
  turns: number
  unpricedTurns: number
  inputTokens: number
  cachedInputTokens: number
  outputTokens: number
  costUsd: number | null
  estimatedUsd: number | null
  reportedUsd: number | null
  billedUsd: number | null
  subscriptionUsd: number | null
}

interface SpendingBucket {
  key: string
  label: string
  totals: SpendingTotals
}

interface SpendingReport {
  from: string
  through: string
  timezone: string
  totals: SpendingTotals
  daily: SpendingBucket[]
  bots: SpendingBucket[]
  models: SpendingBucket[]
  engines: SpendingBucket[]
  origins: SpendingBucket[]
}

interface SpendingRun {
  turnId: string
  threadId: string
  botId: string | null
  botName: string
  modelId: string | null
  providerId: string | null
  origin: string | null
  outcome: string | null
  startedAt: number
  finishedAt: number | null
  inputTokens: number
  cachedInputTokens: number
  outputTokens: number
  costUsd: number | null
  costSource: 'reported' | 'estimated' | 'unpriced'
  billingKind: 'metered' | 'subscription' | null
  traceAvailable: boolean
}

interface RunPage {
  runs: SpendingRun[]
  hasMore: boolean
}

const number = new Intl.NumberFormat('zh-CN')
const dollars = new Intl.NumberFormat('en-US', {
  style: 'currency',
  currency: 'USD',
  maximumFractionDigits: 4,
})
const segmentStyle = 'whitespace-nowrap rounded-md px-2.5 py-1.5 text-[12px] text-[#5d6256] hover:text-[#30352a] aria-pressed:bg-[#fffefa] aria-pressed:font-medium aria-pressed:text-[#343c2c] aria-pressed:shadow-sm'

function money(amount: number | null) {
  if (amount === null) return '—'
  return amount > 0 && amount < 0.0001 ? '<$0.0001' : dollars.format(amount)
}

function tokens(value: SpendingTotals) {
  return value.inputTokens + value.outputTokens
}

function SpendingTrend({ daily, metric }: { daily: SpendingBucket[]; metric: Metric }) {
  const values = daily.map((day) => metric === 'cost' ? day.totals.costUsd ?? 0 : tokens(day.totals))
  const peak = Math.max(0, ...values)
  if (peak === 0) {
    return <p className="grid min-h-24 place-items-center px-3 text-center text-[12px] text-[#6d7066]">
      {metric === 'cost' ? '这个周期暂无可绘制的模型成本。' : '这个周期暂无 Token 用量。'}
    </p>
  }
  return (
    <figure aria-label={metric === 'cost' ? '按天统计模型成本' : '按天统计 Token'} className="mt-3">
      <ul className="flex h-24 items-end gap-1 border-b border-[#dfded7]" role="list">
        {daily.map((day, index) => {
          const value = values[index]
          const summary = metric === 'cost'
            ? day.totals.unpricedTurns > 0 ? `${money(day.totals.costUsd)} · 有未计价回合` : money(day.totals.costUsd ?? 0)
            : `${number.format(value)} Token`
          return (
            <li key={day.key} title={`${day.label} · ${summary}`} className="flex h-full min-w-0 flex-1 items-end">
              <span className="sr-only">{day.label} {summary}</span>
              {value > 0 && (
                <span aria-hidden="true" className="min-h-0.5 w-full rounded-t-sm bg-[#7b8a68] hover:bg-[#526742]" style={{ height: `${value / peak * 100}%` }} />
              )}
            </li>
          )
        })}
      </ul>
      <div aria-hidden="true" className="mt-2 flex justify-between text-[11px] text-[#6d7066]">
        <span>{daily[0].label.slice(5)}</span>
        <span>{daily[daily.length - 1].label.slice(5)}</span>
      </div>
    </figure>
  )
}

const runStatuses: Record<string, string> = {
  running: '运行中', completed: '已完成', cancelled: '已停止', failed: '失败',
}

const runSources: Record<string, string> = {
  room: '项目群聊', manual: '手动会话', automation: '自动化', delegated: '子 Bot', review: '委派汇总',
}

const priceSources: Record<SpendingRun['costSource'], string> = {
  reported: '引擎上报', estimated: '估算', unpriced: '未计价',
}

const pageSize = 20

function SpendingRuns({ period, timezone }: { period: Period; timezone: string }) {
  const [offset, setOffset] = useState(0)
  const [result, setResult] = useState<RunPage | null>(null)
  const [error, setError] = useState('')
  const [reload, setReload] = useState(0)
  const [selected, setSelected] = useState<SpendingRun | null>(null)
  const clock = new Intl.DateTimeFormat('zh-CN', { timeZone: timezone, dateStyle: 'short', timeStyle: 'short' })
  const query = new URLSearchParams({ period, timezone })

  useEffect(() => {
    const request = new AbortController()
    setError('')
    setResult(null)
    const params = new URLSearchParams({ period, timezone, offset: String(offset), limit: String(pageSize) })
    void apiRequest<RunPage>(`/api/usage/spending/runs?${params}`, 'GET', request.signal)
      .then((page) => { if (!request.signal.aborted) setResult(page) })
      .catch((cause) => { if (!request.signal.aborted) setError(errorMessage(cause)) })
    return () => request.abort()
  }, [period, timezone, offset, reload])

  return (
    <section className="mt-5 rounded-xl border border-[#dfded7] bg-[#fffefa]" aria-labelledby="spending-runs">
      <div className="flex items-center justify-between gap-2 px-4 py-3">
        <h4 id="spending-runs" className="text-[13px] font-semibold">回合记录</h4>
        <a href={`/api/usage/spending.csv?${query}`} download className="rounded-lg border border-[#dfded7] px-2.5 py-1.5 text-[11px] font-medium hover:bg-[#eeede7]">导出 CSV</a>
      </div>
      {error && (
        <p role="alert" className="px-4 pb-3 text-[12px] text-[#8d3e35]">
          {error} <button type="button" className="underline" onClick={() => setReload((current) => current + 1)}>重试</button>
        </p>
      )}
      {!result && !error && <p role="status" className="px-4 pb-3 text-[12px] text-[#686b62]">正在读取回合记录…</p>}
      {result?.runs.length === 0 && <p className="px-4 pb-3 text-[12px] text-[#686b62]">没有回合记录。</p>}
      {!!result?.runs.length && (
        <ul className="divide-y divide-[#ecebe5] border-t border-[#ecebe5]">
          {result.runs.map((run) => (
            <li key={run.turnId} className="flex flex-wrap items-center gap-x-3 gap-y-2 px-4 py-2.5 text-[12px]">
              <div className="min-w-0 flex-1 basis-40">
                <p className="truncate font-medium" title={run.botName}>{run.botName}{run.modelId && ` · ${run.modelId}`}</p>
                <p className="mt-0.5 text-[11px] text-[#686b62]">
                  {clock.format(run.startedAt)}
                  {run.origin && runSources[run.origin] && ` · ${runSources[run.origin]}`}
                  {run.outcome && runStatuses[run.outcome] && ` · ${runStatuses[run.outcome]}`}
                </p>
              </div>
              <div className="text-right tabular-nums">
                <p>{money(run.costUsd)} · {number.format(run.inputTokens + run.outputTokens)} Token</p>
                <p className="mt-0.5 text-[11px] text-[#686b62]">
                  {run.billingKind === 'subscription' ? '订阅 · ' : run.billingKind === 'metered' ? 'API 密钥 · ' : ''}
                  {priceSources[run.costSource]}
                </p>
              </div>
              {run.traceAvailable && (
                <button type="button" onClick={() => setSelected(run)} aria-label={`查看 ${run.botName} 的回合诊断`} className="text-[11px] text-[#465f3b] underline underline-offset-2">诊断</button>
              )}
            </li>
          ))}
        </ul>
      )}
      {(offset > 0 || result?.hasMore) && (
        <div className="flex items-center justify-end gap-3 border-t border-[#ecebe5] px-4 py-2 text-[11px]">
          <button type="button" disabled={offset === 0 || !result} onClick={() => setOffset((value) => value - pageSize)} className="underline underline-offset-2 disabled:no-underline disabled:opacity-40">上一页</button>
          <span className="text-[#686b62]">第 {offset / pageSize + 1} 页</span>
          <button type="button" disabled={!result?.hasMore} onClick={() => setOffset((value) => value + pageSize)} className="underline underline-offset-2 disabled:no-underline disabled:opacity-40">下一页</button>
        </div>
      )}
      {selected?.botId && (
        <TurnDiagnosticsDialog botId={selected.botId} threadId={selected.threadId} turnId={selected.turnId} onClose={() => setSelected(null)} />
      )}
    </section>
  )
}

export default function SpendingSettings() {
  const [period, setPeriod] = useState<Period>('7d')
  const [metric, setMetric] = useState<Metric>('cost')
  const [group, setGroup] = useState<Group>('bots')
  const [report, setReport] = useState<SpendingReport | null>(null)
  const [error, setError] = useState('')
  const [revision, setRevision] = useState(0)

  useEffect(() => {
    const request = new AbortController()
    const timezone = Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
    const query = new URLSearchParams({ period, timezone })
    setReport(null)
    setError('')
    void apiRequest<SpendingReport>(`/api/usage/spending?${query}`, 'GET', request.signal)
      .then((data) => {
        if (!request.signal.aborted) setReport(data)
      })
      .catch((cause) => {
        if (!request.signal.aborted) setError(errorMessage(cause))
      })
    return () => request.abort()
  }, [period, revision])

  const total = report?.totals

  return (
    <div className="mx-auto max-w-[590px] text-[#30322c]">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h3 className="text-[18px] font-semibold tracking-tight">花费</h3>
          <p className="mt-1 text-[12px] leading-5 text-[#686b62]">OpenBot 中的模型用量与估算费用</p>
        </div>
        <div role="group" aria-label="统计周期" className="flex rounded-lg bg-[#ecebe7] p-0.5">
          {periods.map(({ id, label }) => (
            <button key={id} type="button" aria-pressed={period === id} onClick={() => setPeriod(id)} className={segmentStyle}>
              {label}
            </button>
          ))}
        </div>
      </div>

      {error && (
        <div role="alert" className="mt-4 rounded-xl border border-[#ead4cf] bg-[#fff7f4] p-3 text-[12px] text-[#8d3e35]">
          {error}
          <button type="button" onClick={() => setRevision((current) => current + 1)} className="ml-2 underline underline-offset-2">重试</button>
        </div>
      )}
      {!report && !error && <p role="status" className="mt-5 text-[12px] text-[#686b62]">正在读取花费统计…</p>}

      {report && total && (
        <>
          <p className="mt-3 text-[11px] text-[#686b62]">{report.from} 至 {report.through} · {report.timezone}</p>
          <dl className="mt-2 grid grid-cols-2 gap-px overflow-hidden rounded-xl border border-[#dfded7] bg-[#dfded7] sm:grid-cols-4">
            {[
              { label: '模型成本（USD）', value: money(total.costUsd) },
              { label: '输入 Token', value: number.format(total.inputTokens) },
              { label: '输出 Token', value: number.format(total.outputTokens) },
              { label: '有用量记录的回合', value: number.format(total.turns) },
            ].map(({ label, value }) => (
              <div key={label} className="min-w-0 bg-[#fffefa] px-3 py-3">
                <dt className="text-[11px] text-[#686b62]">{label}</dt>
                <dd className="mt-1 break-words text-[17px] font-semibold tabular-nums">{value}</dd>
              </div>
            ))}
          </dl>
          <div className="mt-2 space-y-1 text-[11px] leading-5 text-[#686b62]">
            <p>
              输入含 {number.format(total.cachedInputTokens)} 个缓存 Token。引擎未提供金额时按公开 API 的标准短上下文费率估算，实际账单以服务商为准。
              <a className="ml-1 text-[#465f3b] underline underline-offset-2" href="https://developers.openai.com/api/docs/pricing?latest-pricing=standard" target="_blank" rel="noreferrer">查看费率</a>
            </p>
            {(total.estimatedUsd !== null || total.reportedUsd !== null) && (
              <p>
                估算 {money(total.estimatedUsd)} · 引擎上报 {money(total.reportedUsd)}
                {total.subscriptionUsd !== null && ` · 其中订阅等值 ${money(total.subscriptionUsd)}`}
                {total.billedUsd !== null && ` · 确认按量计费 ${money(total.billedUsd)}`}
              </p>
            )}
            {total.unpricedTurns > 0 && <p>{number.format(total.unpricedTurns)} 个回合缺少模型记录或公开费率，仅计入 Token 用量。</p>}
          </div>

          <section className="mt-5 rounded-xl border border-[#dfded7] bg-[#fffefa] px-4 py-3" aria-labelledby="spending-trend">
            <div className="flex items-center justify-between gap-2">
              <h4 id="spending-trend" className="text-[13px] font-semibold">每日趋势</h4>
              <div role="group" aria-label="趋势指标" className="flex rounded-lg bg-[#ecebe7] p-0.5">
                <button type="button" aria-pressed={metric === 'cost'} onClick={() => setMetric('cost')} className={segmentStyle}>花费</button>
                <button type="button" aria-pressed={metric === 'tokens'} onClick={() => setMetric('tokens')} className={segmentStyle}>Token</button>
              </div>
            </div>
            <SpendingTrend daily={report.daily} metric={metric} />
          </section>

          <section className="mt-5 overflow-hidden rounded-xl border border-[#dfded7] bg-[#fffefa]" aria-labelledby="spending-breakdown">
            <div className="flex items-center justify-between gap-2 px-4 py-3">
              <h4 id="spending-breakdown" className="text-[13px] font-semibold">用量明细</h4>
              <div role="group" aria-label="明细分组" className="flex flex-wrap rounded-lg bg-[#ecebe7] p-0.5">
                {groups.map(({ id, label }) => (
                  <button key={id} type="button" aria-pressed={group === id} onClick={() => setGroup(id)} className={segmentStyle}>按{id === 'bots' ? ' ' : ''}{label}</button>
                ))}
              </div>
            </div>
            {report[group].length === 0 ? (
              <p className="border-t border-[#ecebe5] px-4 py-3 text-[12px] text-[#686b62]">这个周期暂无用量记录。</p>
            ) : (
              <table className="w-full table-fixed border-t border-[#ecebe5] text-[12px] tabular-nums">
                <thead className="bg-[#f5f4ef] text-[#686b62]">
                  <tr>
                    <th scope="col" className="w-[40%] px-3 py-2 text-left font-medium sm:px-4">{groups.find((item) => item.id === group)?.label}</th>
                    <th scope="col" className="px-2 py-2 text-right font-medium">回合</th>
                    <th scope="col" className="px-2 py-2 text-right font-medium">Token</th>
                    <th scope="col" className="px-3 py-2 text-right font-medium sm:px-4">模型成本</th>
                  </tr>
                </thead>
                <tbody>
                  {report[group].map(({ key, label, totals }) => (
                    <tr key={key} className="border-t border-[#ecebe5]">
                      <th scope="row" className="break-words px-3 py-2.5 text-left font-medium sm:px-4">{label}</th>
                      <td className="px-2 py-2.5 text-right">{number.format(totals.turns)}</td>
                      <td className="px-2 py-2.5 text-right">{number.format(tokens(totals))}</td>
                      <td className="px-3 py-2.5 text-right sm:px-4">{money(totals.costUsd)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>

          <SpendingRuns key={`${period}:${revision}`} period={period} timezone={report.timezone} />
        </>
      )}
    </div>
  )
}
