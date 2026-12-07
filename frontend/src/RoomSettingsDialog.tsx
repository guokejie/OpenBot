import { useEffect, useRef, useState, type FormEvent } from 'react'
import BotAvatar from './BotAvatar'
import { errorMessage } from './apiRequest'
import type { Bot } from './useBots'
import type { ProjectRoom, RoomSettings } from './projectRooms'

interface Props {
  room: ProjectRoom | null
  bots: Bot[]
  onSave: (input: RoomSettings) => Promise<void>
  onClose: () => void
}

const fieldStyle = 'w-full rounded-lg border border-[#deddd8] bg-white px-3 text-[12px] text-[#2a2b28] outline-none placeholder:text-[#a3a39e] focus:border-[#8f918a] focus:ring-2 focus:ring-[#8f918a]/10'

function generatedName(bots: Bot[]) {
  const names = bots.map((bot) => bot.name.trim()).filter(Boolean)
  if (!names.length) return ''
  const name = names.join('、')
  return name.length > 70 ? `${name.slice(0, 69)}…` : name
}

export default function RoomSettingsDialog({ room, bots, onSave, onClose }: Props) {
  const dialog = useRef<HTMLDialogElement>(null)
  const [name, setName] = useState(room?.name ?? '')
  const [members, setMembers] = useState(room?.memberIds ?? [])
  const [defaultId, setDefaultId] = useState(room?.defaultBotId ?? '')
  const [workspace, setWorkspace] = useState(room?.workspacePath ?? '')
  const [query, setQuery] = useState('')
  const [error, setError] = useState('')
  const [saving, setSaving] = useState(false)
  const chosen = members.flatMap((id) => {
    const bot = bots.find((candidate) => candidate.id === id)
    return bot ? [bot] : []
  })
  const defaultBotId = chosen.some((bot) => bot.id === defaultId) ? defaultId : chosen[0]?.id ?? ''
  const normalizedQuery = query.trim().toLowerCase()
  const visibleBots = normalizedQuery
    ? bots.filter((bot) => bot.name.toLowerCase().includes(normalizedQuery))
    : bots

  useEffect(() => {
    if (!dialog.current?.open) dialog.current?.showModal()
  }, [])

  function toggleMember(botId: string) {
    setMembers((current) => {
      if (current.includes(botId)) return current.filter((id) => id !== botId)
      return current.length >= 12 ? current : [...current, botId]
    })
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const roomName = name.trim() || generatedName(chosen)
    if (!roomName || !defaultBotId || saving) return
    setSaving(true)
    setError('')
    try {
      await onSave({ name: roomName, memberIds: chosen.map((bot) => bot.id), defaultBotId, workspacePath: workspace || null })
    } catch (cause) {
      setError(errorMessage(cause))
      setSaving(false)
    }
  }

  return (
    <dialog ref={dialog} aria-labelledby="room-settings-title" onClose={onClose}
      onCancel={(event) => { if (saving) event.preventDefault() }}
      className="m-auto max-h-[calc(100dvh-2rem)] w-[calc(100%-2rem)] max-w-[432px] overflow-y-auto rounded-[14px] border border-[#e3e2de] bg-white p-0 text-[#252622] shadow-[0_24px_70px_#17181155] backdrop:bg-[#1f201b]/45">
      <form onSubmit={(event) => void submit(event)} className="px-[26px] pb-4 pt-5">
        <header className="flex h-6 items-center justify-between gap-2">
          <h2 id="room-settings-title" className="text-[18px] font-semibold tracking-[-0.02em]">{room ? '编辑群聊' : '新建群聊'}</h2>
          <button type="button" aria-label="关闭" onClick={() => dialog.current?.close()} disabled={saving}
            className="grid size-7 place-items-center rounded-md text-[#777873] hover:bg-[#f1f1ee] hover:text-[#373832] disabled:opacity-40">
            <svg viewBox="0 0 20 20" className="size-4" fill="none" stroke="currentColor" strokeWidth="1.45" aria-hidden="true">
              <path d="m5 5 10 10M15 5 5 15" strokeLinecap="round" />
            </svg>
          </button>
        </header>

        <input
          autoFocus
          maxLength={70}
          value={name}
          onChange={(event) => setName(event.target.value)}
          placeholder="名称（可选）"
          aria-label="群聊名称（可选）"
          className={`${fieldStyle} mt-5 h-[39px]`}
        />

        <section className="mt-[17px]" aria-labelledby="room-members-label">
          <h3 id="room-members-label" className="text-[12px] font-normal leading-4 text-[#61625d]">添加队友</h3>
          <label className="mt-[7px] flex h-9 items-center gap-2 rounded-lg border border-[#e4e3df] bg-white px-3 focus-within:border-[#8f918a] focus-within:ring-2 focus-within:ring-[#8f918a]/10">
            <svg viewBox="0 0 20 20" className="size-3.5 shrink-0 text-[#92938e]" fill="none" stroke="currentColor" strokeWidth="1.5" aria-hidden="true">
              <circle cx="8.5" cy="8.5" r="4.8" />
              <path d="m12.2 12.2 3.5 3.5" strokeLinecap="round" />
            </svg>
            <input
              type="search"
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              placeholder="搜索队友"
              aria-label="搜索队友"
              className="min-w-0 flex-1 bg-transparent text-[12px] text-[#2a2b28] outline-none placeholder:text-[#a3a39e]"
            />
          </label>

          <div className="mt-2 flex min-h-[59px] flex-wrap items-start gap-x-[17px] gap-y-3 px-5">
            {visibleBots.map((bot) => {
              const selected = chosen.some((member) => member.id === bot.id)
              return (
                <button
                  key={bot.id}
                  type="button"
                  aria-pressed={selected}
                  aria-label={`${selected ? '移除' : '添加'}队友 ${bot.name}`}
                  disabled={saving || (!selected && chosen.length >= 12)}
                  onClick={() => toggleMember(bot.id)}
                  className="group flex w-[55px] flex-col items-center gap-1.5 rounded-lg py-0.5 text-center disabled:opacity-40"
                >
                  <span className="relative block size-10">
                    <span className={`block size-10 overflow-hidden rounded-full ring-2 transition-shadow ${selected ? 'ring-[#30312d]/15' : 'ring-transparent group-hover:ring-[#deddd8]'}`}>
                      <BotAvatar bot={bot} className="size-10 text-xl" />
                    </span>
                    {selected && (
                      <span className="absolute -right-1 -bottom-0.5 grid size-[17px] place-items-center rounded-full border-2 border-white bg-[#292a27] text-white shadow-sm">
                        <svg viewBox="0 0 12 12" className="size-2.5" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true">
                          <path d="m2.5 6.2 2.2 2.1 4.8-4.7" strokeLinecap="round" strokeLinejoin="round" />
                        </svg>
                      </span>
                    )}
                  </span>
                  <span className={`w-full truncate text-[11px] leading-4 ${selected ? 'text-[#4d4e49]' : 'text-[#777873] group-hover:text-[#4d4e49]'}`}>
                    {bot.name}
                  </span>
                </button>
              )
            })}
            {!visibleBots.length && (
              <p className="w-full py-3 text-center text-[11px] text-[#8b8c86]">
                {bots.length ? '没有找到匹配的队友' : '请先创建 Bot'}
              </p>
            )}
          </div>
        </section>

        {error && <p role="alert" className="mt-2 rounded-lg bg-[#faeee9] px-2.5 py-2 text-[11px] leading-4 text-[#8d3e35]">{error}</p>}

        <footer className="mt-1.5 flex justify-end gap-1.5">
          <button type="button" onClick={() => dialog.current?.close()} disabled={saving}
            className="h-8 rounded-lg border border-[#e2e1dc] bg-white px-3 text-[12px] font-medium text-[#282925] hover:bg-[#f6f6f3] disabled:opacity-45">
            取消
          </button>
          <button type="submit" disabled={!defaultBotId || saving}
            className="h-8 rounded-lg bg-[#20211f] px-3 text-[12px] font-medium text-white hover:bg-[#343530] disabled:opacity-35">
            {saving ? (room ? '保存中…' : '创建中…') : (room ? '保存' : '创建')}
          </button>
        </footer>
      </form>
    </dialog>
  )
}
