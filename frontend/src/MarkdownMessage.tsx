import { createContext, memo, isValidElement, useContext } from 'react'
import type { ComponentProps, ReactNode } from 'react'
import Markdown from 'react-markdown'
import type { Components, ExtraProps } from 'react-markdown'
import rehypeKatex from 'rehype-katex'
import remarkGfm from 'remark-gfm'
import remarkMath from 'remark-math'
import MarkdownCodeBlock from './MarkdownCodeBlock'

const StreamingContext = createContext(false)

interface MarkdownNode {
  type?: string
  value?: string
  children?: MarkdownNode[]
}

function remarkSoftBreaks() {
  return (tree: MarkdownNode) => {
    function visit(node: MarkdownNode) {
      if (!node.children) return
      node.children = node.children.flatMap((child) => {
        if (child.type !== 'text' || !child.value?.includes('\n')) {
          visit(child)
          return [child]
        }
        return child.value.split('\n').flatMap((value, index) => [
          ...(index ? [{ type: 'break' }] : []),
          ...(value ? [{ type: 'text', value }] : []),
        ])
      })
    }
    visit(tree)
  }
}

function flatten(node: ReactNode): string {
  if (typeof node === 'string' || typeof node === 'number') return String(node)
  if (Array.isArray(node)) return node.map(flatten).join('')
  if (isValidElement<{ children?: ReactNode }>(node)) return flatten(node.props.children)
  return ''
}

function MarkdownPre({ children }: { children?: ReactNode }) {
  const streaming = useContext(StreamingContext)
  if (!isValidElement<{ className?: string; children?: ReactNode }>(children)) return <pre>{children}</pre>
  const className = children.props.className ?? ''
  const language = /language-([^\s]+)/.exec(className)?.[1] ?? 'text'
  const code = flatten(children.props.children).replace(/\n$/, '')
  return <MarkdownCodeBlock code={code} language={language} deferHighlight={streaming} />
}

function normalizeMath(text: string): string {
  return text.split(/(```[\s\S]*?```|`[^`\n]*`)/g).map((part, index) => {
    if (index % 2 === 1) return part
    return part
      .replace(/\\\[([\s\S]*?)\\\]/g, (_match, formula: string) => `$$\n${formula.trim()}\n$$`)
      .replace(/\\\(([\s\S]*?)\\\)/g, (_match, formula: string) => `$${formula.trim()}$`)
      .replace(/(^|[\s(])\$(?=\d[\d,.]*?(?:\s|$))/g, '$1\\$')
  }).join('')
}

function MarkdownLink({ href, children }: ComponentProps<'a'> & ExtraProps) {
  if (!href) return <span>{children}</span>
  return (
    <a
      href={href}
      target="_blank"
      rel="noreferrer"
      className="break-words text-[#444641] underline decoration-[#8d8f88]/45 underline-offset-2 hover:text-[#292b25] hover:decoration-[#444641]"
    >
      {children}
    </a>
  )
}

const components: Components = {
  pre: MarkdownPre,
  code({ className, children }) {
    const block = /(?:^|\s)language-/.test(className ?? '')
    return (
      <code
        dir="ltr"
        className={block ? className : 'rounded border border-[#d7d7d2] bg-[#EFEFEC] px-[0.25em] py-[0.1em] font-mono text-[0.92em] text-[#494d43] [overflow-wrap:anywhere]'}
      >
        {children}
      </code>
    )
  },
  a: MarkdownLink,
  p({ children }) {
    return <p>{children}</p>
  },
  ul({ children }) {
    return <ul className="list-disc space-y-1 ps-5">{children}</ul>
  },
  ol({ children }) {
    return <ol className="list-decimal space-y-1 ps-5">{children}</ol>
  },
  li({ children }) {
    return <li className="ps-0.5">{children}</li>
  },
  h1({ children }) {
    return <h1 className="text-[19px] font-semibold leading-7 tracking-tight">{children}</h1>
  },
  h2({ children }) {
    return <h2 className="text-[17px] font-semibold leading-6 tracking-tight">{children}</h2>
  },
  h3({ children }) {
    return <h3 className="text-[15px] font-semibold leading-6">{children}</h3>
  },
  h4({ children }) {
    return <h4 className="text-[14px] font-semibold leading-5">{children}</h4>
  },
  h5({ children }) {
    return <h5 className="text-[13px] font-semibold leading-5">{children}</h5>
  },
  h6({ children }) {
    return <h6 className="text-[12px] font-semibold leading-5 text-[#696c62]">{children}</h6>
  },
  blockquote({ children }) {
    return <blockquote className="border-s-2 border-[#c8c8c2] ps-3 text-[#686b66]">{children}</blockquote>
  },
  table({ children }) {
    return (
      <div className="my-2.5 w-full overflow-x-auto rounded-xl border border-[#d7d7d2] bg-[#EFEFEC]">
        <table className="w-full border-collapse text-left text-[12px]">{children}</table>
      </div>
    )
  },
  th({ node: _node, children, ...props }) {
    return <th {...props} className="border-b border-[#d7d7d2] bg-[#EFEFEC] px-2.5 py-1.5 font-semibold">{children}</th>
  },
  td({ node: _node, children, ...props }) {
    return <td {...props} className="border-b border-[#ddddD8] px-2.5 py-1.5 align-top last:border-b-0">{children}</td>
  },
  hr() {
    return <hr className="my-3 border-[#d7d7d2]" />
  },
  img({ alt, src }) {
    if (!src) return <span className="text-[#8d3e35]">图片不可用</span>
    return (
      <a href={src} target="_blank" rel="noreferrer" className="inline-flex items-center gap-1 rounded-md border border-[#d7d7d2] bg-[#EFEFEC] px-2 py-1 text-[11px] text-[#5f6358]">
        <span aria-hidden="true">▧</span>
        {alt || '查看图片'}
      </a>
    )
  },
}

interface Props {
  text: string
  streaming?: boolean
}

function MarkdownMessageComponent({ text, streaming = false }: Props) {
  return (
    <StreamingContext.Provider value={streaming}>
      <div
        data-markdown-message
        data-streaming={streaming ? '' : undefined}
        className="min-w-0 space-y-2.5 [overflow-wrap:anywhere] [&>*:first-child]:mt-0 [&>*:last-child]:mb-0"
      >
        <Markdown
          remarkPlugins={[remarkGfm, remarkMath, remarkSoftBreaks]}
          rehypePlugins={[rehypeKatex]}
          components={components}
        >
          {normalizeMath(text)}
        </Markdown>
      </div>
    </StreamingContext.Provider>
  )
}

const MarkdownMessage = memo(MarkdownMessageComponent)
export default MarkdownMessage
