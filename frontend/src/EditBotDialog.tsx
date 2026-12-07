import { useEffect, useRef, useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import BotAvatar from './BotAvatar'
import BotAvatarPicker from './BotAvatarPicker'
import BotMemorySettings from './BotMemorySettings'
import BotSkillSettings from './BotSkillSettings'
import BotAutomationSettings from './BotAutomationSettings'
import { errorMessage } from './apiRequest'
import type { Bot, BotPatch } from './useBots'

type EditTab = 'general' | 'configuration' | 'advanced'

interface Props {
  bot: Bot
  initialTab?: EditTab
  configuration: ReactNode
  onClose: () => void
  onSave: (patch: BotPatch) => Promise<Bot>
}

export default function EditBotDialog({ bot, initialTab = 'general', configuration, onClose, onSave }: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const nameRef = useRef<HTMLInputElement>(null)
  const [tab, setTab] = useState<EditTab>(initialTab)
  const [name, setName] = useState(bot.name)
  const [avatar, setAvatar] = useState(bot.avatar)
  const [color, setColor] = useState(bot.color)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const dialog = dialogRef.current
    if (dialog && !dialog.open) {
      dialog.showModal()
      if (initialTab === 'general') {
        window.requestAnimationFrame(() => nameRef.current?.focus())
      }
    }
  }, [initialTab])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const trimmed = name.trim()
    if (!trimmed || saving) return
    setSaving(true)
    setError(null)
    try {
      await onSave({
        name: trimmed,
        avatar,
        color,
      })
      dialogRef.current?.close()
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setSaving(false)
    }
  }

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby="edit-bot-title"
      onClose={onClose}
      onCancel={(event) => {
        if (saving) event.preventDefault()
      }}
      onClick={(event) => {
        if (event.target === event.currentTarget && !saving) event.currentTarget.close()
      }}
      className={`m-auto max-h-[calc(100dvh-1.5rem)] w-[calc(100%-1.5rem)] overflow-y-auto rounded-2xl border border-[#e4e2de] bg-[#f8f7f4] p-0 text-[#24241f] shadow-[0_24px_70px_#17181155] backdrop:bg-[#1f201b]/45 ${tab === 'general' ? 'max-w-[500px]' : 'max-w-[820px]'}`}
    >
      <div className="px-4 py-4 sm:px-5">
        <header className="flex items-center justify-between gap-3">
          <h2 id="edit-bot-title" className="text-[18px] font-semibold tracking-tight">编辑 Bot</h2>
          <button
            type="button"
            aria-label="关闭"
            disabled={saving}
            onClick={() => dialogRef.current?.close()}
            className="grid size-7 place-items-center rounded-lg bg-[#efeeea] text-[18px] leading-none text-[#44443e] hover:bg-[#e8e6e1] disabled:opacity-50"
          >
            <span aria-hidden="true">×</span>
          </button>
        </header>

        <div role="tablist" aria-label="Bot 编辑分类" className="mt-4 flex w-fit rounded-lg bg-[#ecebe7] p-0.5">
          <button
            type="button"
            role="tab"
            aria-selected={tab === 'general'}
            onClick={() => setTab('general')}
            className={`rounded-md px-4 py-1.5 text-[12px] font-medium ${tab === 'general' ? 'bg-white text-[#292b25] shadow-sm' : 'text-[#686b62] hover:text-[#30322c]'}`}
          >
            通用
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={tab === 'configuration'}
            onClick={() => setTab('configuration')}
            className={`rounded-md px-4 py-1.5 text-[12px] font-medium ${tab === 'configuration' ? 'bg-white text-[#292b25] shadow-sm' : 'text-[#686b62] hover:text-[#30322c]'}`}
          >
            配置
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={tab === 'advanced'}
            onClick={() => setTab('advanced')}
            className={`rounded-md px-4 py-1.5 text-[12px] font-medium ${tab === 'advanced' ? 'bg-white text-[#292b25] shadow-sm' : 'text-[#686b62] hover:text-[#30322c]'}`}
          >
            高级
          </button>
        </div>

        {tab === 'general' && (
          <form onSubmit={submit} className="mt-5">
            <div className="flex items-center gap-2.5 sm:gap-3">
              <div role="img" aria-label="头像预览">
                <BotAvatar bot={{ avatar, color }} className="size-10 text-[18px]" />
              </div>
              <input
                ref={nameRef}
                aria-label="名称"
                value={name}
                onChange={(event) => setName(event.target.value)}
                maxLength={40}
                required
                disabled={saving}
                placeholder="名称"
                className="h-9 min-w-0 flex-1 rounded-md border border-[#d2d0ca] bg-transparent px-3 text-[13px] placeholder:text-[#98968f] focus:border-[#706f67] focus:outline-none disabled:opacity-60"
              />
              <button
                type="submit"
                disabled={saving || !name.trim()}
                className="shrink-0 rounded-lg bg-[#444641] px-3 py-2 text-[12px] font-medium text-white hover:bg-[#30322c] disabled:opacity-50"
              >
                {saving ? '保存中…' : '保存'}
              </button>
            </div>

            <div className="mt-5">
              <BotAvatarPicker
                compact
                avatar={avatar}
                color={color}
                disabled={saving}
                onAvatarChange={setAvatar}
                onColorChange={setColor}
              />
            </div>

            {error && <p role="alert" className="mt-3 rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] text-[#8d3e35]">{error}</p>}
          </form>
        )}
        {tab === 'configuration' && <div className="mt-4">{configuration}</div>}
        {tab === 'advanced' && (
          <div className="mt-4">
            <p className="rounded-xl border border-[#dfded7] bg-[#fffefa] px-4 py-3 text-[12px] leading-5 text-[#686b62]">
              高级设置独立保存。记忆、Skill 和自动化触发会立即或在下一轮对话中生效。
            </p>
            <BotMemorySettings key={`memory:${bot.id}`} botId={bot.id} />
            <BotSkillSettings key={`skills:${bot.id}`} botId={bot.id} />
            <BotAutomationSettings key={`automations:${bot.id}`} botId={bot.id} />
          </div>
        )}
      </div>
    </dialog>
  )
}
