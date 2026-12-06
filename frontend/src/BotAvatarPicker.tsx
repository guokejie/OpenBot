import { useId, useState } from 'react'
import BotAvatar from './BotAvatar'

const CLAY_AVATARS = [
  '专注的短卷发', '圆眼镜与红发', '侧分短发', '浅紫头巾', '闭眼大笑',
  '金耳环与侧分发', '浅绿发带', '蓝色方框眼镜', '紫色发夹', '短卷发与胡须',
  '猫眼眼镜', '笑脸与侧辫', '惊讶的红发', '双发髻', '浅绿耳机',
  '深紫头巾', '微笑的侧分短发', '侧梳长辫', '星星发夹', '银色圆框眼镜',
].map((label, index) => ({ label, id: `clay-${String(index + 1).padStart(2, '0')}` }))

const COLORS = [
  { label: '白色', value: '#ffffff' },
  { label: '米色', value: '#f4eee2' },
  { label: '浅桃', value: '#f9e5da' },
  { label: '粉色', value: '#f5dfeb' },
  { label: '淡紫', value: '#eee7f8' },
  { label: '淡蓝', value: '#e4eef9' },
  { label: '薄荷', value: '#e2f2ea' },
  { label: '浅绿', value: '#e9f1dc' },
  { label: '浅灰', value: '#e9eaf3' },
]

const EMOJIS = ['🤖', '🎨', '🛠️', '🧠', '📚', '🔎']
export const DEFAULT_BOT_AVATAR = CLAY_AVATARS[0].id
export const DEFAULT_BOT_COLOR = COLORS[0].value

interface Props {
  compact?: boolean
  avatar: string
  color: string
  disabled: boolean
  onAvatarChange: (avatar: string) => void
  onColorChange: (color: string) => void
}

export default function BotAvatarPicker({ compact = false, avatar, color, disabled, onAvatarChange, onColorChange }: Props) {
  const id = useId()
  const [customAvatar, setCustomAvatar] = useState(CLAY_AVATARS.some((choice) => choice.id === avatar) ? '' : avatar)

  return (
    <div className="space-y-4">
      <fieldset disabled={disabled} className="min-w-0 disabled:opacity-60">
        <legend className={compact ? 'sr-only' : 'text-[12px] font-medium text-[#4e5148]'}>头像</legend>
        <div className={compact
          ? 'mx-auto grid max-w-[308px] grid-cols-7 gap-0.5'
          : 'mt-2 grid max-w-[350px] grid-cols-5 gap-2'}
        >
          {CLAY_AVATARS.map(({ id: avatarId, label }) => (
            <label key={avatarId} className="relative cursor-pointer" title={label}>
              <input
                type="radio"
                name={`${id}-avatar`}
                aria-label={label}
                checked={avatar === avatarId}
                onChange={() => onAvatarChange(avatarId)}
                className="peer sr-only"
              />
              <span className={compact
          ? 'block rounded-[10px] border border-transparent p-1 hover:bg-[#efeeea] peer-checked:border-[#6f6f69] peer-checked:bg-[#eeede8] peer-focus-visible:outline-2 peer-focus-visible:outline-[#6f6f69]'
                : 'block rounded-xl ring-1 ring-[#292b25]/10 hover:ring-[#899176] peer-checked:ring-2 peer-checked:ring-[#46552c] peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-[#46552c]'}
              >
                <BotAvatar
                  bot={{ avatar: avatarId, color: compact ? 'transparent' : color }}
                  className={compact ? 'aspect-square w-full' : 'h-11 w-full sm:h-12'}
                />
              </span>
            </label>
          ))}
        </div>
        {!compact && <details className="mt-3 text-[12px] text-[#5c5f55]">
          <summary className="w-fit cursor-pointer hover:text-[#292b25]">表情或文字头像</summary>
          <div className="mt-2 flex flex-wrap gap-2">
            {EMOJIS.map((emoji) => (
              <button
                key={emoji}
                type="button"
                aria-label={`使用头像 ${emoji}`}
                aria-pressed={avatar === emoji}
                onClick={() => {
                  setCustomAvatar(emoji)
                  onAvatarChange(emoji)
                }}
                className="grid size-8 place-items-center rounded-lg border border-[#deded5] bg-white text-[16px] aria-pressed:border-[#46552c] aria-pressed:ring-1 aria-pressed:ring-[#46552c]"
              >
                {emoji}
              </button>
            ))}
            <input
              aria-label="自定义头像"
              value={customAvatar}
              onChange={(event) => {
                setCustomAvatar(event.target.value)
                onAvatarChange(event.target.value)
              }}
              maxLength={16}
              className="h-8 w-24 rounded-lg border border-[#deded5] bg-white px-2 text-center text-[14px] outline-none focus:border-[#9da68e]"
            />
          </div>
        </details>}
      </fieldset>

      <fieldset disabled={disabled} className="min-w-0 disabled:opacity-60">
        <legend className={compact ? 'text-[12px] text-[#706e66]' : 'text-[12px] font-medium text-[#4e5148]'}>
          {compact ? '背景' : '背景颜色'}
        </legend>
        <div className={compact ? 'mt-1.5 grid grid-cols-9 gap-1' : 'mt-2 flex flex-wrap gap-2'}>
          {COLORS.map(({ label, value }) => (
            <label key={value} className="cursor-pointer" title={label}>
              <input
                type="radio"
                name={`${id}-color`}
                aria-label={label}
                checked={color.toLowerCase() === value}
                onChange={() => onColorChange(value)}
                className="peer sr-only"
              />
              {compact ? (
                <span className="grid aspect-square w-full max-w-[42px] place-items-center rounded-[10px] border border-transparent hover:bg-[#efeeea] peer-checked:border-[#6f6f69] peer-checked:bg-[#eeede8] peer-focus-visible:outline-2 peer-focus-visible:outline-[#6f6f69]">
                  <span className="aspect-square w-[60%] rounded-full" style={{ backgroundColor: value }} />
                </span>
              ) : (
                <span
                  className="block size-7 rounded-full border-2 border-[#fffefa] ring-1 ring-[#deded5] hover:ring-[#899176] peer-checked:ring-2 peer-checked:ring-[#46552c] peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-[#46552c]"
                  style={{ backgroundColor: value }}
                />
              )}
            </label>
          ))}
        </div>
      </fieldset>
    </div>
  )
}
