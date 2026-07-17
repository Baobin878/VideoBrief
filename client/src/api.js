const API_ROOT = import.meta.env.VITE_API_ROOT || ''

function token() {
  return localStorage.getItem('videobrief_token') || ''
}

async function request(path, options = {}) {
  const headers = new Headers(options.headers || {})
  if (token()) headers.set('Authorization', `Bearer ${token()}`)
  if (options.body && !(options.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }
  const response = await fetch(`${API_ROOT}${path}`, { ...options, headers })
  if (!response.ok) {
    let message = `Request failed (${response.status})`
    try {
      const error = await response.json()
      message = error.message || error.error || message
    } catch { /* Keep the status message. */ }
    throw new Error(message)
  }
  if (response.status === 204) return null
  const type = response.headers.get('content-type') || ''
  return type.includes('application/json') ? response.json() : response.text()
}

export const api = {
  register: (username, password) => request('/api/auth/register', {
    method: 'POST', body: JSON.stringify({ username, password })
  }),
  login: (username, password) => request('/api/auth/login', {
    method: 'POST', body: JSON.stringify({ username, password })
  }),
  videos: () => request('/api/videos'),
  upload: (file, title) => {
    const body = new FormData()
    body.append('file', file)
    body.append('title', title || file.name)
    return request('/api/videos/upload', { method: 'POST', body })
  },
  initiateUpload: (file, title, totalParts) => request('/api/videos/uploads', {
    method: 'POST',
    body: JSON.stringify({
      filename: file.name,
      title: title || file.name,
      contentType: file.type || 'video/mp4',
      totalBytes: file.size,
      totalParts
    })
  }),
  uploadStatus: (id) => request(`/api/videos/uploads/${id}`),
  uploadPart: (id, index, blob, filename) => {
    const body = new FormData()
    body.append('chunk', blob, `${filename}.${index}.part`)
    return request(`/api/videos/uploads/${id}/parts/${index}`, { method: 'PUT', body })
  },
  completeUpload: (id) => request(`/api/videos/uploads/${id}/complete`, { method: 'POST' }),  importUrl: (sourceUrl, title) => request('/api/videos/import', {
    method: 'POST', body: JSON.stringify({ url: sourceUrl, title })
  }),
  deleteVideo: (id) => request(`/api/videos/${id}`, { method: 'DELETE' }),
  jobs: () => request('/api/analyses'),
  job: (id) => request(`/api/analyses/${id}`),
  analyze: (videoId, payload) => request(`/api/videos/${videoId}/analyses`, {
    method: 'POST', body: JSON.stringify(payload)
  }),
  retry: (id) => request(`/api/analyses/${id}/retry`, { method: 'POST' }),
  ask: (id, question) => request(`/api/analyses/${id}/questions`, {
    method: 'POST', body: JSON.stringify({ question })
  }),
  conversation: (id) => request(`/api/analyses/${id}/questions`),
  feedback: (id, rating, comment) => request(`/api/analyses/${id}/feedback`, {
    method: 'POST', body: JSON.stringify({ rating, comment })
  }),
  exportFile: async (id, format) => {
    const response = await fetch(`${API_ROOT}/api/analyses/${id}/export?format=${format}`, {
      headers: { Authorization: `Bearer ${token()}` }
    })
    if (!response.ok) throw new Error(`Export failed (${response.status})`)
    return response.blob()
  },
  token
}

export async function streamAnalysis(jobId, onEvent, signal) {
  const response = await fetch(`${API_ROOT}/api/analyses/${jobId}/events`, {
    headers: { Authorization: `Bearer ${token()}`, Accept: 'text/event-stream' }, signal
  })
  if (!response.ok || !response.body) throw new Error(`Live updates failed (${response.status})`)
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  while (true) {
    const { value, done } = await reader.read()
    if (done) break
    buffer += decoder.decode(value, { stream: true })
    const frames = buffer.split('\n\n')
    buffer = frames.pop() || ''
    for (const frame of frames) {
      const event = frame.split('\n').find((line) => line.startsWith('event:'))?.slice(6).trim() || 'message'
      const raw = frame.split('\n').filter((line) => line.startsWith('data:')).map((line) => line.slice(5).trim()).join('\n')
      if (!raw) continue
      let data = raw
      try { data = JSON.parse(raw) } catch { /* Plain-text event. */ }
      onEvent({ event, data })
    }
  }
}
