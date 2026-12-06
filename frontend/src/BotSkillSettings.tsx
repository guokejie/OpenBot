import { useEffect, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'

interface SkillSummary {
  name: string
  description: string
  enabled: boolean
  source: string
  revision: string
  createdAt: number
  updatedAt: number
  warnings: string[]
}

interface SkillDetail extends SkillSummary {
  text: string
  body: string
}

const templateFor = (name = 'new-skill') => `---
name: ${name}
description: 说明这个 Skill 适用于什么任务
---

# 目标

说明最终需要交付什么。

# 步骤

1. 收集并验证必要信息。
2. 按固定流程完成任务。
3. 检查结果并报告失败或待确认事项。
`

export default function BotSkillSettings({ botId }: { botId: string }) {
  const base = `/api/bots/${encodeURIComponent(botId)}/skills`
  const [skills, setSkills] = useState<SkillSummary[]>([])
  const [detail, setDetail] = useState<SkillDetail | null>(null)
  const [creating, setCreating] = useState(false)
  const [draft, setDraft] = useState(templateFor())
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [confirmDelete, setConfirmDelete] = useState(false)

  useEffect(() => {
    setSkills([])
    setDetail(null)
    setCreating(false)
    void load()
  }, [botId])

  async function load() {
    setError('')
    try {
      setSkills(await apiRequest<SkillSummary[]>(base))
    } catch (cause) {
      setError(errorMessage(cause))
    }
  }

  async function open(name: string) {
    setBusy(true)
    setError('')
    setConfirmDelete(false)
    try {
      const next = await apiRequest<SkillDetail>(`${base}/${encodeURIComponent(name)}`)
      setDetail(next)
      setDraft(next.text)
      setCreating(false)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  function newSkill() {
    setDetail(null)
    setDraft(templateFor())
    setCreating(true)
    setConfirmDelete(false)
    setError('')
  }

  function nameFromText() {
    const match = draft.match(/^---[\s\S]*?^name:\s*(.+)$/m)
    return match?.[1]?.trim().replace(/^["']|["']$/g, '') ?? ''
  }

  async function save() {
    const name = nameFromText()
    if (!name || busy) return
    setBusy(true)
    setError('')
    try {
      const saved = await apiRequest<SkillDetail>(`${base}/${encodeURIComponent(name)}`, 'PUT', undefined, JSON.stringify({
        text: draft,
        enabled: detail?.enabled ?? false,
        revision: detail?.revision,
        source: detail?.source ?? 'local',
      }))
      setDetail(saved)
      setDraft(saved.text)
      setCreating(false)
      await load()
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  async function toggle(skill: SkillSummary) {
    setBusy(true)
    setError('')
    try {
      const updated = await apiRequest<SkillDetail>(`${base}/${encodeURIComponent(skill.name)}`, 'PATCH', undefined, JSON.stringify({ enabled: !skill.enabled }))
      setSkills((current) => current.map((item) => item.name === skill.name ? updated : item))
      if (detail?.name === skill.name) setDetail(updated)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  async function remove() {
    if (!detail || busy) return
    if (!confirmDelete) {
      setConfirmDelete(true)
      return
    }
    setBusy(true)
    setError('')
    try {
      await apiRequest<boolean>(`${base}/${encodeURIComponent(detail.name)}`, 'DELETE')
      setDetail(null)
      setCreating(false)
      setConfirmDelete(false)
      await load()
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  const editing = creating || detail !== null

  return (
    <section className="mt-5 rounded-xl border border-[#d8d8d5] bg-[#e9e9e7] p-4">
      <div className="flex items-start justify-between gap-3">
        <div>
          <h4 className="text-[13px] font-semibold text-[#30302e]">Skills</h4>
          <p className="mt-0.5 text-[12px] leading-5 text-[#595957]">把重复任务的方法沉淀为可复用、可审阅的 SKILL.md。</p>
        </div>
        <button type="button" onClick={newSkill} className="shrink-0 rounded-lg border border-[#d4d4cd] bg-white px-2.5 py-1.5 text-[11px] font-medium text-[#41443a] hover:bg-[#f6f6f2]">新建 Skill</button>
      </div>

      {skills.length > 0 && (
        <ul className="mt-3 space-y-1.5">
          {skills.map((skill) => (
            <li key={skill.name} className="flex items-center gap-2 rounded-lg bg-[#f4f4f1] px-2.5 py-2">
              <label className="flex shrink-0 cursor-pointer items-center" title={skill.enabled ? '停用 Skill' : '启用 Skill'}>
                <input type="checkbox" checked={skill.enabled} disabled={busy} onChange={() => void toggle(skill)} className="accent-[#444442]" />
              </label>
              <button type="button" onClick={() => void open(skill.name)} className="min-w-0 flex-1 text-left">
                <span className="block truncate font-mono text-[11px] font-medium text-[#30322c]">{skill.name}</span>
                <span className="mt-0.5 block line-clamp-2 text-[10px] leading-4 text-[#686b62]">{skill.description}</span>
              </button>
              {skill.warnings.length > 0 && <span title={skill.warnings.join('\n')} className="shrink-0 rounded-full bg-[#fff1dc] px-1.5 py-0.5 text-[9px] text-[#8d6b3b]">提示</span>}
              <span className={`shrink-0 rounded-full px-1.5 py-0.5 text-[9px] ${skill.enabled ? 'bg-[#e7eddf] text-[#52643b]' : 'bg-[#e5e5e0] text-[#777a70]'}`}>{skill.enabled ? '启用' : '停用'}</span>
            </li>
          ))}
        </ul>
      )}

      {skills.length === 0 && !editing && <p className="mt-3 text-[11px] text-[#777a70]">还没有 Skill。</p>}

      {editing && (
        <div className="mt-3 rounded-xl border border-[#deded7] bg-white p-3">
          <label className="block text-[10px] font-medium text-[#55584f]">
            SKILL.md
            <textarea
              aria-label="SKILL.md 内容"
              value={draft}
              onChange={(event) => setDraft(event.target.value)}
              rows={16}
              spellCheck={false}
              className="mt-1 block w-full resize-y rounded-lg border border-[#d8d8d2] bg-[#fafaf7] px-3 py-2 font-mono text-[11px] leading-5 outline-none focus:border-[#899476]"
            />
          </label>
          {detail?.warnings.map((warning) => (
            <p key={warning} role="alert" className="mt-2 rounded-lg bg-[#fff7e8] px-2 py-1.5 text-[10px] text-[#8d6b3b]">{warning}</p>
          ))}
          {error && <p role="alert" className="mt-2 text-[10px] text-[#8d3e35]">{error}</p>}
          <div className="mt-2 flex items-center justify-end gap-2">
            {detail && (
              <button type="button" disabled={busy} onClick={() => void remove()} className={`rounded-lg px-2.5 py-1.5 text-[10px] font-medium ${confirmDelete ? 'bg-[#8d3e35] text-white' : 'text-[#8d3e35] hover:bg-[#fff0eb]'}`}>
                {confirmDelete ? '确认删除' : '删除'}
              </button>
            )}
            <button type="button" onClick={() => { setDetail(null); setCreating(false); setConfirmDelete(false) }} className="px-2 py-1.5 text-[10px] text-[#686b62]">取消</button>
            <button type="button" disabled={busy || !nameFromText()} onClick={() => void save()} className="rounded-lg bg-[#444641] px-3 py-1.5 text-[10px] font-medium text-white disabled:opacity-50">{busy ? '保存中…' : '保存 Skill'}</button>
          </div>
        </div>
      )}

      {!editing && error && <p role="alert" className="mt-2 text-[10px] text-[#8d3e35]">{error}</p>}
    </section>
  )
}
