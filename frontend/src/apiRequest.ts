export async function apiRequest<T>(url: string, method = 'GET', signal?: AbortSignal, body?: string | FormData): Promise<T> {
  const response = await fetch(url, {
    method,
    signal,
    headers: typeof body === 'string' ? { 'Content-Type': 'application/json' } : undefined,
    body,
  })
  const result = await response.json().catch(() => null)
  if (!response.ok || result?.code !== 0) {
    throw new Error(result?.message || '请求失败，请确认后端已启动')
  }
  return result.data
}

export function errorMessage(error: unknown) {
  return error instanceof Error ? error.message : '请求失败'
}
