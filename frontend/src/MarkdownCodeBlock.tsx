import { useEffect, useMemo, useState } from 'react'
import type { HighlighterCore } from 'shiki/core'

const PLAIN_LANGUAGES = new Set(['', 'text', 'txt', 'plain', 'plaintext'])
const CACHE_LIMIT = 100
const HIGHLIGHT_LIMIT = 100_000
const grammarLoaders = {
  javascript: () => import('shiki/langs/javascript.mjs'),
  jsx: () => import('shiki/langs/jsx.mjs'),
  typescript: () => import('shiki/langs/typescript.mjs'),
  tsx: () => import('shiki/langs/tsx.mjs'),
  json: () => import('shiki/langs/json.mjs'),
  bash: () => import('shiki/langs/bash.mjs'),
  shell: () => import('shiki/langs/bash.mjs'),
  python: () => import('shiki/langs/python.mjs'),
  html: () => import('shiki/langs/html.mjs'),
  css: () => import('shiki/langs/css.mjs'),
  markdown: () => import('shiki/langs/markdown.mjs'),
  yaml: () => import('shiki/langs/yaml.mjs'),
  sql: () => import('shiki/langs/sql.mjs'),
  java: () => import('shiki/langs/java.mjs'),
  rust: () => import('shiki/langs/rust.mjs'),
  go: () => import('shiki/langs/go.mjs'),
  diff: () => import('shiki/langs/diff.mjs'),
  xml: () => import('shiki/langs/xml.mjs'),
}

type Grammar = keyof typeof grammarLoaders

const aliases: Record<string, Grammar> = {
  js: 'javascript',
  node: 'javascript',
  ts: 'typescript',
  sh: 'bash',
  zsh: 'bash',
  py: 'python',
  yml: 'yaml',
  md: 'markdown',
  yaml: 'yaml',
}

const highlightCache = new Map<string, string>()
const grammarLoading = new Map<Grammar, Promise<void>>()
let highlighterPromise: Promise<HighlighterCore> | undefined

function grammarOf(language: string): Grammar | null {
  const normalized = language.trim().toLowerCase()
  const aliased = aliases[normalized] ?? normalized
  return aliased in grammarLoaders ? aliased as Grammar : null
}

function highlighter(): Promise<HighlighterCore> {
  highlighterPromise ??= Promise.all([
    import('shiki/core'),
    import('shiki/engine/javascript'),
    import('shiki/themes/github-light-default.mjs'),
  ]).then(([core, engine, theme]) => core.createHighlighterCore({
    themes: [theme.default],
    langs: [],
    engine: engine.createJavaScriptRegexEngine(),
  }))
  return highlighterPromise
}

async function highlighted(code: string, language: string): Promise<string> {
  if (code.length > HIGHLIGHT_LIMIT) throw new Error('code block too large')
  const key = `${language}:${code}`
  const cached = highlightCache.get(key)
  if (cached) return cached
  const term = grammarOf(language)
  if (!term) throw new Error('unsupported language')
  const instance = await highlighter()
  await (grammarLoading.get(term) ?? (() => {
    const next = grammarLoaders[term]()
      .then((module) => instance.loadLanguage(module.default))
      .catch((error: unknown) => {
        grammarLoading.delete(term)
        throw error
      })
    grammarLoading.set(term, next)
    return next
  })())
  const html = instance.codeToHtml(code, {
    lang: term,
    theme: 'github-light-default',
  })
  if (highlightCache.size >= CACHE_LIMIT) {
    const oldest = highlightCache.keys().next().value
    if (oldest) highlightCache.delete(oldest)
  }
  highlightCache.set(key, html)
  return html
}

function languageLabel(language: string): string {
  const labels: Record<string, string> = {
    javascript: 'JavaScript',
    jsx: 'JSX',
    typescript: 'TypeScript',
    tsx: 'TSX',
    json: 'JSON',
    bash: 'Shell',
    shell: 'Shell',
    python: 'Python',
    html: 'HTML',
    css: 'CSS',
    markdown: 'Markdown',
    yaml: 'YAML',
    sql: 'SQL',
    java: 'Java',
    rust: 'Rust',
    go: 'Go',
    diff: 'Diff',
    xml: 'XML',
  }
  return labels[language.toLowerCase()] ?? (language || 'Code')
}

interface Props {
  code: string
  language: string
  deferHighlight?: boolean
}

export default function MarkdownCodeBlock({ code, language, deferHighlight = false }: Props) {
  const [html, setHtml] = useState<string | null>(() => highlightCache.get(`${language}:${code}`) ?? null)
  const [wrap, setWrap] = useState(false)
  const [copied, setCopied] = useState(false)

  useEffect(() => {
    let alive = true
    setHtml(highlightCache.get(`${language}:${code}`) ?? null)
    if (deferHighlight || PLAIN_LANGUAGES.has(language.toLowerCase())) return
    void highlighted(code, language).then((result) => {
      if (alive) setHtml(result)
    }).catch(() => {
      if (alive) setHtml(null)
    })
    return () => {
      alive = false
    }
  }, [code, deferHighlight, language])

  const label = languageLabel(language)
  const markup = useMemo(() => html ? { __html: html } : null, [html])

  async function copy() {
    try {
      await navigator.clipboard.writeText(code)
      setCopied(true)
      window.setTimeout(() => setCopied(false), 1_500)
    } catch {
      setCopied(false)
    }
  }

  return (
    <div dir="ltr" className="my-2.5 overflow-hidden rounded-xl border border-[#d7d7d2] bg-[#EFEFEC]">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#d7d7d2] px-3 py-1.5">
        <span className="rounded-md border border-[#d7d7d2] bg-[#EFEFEC] px-1.5 py-0.5 text-[10px] font-medium tracking-wide text-[#66695f]">
          {label}
        </span>
        <div className="flex items-center gap-1 text-[10px] text-[#696c62]">
          <button type="button" onClick={() => setWrap((current) => !current)} aria-pressed={wrap} className="rounded-md px-2 py-1 hover:bg-[#e2e2de] hover:text-[#30332c]">
            {wrap ? '不换行' : '自动换行'}
          </button>
          <button type="button" onClick={() => void copy()} className="rounded-md px-2 py-1 hover:bg-[#e2e2de] hover:text-[#30332c]">
            {copied ? '已复制' : '复制'}
          </button>
        </div>
      </div>
      {markup ? (
        <div
          className={`text-[12px] leading-5 [&_pre]:m-0 [&_pre]:!bg-transparent [&_pre]:px-3 [&_pre]:py-2.5 ${wrap
            ? '[&_code]:whitespace-pre-wrap [&_code]:break-words [&_pre]:whitespace-pre-wrap [&_pre]:break-words'
            : 'overflow-x-auto [&_pre]:overflow-visible'}`}
          dangerouslySetInnerHTML={markup}
        />
      ) : (
        <pre className={`m-0 px-3 py-2.5 text-[12px] leading-5 text-[#3f423a] ${wrap ? 'whitespace-pre-wrap break-words' : 'overflow-x-auto'}`}>
          <code>{code}</code>
        </pre>
      )}
    </div>
  )
}
