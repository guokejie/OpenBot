import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import BotAvatar from './BotAvatar'
import BotAvatarPicker, { DEFAULT_BOT_AVATAR, DEFAULT_BOT_COLOR } from './BotAvatarPicker'
import { errorMessage } from './apiRequest'
import type { Bot, NewBot } from './useBots'

interface Props {
  onClose: () => void
  onCreate: (bot: NewBot) => Promise<Bot>
}

export default function CreateBotDialog({ onClose, onCreate }: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const nameRef = useRef<HTMLInputElement>(null)
  const [name, setName] = useState('')
  const [avatar, setAvatar] = useState(DEFAULT_BOT_AVATAR)
  const [color, setColor] = useState(DEFAULT_BOT_COLOR)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const dialog = dialogRef.current
    if (dialog && !dialog.open) {
      dialog.showModal()
      window.requestAnimationFrame(() => nameRef.current?.focus())
    }
  }, [])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const trimmed = name.trim()
    if (!trimmed || saving) return
    setSaving(true)
    setError(null)
    try {
      await onCreate({
        name: trimmed,
        description: '',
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
      aria-labelledby="create-bot-title"
      onClose={onClose}
      onCancel={(event) => {
        if (saving) event.preventDefault()
      }}
      onClick={(event) => {
        if (event.target === event.currentTarget && !saving) event.currentTarget.close()
      }}
      className="m-auto max-h-[calc(100dvh-1.5rem)] w-[calc(100%-1.5rem)] max-w-[440px] overflow-y-auto rounded-2xl border border-[#e4e2de] bg-[#f8f7f4] p-0 text-[#24241f] shadow-[0_24px_70px_#17181155] backdrop:bg-[#1f201b]/45"
    >
      <form onSubmit={submit} className="px-4 py-4 sm:px-5">
        <header className="mb-5 flex items-center justify-between gap-3">
          <h2 id="create-bot-title" className="text-[18px] font-semibold tracking-tight">新 Bot</h2>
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
            className="shrink-0 rounded-lg bg-[#efeeea] px-3 py-2 text-[12px] font-medium text-[#3f423c] hover:bg-[#e6e5e0] disabled:bg-[#eae9e4] disabled:text-[#92938b]"
          >
            {saving ? '创建中…' : '创建'}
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

          {error && <p role="alert" className="mt-3 rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] text-[#8d3e35]">{error}</p>}
        </div>
      </form>
    </dialog>
  )
}
