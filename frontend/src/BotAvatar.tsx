const images = import.meta.glob<string>('./assets/bot-avatars/*.webp', {
  eager: true,
  import: 'default',
  query: '?url',
})

export default function BotAvatar({ bot, className = '', crowned = false }: {
  bot: { avatar: string; color: string }
  className?: string
  crowned?: boolean
}) {
  const image = images[`./assets/bot-avatars/${bot.avatar}.webp`]

  return (
    <span aria-hidden="true" className={`relative grid shrink-0 place-items-center rounded-xl ${className}`} style={{ backgroundColor: bot.color }}>
      <span className="absolute inset-0 grid place-items-center overflow-hidden rounded-[inherit]">
        {image
          ? <img src={image} alt="" draggable={false} className="absolute inset-[8%] size-[84%] object-contain" />
          : bot.avatar || '🤖'}
      </span>
      {crowned && (
        <svg viewBox="0 0 28 20" className="bot-avatar-crown" aria-hidden="true">
          <path
            d="M2.8 17.2 1.7 5.1l6.1 4.5L14 1.5l6.2 8.1 6.1-4.5-1.1 12.1H2.8Z"
            fill="#ffd45c"
            stroke="#7d441f"
            strokeWidth="1.5"
            strokeLinejoin="round"
          />
          <path d="m5.2 15.3-.5-6.6 4.5 3.3L14 5.2l4.8 6.8 4.5-3.3-.5 6.6h-17.6Z" fill="#fff0a7" />
          <circle cx="14" cy="13.1" r="1.15" fill="#fffbe8" />
          <circle cx="7.1" cy="13.1" r=".9" fill="#fffbe8" />
          <circle cx="20.9" cy="13.1" r=".9" fill="#fffbe8" />
        </svg>
      )}
    </span>
  )
}
