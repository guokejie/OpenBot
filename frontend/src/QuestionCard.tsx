import { useState, type FormEvent } from 'react'
import { errorMessage } from './apiRequest'

interface QuestionOption {
  label: string
  description: string
}

interface Question {
  id: string
  header: string
  question: string
  options: QuestionOption[]
  allowCustom: boolean
}

interface QuestionCardProps {
  requestId: string
  questions: Question[]
  live: boolean
  resolved?: Record<string, string>
  onAnswer: (answers: Record<string, string>) => Promise<void>
}

export function readQuestions(value: unknown): Question[] {
  return Array.isArray(value) ? value.filter((question): question is Question => (
    question != null && typeof question.id === 'string' && typeof question.question === 'string'
      && Array.isArray(question.options)
  )) : []
}

export default function QuestionCard({ requestId, questions, live, resolved, onAnswer }: QuestionCardProps) {
  const [draft, setDraft] = useState<Map<string, { choice: string | null, text: string }>>(new Map())
  const [submitted, setSubmitted] = useState<Record<string, string>>()
  const [sending, setSending] = useState(false)
  const [error, setError] = useState('')
  const answers = resolved ?? submitted
  const editable = live && answers === undefined
  const response = Object.fromEntries(questions.map((question) => {
    const value = draft.get(question.id)
    return [question.id, value?.choice || value?.text.trim() || '']
  }))

  function choose(id: string, choice: string | null) {
    setError('')
    setDraft((current) => new Map(current).set(id, { choice, text: '' }))
  }

  function write(id: string, text: string) {
    setError('')
    setDraft((current) => new Map(current).set(id, { choice: null, text }))
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!editable || sending || questions.some((question) => !response[question.id])) return
    setSending(true)
    setError('')
    try {
      await onAnswer(response)
      setSubmitted(response)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setSending(false)
    }
  }

  const optionRow = 'flex cursor-pointer items-start gap-2 rounded-md px-2 py-1 text-[12px] text-[#30302E] hover:bg-[#EFEFED] has-[:checked]:bg-[#F4F4F3]'

  return (
    <li className="w-fit min-w-[min(100%,18rem)] max-w-full rounded-xl bg-[#E9E9E7] px-3 py-2.5">
      <form onSubmit={submit} className="space-y-2">
        {questions.map((question, index) => {
          const value = draft.get(question.id)
          const inputId = `question-${requestId}-${index}`
          const hasOptions = question.options.length > 0
          const showCustomInput = !hasOptions || value?.choice === null
          return (
            <fieldset key={question.id} disabled={!editable || sending} className="min-w-0">
              <legend className="mb-1 whitespace-pre-wrap break-words text-[13px] font-medium leading-5 text-[#30302E]">
                {question.question}
              </legend>
              {editable && question.options.map((option) => (
                <label key={option.label} className={optionRow}>
                  <input
                    className="mt-0.5 shrink-0 accent-[#4A4A48]"
                    type="radio"
                    name={inputId}
                    checked={value?.choice === option.label}
                    onChange={() => choose(question.id, option.label)}
                  />
                  <span className="min-w-0 break-words">
                    {option.label}
                    {option.description && <span className="block text-[11px] text-[#595957]">{option.description}</span>}
                  </span>
                </label>
              ))}
              {editable && question.allowCustom && hasOptions && (
                <label className={optionRow}>
                  <input
                    className="mt-0.5 shrink-0 accent-[#4A4A48]"
                    type="radio"
                    name={inputId}
                    checked={value?.choice === null}
                    onChange={() => choose(question.id, null)}
                  />
                  其他
                </label>
              )}
              {editable && question.allowCustom && showCustomInput && (
                <textarea
                  aria-label={`回答：${question.question}`}
                  placeholder="输入回答"
                  value={value?.text ?? ''}
                  onChange={(event) => write(question.id, event.target.value)}
                  rows={2}
                  maxLength={4000}
                  className="mt-1 block w-full resize-y rounded-md border border-[#D8D8D5] bg-[#F4F4F3] px-2 py-1.5 text-[12px] text-[#30302E] outline-none focus:border-[#777775]"
                />
              )}
              {answers && Object.hasOwn(answers, question.id) && (
                <p className="whitespace-pre-wrap break-words text-[12px] text-[#595957]">
                  <span className="sr-only">回答：</span>{answers[question.id]}
                </p>
              )}
            </fieldset>
          )
        })}
        {error && editable && <p role="alert" className="text-[11px] text-[#8d3e35]">{error}</p>}
        {editable ? (
          <div className="flex justify-end">
            <button
              type="submit"
              disabled={sending || questions.some((question) => !response[question.id])}
              className="rounded-lg bg-[#444442] px-3 py-1.5 text-[12px] font-medium text-white hover:bg-[#333331] disabled:opacity-50"
            >
              {sending ? '提交中…' : '提交'}
            </button>
          </div>
        ) : (!answers || !Object.keys(answers).length) && (
          <p className="text-[11px] text-[#595957]">追问已结束</p>
        )}
      </form>
    </li>
  )
}
