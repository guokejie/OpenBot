const images = import.meta.glob<string>('./assets/bot-avatars/*.webp', {
  eager: true,
  import: 'default',
  query: '?url',
})

export default function BotAvatar({ bot, className = '' }: {
  bot: { avatar: string; color: string }
  className?: string
}) {
  const image = images[`./assets/bot-avatars/${bot.avatar}.webp`]

  return (
    <span aria-hidden="true" className={`relative grid shrink-0 place-items-center overflow-hidden rounded-xl ${className}`} style={{ backgroundColor: bot.color }}>
      {image
        ? <img src={image} alt="" draggable={false} className="absolute inset-[8%] size-[84%] object-contain" />
        : bot.avatar || '🤖'}
    </span>
  )
}
