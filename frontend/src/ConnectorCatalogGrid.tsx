import { useLayoutEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { useVirtualizer } from '@tanstack/react-virtual'
import { APPS_PREVIEW_COUNT } from './connectorCatalog'
import type { ConnectorCard } from './useConnectors'

const rowHeight = 56
const gridClass = 'mt-1.5 grid grid-cols-1 gap-x-6 sm:grid-cols-2'

type Props = {
  cards: ConnectorCard[]
  scrollElement: HTMLDivElement | null
  renderCard: (card: ConnectorCard) => ReactNode
}

function VirtualConnectorGrid({ cards, scrollElement, renderCard }: Props) {
  const gridRef = useRef<HTMLDivElement>(null)
  const [columns, setColumns] = useState(1)
  const [scrollMargin, setScrollMargin] = useState(0)

  useLayoutEffect(() => {
    const grid = gridRef.current
    const scroller = scrollElement
    if (!grid || !scroller) {
      return
    }

    const breakpoint = window.matchMedia('(min-width: 640px)')
    const measure = () => {
      setColumns(breakpoint.matches ? 2 : 1)
      setScrollMargin(grid.getBoundingClientRect().top - scroller.getBoundingClientRect().top
        + scroller.scrollTop - scroller.clientTop)
    }

    measure()
    breakpoint.addEventListener('change', measure)
    const observer = new ResizeObserver(measure)
    observer.observe(scroller)
    if (grid.parentElement) {
      observer.observe(grid.parentElement)
    }
    return () => {
      breakpoint.removeEventListener('change', measure)
      observer.disconnect()
    }
  }, [scrollElement])

  const rows = useVirtualizer({
    count: Math.ceil(cards.length / columns),
    getScrollElement: () => scrollElement,
    estimateSize: () => rowHeight,
    scrollMargin,
    overscan: 6,
  })

  return (
    <div ref={gridRef} role="list" className="relative mt-1.5" style={{ height: rows.getTotalSize() }}>
      {rows.getVirtualItems().map((row) => {
        const start = row.index * columns
        return (
          <div
            key={row.key}
            role="presentation"
            className="absolute inset-x-0 top-0 grid gap-x-6"
            style={{
              height: row.size,
              gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))`,
              transform: `translateY(${row.start - scrollMargin}px)`,
            }}
          >
            {cards.slice(start, start + columns).map((card, index) => (
              <div key={card.slug} role="listitem" aria-setsize={cards.length} aria-posinset={start + index + 1} className="min-w-0">
                {renderCard(card)}
              </div>
            ))}
          </div>
        )
      })}
    </div>
  )
}

export default function ConnectorCatalogGrid({ cards, scrollElement, renderCard }: Props) {
  if (cards.length > APPS_PREVIEW_COUNT) {
    return <VirtualConnectorGrid cards={cards} scrollElement={scrollElement} renderCard={renderCard} />
  }

  return (
    <ul className={gridClass}>
      {cards.map((card) => <li key={card.slug} className="min-w-0">{renderCard(card)}</li>)}
    </ul>
  )
}
