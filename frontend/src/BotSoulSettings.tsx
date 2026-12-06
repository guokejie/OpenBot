import { useEffect, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'
import type { Bot } from './useBots'

const SOUL_LIMIT_BYTES = 24_000

interface Props {
  bot: Bot
  onBotUpdated: (bot: Bot) => void
}

export default function BotSoulSettings({ bot, onBotUpdated }: Props) {
  const [soul, setSoul] = useState(bot.soul)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState(false)

  useEffect(() => {
    setSoul(bot.soul)
    setError(null)
    setSaved(false)
  }, [bot.id])

  const bytes = new TextEncoder().encode(soul).length
  const overLimit = bytes > SOUL_LIMIT_BYTES
  const unchanged = soul === bot.soul

  async function save() {
    if (saving || overLimit || unchanged) return
    setSaving(true)
    setError(null)
    setSaved(false)
    try {
      const updated = await apiRequest<Bot>(
        `/api/bots/${encodeURIComponent(bot.id)}`,
        'PATCH',
        undefined,
        JSON.stringify({ soul }),
      )
      onBotUpdated(updated)
      setSoul(updated.soul)
      setSaved(true)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setSaving(false)
    }
  }

  return (
    <section className="mt-5 rounded-xl border border-[#dfded7] bg-[#EFEFEC]">
      <div className="border-b border-[#d8d8d2] px-4 py-3.5">
        <h4 className="text-[13px] font-semibold">Bot 指令</h4>
        <p className="mt-0.5 text-[12px] leading-5 text-[#696c63]">
          长期定义 {bot.name} 的角色、工作方式和回复规则；下一条消息开始生效。
        </p>
      </div>

      <div className="px-4 py-4">
        <textarea
          aria-label={`${bot.name}的长期指令`}
          value={soul}
          onChange={(event) => {
            setSoul(event.target.value)
            setSaved(false)
          }}
          disabled={saving}
          placeholder="例如：你是一名注重可维护性的前端工程师。先检查现有实现，再修改代码；回答时说明关键取舍。"
          className="block min-h-[190px] w-full resize-y rounded-lg border border-[#d2d2cb] bg-[#f8f8f5] px-3 py-2.5 text-[13px] leading-6 text-[#30322c] outline-none placeholder:text-[#92948a] focus:border-[#777a70] disabled:opacity-60"
        />

        <div className="mt-2 flex flex-wrap items-center justify-between gap-2">
          <p className={`text-[11px] ${overLimit ? 'text-[#9a463d]' : 'text-[#777a70]'}`}>
            {bytes.toLocaleString()} / {SOUL_LIMIT_BYTES.toLocaleString()} 字节
            {overLimit ? '，请缩短后再保存' : ''}
          </p>
          <button
            type="button"
            disabled={saving || unchanged || overLimit}
            onClick={() => void save()}
            className="rounded-lg border border-[#d2d2cb] bg-[#f8f8f5] px-3 py-1.5 text-[12px] font-medium text-[#3f423c] hover:bg-[#e8e8e4] disabled:cursor-not-allowed disabled:opacity-50"
          >
            {saving ? '保存中…' : '保存指令'}
          </button>
        </div>

        {error && <p role="alert" className="mt-3 rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] text-[#8d3e35]">{error}</p>}
        {saved && <p role="status" className="mt-3 text-[11px] text-[#526447]">Bot 指令已保存。</p>}
      </div>
    </section>
  )
}
