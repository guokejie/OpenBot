import type { ConnectorCard } from './useConnectors'

export const SECTION_PREVIEW_COUNT = 4
export const APPS_PREVIEW_COUNT = 48
const FEATURED_CATEGORY_COUNT = 3

export function connectorMatches(card: ConnectorCard, words: string[]) {
  const searchable = [card.label, card.slug, card.blurb, ...card.categories].join(' ').toLowerCase()
  return words.every((word) => searchable.includes(word))
}

export function catalogSections(cards: ConnectorCard[], connectedSlugs: Set<string>) {
  const connected: ConnectorCard[] = []
  const available: ConnectorCard[] = []
  const categories = new Map<string, ConnectorCard[]>()

  for (const card of cards) {
    if (connectedSlugs.has(card.slug)) {
      connected.push(card)
      continue
    }
    available.push(card)
    for (const category of new Set(card.categories)) {
      const group = categories.get(category) ?? []
      group.push(card)
      categories.set(category, group)
    }
  }

  const featured = [...categories]
    .sort(([leftTitle, leftCards], [rightTitle, rightCards]) =>
      rightCards.length - leftCards.length || leftTitle.localeCompare(rightTitle),
    )
    .slice(0, FEATURED_CATEGORY_COUNT)

  return { connected, available, featured }
}
