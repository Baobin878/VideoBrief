<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { api, streamAnalysis } from './api'

const token = ref(api.token())
const user = ref(JSON.parse(localStorage.getItem('videobrief_user') || 'null'))
const authMode = ref('login')
const credentials = ref({ username: '', password: '' })
const videos = ref([])
const jobs = ref([])
const selectedVideoId = ref('')
const selectedJobId = ref('')
const selectedJob = ref(null)
const importUrl = ref('')
const importTitle = ref('')
const uploadFile = ref(null)
const uploadProgress = ref(0)
const form = ref({ mode: 'SUMMARY', language: 'English', detail: 'STANDARD', goal: 'Identify the main ideas and support them with timestamps.' })
const question = ref('')
const conversation = ref([])
const busy = ref(false)
const error = ref('')
const toast = ref('')
let streamController = null

const authenticated = computed(() => Boolean(token.value))
const selectedVideo = computed(() => videos.value.find((item) => item.id === selectedVideoId.value))
const result = computed(() => selectedJob.value?.result)
const isRunning = computed(() => ['QUEUED', 'RUNNING'].includes(selectedJob.value?.state))

function notify(message) {
  toast.value = message
  window.setTimeout(() => { if (toast.value === message) toast.value = '' }, 2600)
}

function fail(exception) {
  error.value = exception?.message || 'Something went wrong'
}

async function authenticate() {
  busy.value = true
  error.value = ''
  try {
    const action = authMode.value === 'register' ? api.register : api.login
    const response = await action(credentials.value.username, credentials.value.password)
    localStorage.setItem('videobrief_token', response.token)
    localStorage.setItem('videobrief_user', JSON.stringify(response.user))
    token.value = response.token
    user.value = response.user
    await loadWorkspace()
  } catch (exception) { fail(exception) } finally { busy.value = false }
}

function logout() {
  streamController?.abort()
  localStorage.removeItem('videobrief_token')
  localStorage.removeItem('videobrief_user')
  token.value = ''
  user.value = null
  videos.value = []
  jobs.value = []
  selectedJob.value = null
}

async function loadWorkspace() {
  try {
    ;[videos.value, jobs.value] = await Promise.all([api.videos(), api.jobs()])
    if (!selectedVideoId.value && videos.value.length) selectedVideoId.value = videos.value[0].id
    if (!selectedJobId.value && jobs.value.length) await selectJob(jobs.value[0].id)
  } catch (exception) { fail(exception) }
}

async function upload() {
  if (!uploadFile.value) return
  busy.value = true
  error.value = ''
  try {
    const file = uploadFile.value
    const chunkBytes = 5 * 1024 * 1024
    const totalParts = Math.ceil(file.size / chunkBytes)
    const resumeKey = `videobrief_upload_${file.name}_${file.size}_${file.lastModified}`
    let uploadId = localStorage.getItem(resumeKey)
    let session
    try { session = uploadId ? await api.uploadStatus(uploadId) : null } catch { session = null }
    if (!session) {
      session = await api.initiateUpload(file, importTitle.value, totalParts)
      uploadId = session.id
      localStorage.setItem(resumeKey, uploadId)
    }
    const received = new Set(session.receivedParts)
    for (let index = 0; index < totalParts; index++) {
      if (!received.has(index)) {
        const chunk = file.slice(index * chunkBytes, Math.min(file.size, (index + 1) * chunkBytes))
        await api.uploadPart(uploadId, index, chunk, file.name)
      }
      uploadProgress.value = Math.round(((index + 1) / totalParts) * 100)
    }
    const video = await api.completeUpload(uploadId)
    localStorage.removeItem(resumeKey)
    videos.value.unshift(video)
    selectedVideoId.value = video.id
    uploadFile.value = null
    importTitle.value = ''
    notify('Video uploaded')
  } catch (exception) { fail(exception) } finally { busy.value = false; uploadProgress.value = 0 }
}

async function addUrl() {
  if (!importUrl.value.trim()) return
  busy.value = true
  error.value = ''
  try {
    const video = await api.importUrl(importUrl.value, importTitle.value)
    videos.value.unshift(video)
    selectedVideoId.value = video.id
    importUrl.value = ''
    importTitle.value = ''
    notify('Public video added')
  } catch (exception) { fail(exception) } finally { busy.value = false }
}

async function removeVideo(video) {
  if (!window.confirm(`Delete “${video.title}”?`)) return
  try {
    await api.deleteVideo(video.id)
    videos.value = videos.value.filter((item) => item.id !== video.id)
    if (selectedVideoId.value === video.id) selectedVideoId.value = videos.value[0]?.id || ''
  } catch (exception) { fail(exception) }
}

async function startAnalysis() {
  if (!selectedVideoId.value) return fail(new Error('Choose a video first'))
  busy.value = true
  error.value = ''
  try {
    const job = await api.analyze(selectedVideoId.value, form.value)
    jobs.value.unshift(job)
    await watchJob(job)
  } catch (exception) { fail(exception) } finally { busy.value = false }
}

async function selectJob(id) {
  streamController?.abort()
  selectedJobId.value = id
  try {
    const job = await api.job(id)
    selectedJob.value = job
    conversation.value = job.state === 'COMPLETED' ? await api.conversation(id) : []
    if (['QUEUED', 'RUNNING'].includes(job.state)) watchJob(job)
  } catch (exception) { fail(exception) }
}

async function watchJob(job) {
  selectedJobId.value = job.id
  selectedJob.value = job
  streamController?.abort()
  streamController = new AbortController()
  streamAnalysis(job.id, async ({ data }) => {
    if (!data?.id) return
    selectedJob.value = data
    const index = jobs.value.findIndex((item) => item.id === data.id)
    if (index >= 0) jobs.value[index] = data
    if (data.state === 'COMPLETED') {
      conversation.value = await api.conversation(data.id)
      notify('Analysis completed')
      streamController?.abort()
    }
    if (data.state === 'FAILED') streamController?.abort()
  }, streamController.signal).catch((exception) => {
    if (exception.name !== 'AbortError') fail(exception)
  })
}

async function retry() {
  try { await watchJob(await api.retry(selectedJobId.value)) } catch (exception) { fail(exception) }
}

async function ask() {
  if (!question.value.trim()) return
  const value = question.value
  question.value = ''
  try {
    const response = await api.ask(selectedJobId.value, value)
    conversation.value.push(response.question, response.answer)
  } catch (exception) { fail(exception) }
}

async function rate(value) {
  try {
    await api.feedback(selectedJobId.value, value, '')
    notify(value > 0 ? 'Marked helpful' : 'Feedback saved')
  } catch (exception) { fail(exception) }
}

async function download(format) {
  try {
    const blob = await api.exportFile(selectedJobId.value, format)
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    const extension = format === 'docx' ? 'docx' : 'md'
    link.download = `${result.value?.title || 'video-analysis'}.${extension}`.replace(/[^a-z0-9._-]+/gi, '-')
    link.click()
    URL.revokeObjectURL(url)
  } catch (exception) { fail(exception) }
}

function clock(seconds) {
  const value = Number(seconds || 0)
  return `${String(Math.floor(value / 60)).padStart(2, '0')}:${String(value % 60).padStart(2, '0')}`
}

function prettyMode(mode) {
  return ({ SUMMARY: 'Smart brief', STUDY: 'Study notes', MEETING: 'Meeting intelligence', HOW_TO: 'How-to guide' })[mode] || mode
}

onMounted(() => { if (authenticated.value) loadWorkspace() })
onUnmounted(() => streamController?.abort())
</script>

<template>
  <div v-if="!authenticated" class="auth-shell">
    <section class="auth-story">
      <a class="brand light" href="#"><span>V</span> VideoBrief</a>
      <div class="eyebrow">Evidence-backed video intelligence</div>
      <h1>Turn long videos into knowledge you can use.</h1>
      <p>Transcripts, chapters, evidence, action items, and follow-up answers—organized in one focused workspace.</p>
      <div class="proof"><b>Built as a clean-room project</b><span>Original architecture · English-first · Interview-ready</span></div>
    </section>
    <main class="auth-card">
      <div>
        <p class="kicker">Welcome to VideoBrief</p>
        <h2>{{ authMode === 'login' ? 'Continue your research' : 'Create your workspace' }}</h2>
        <p class="muted">Use a local account to keep each video library private.</p>
      </div>
      <form @submit.prevent="authenticate">
        <label>Username<input v-model="credentials.username" autocomplete="username" placeholder="your_name" required /></label>
        <label>Password<input v-model="credentials.password" type="password" :autocomplete="authMode === 'login' ? 'current-password' : 'new-password'" placeholder="At least 8 characters" required /></label>
        <p v-if="error" class="error">{{ error }}</p>
        <button class="primary wide" :disabled="busy">{{ busy ? 'Please wait…' : authMode === 'login' ? 'Sign in' : 'Create account' }}</button>
      </form>
      <button class="text-button" @click="authMode = authMode === 'login' ? 'register' : 'login'; error = ''">
        {{ authMode === 'login' ? 'New here? Create an account' : 'Already registered? Sign in' }}
      </button>
    </main>
  </div>

  <div v-else class="app-shell">
    <aside class="sidebar">
      <a class="brand" href="#"><span>V</span> VideoBrief</a>
      <nav>
        <button class="nav-item active"><span>⌂</span> Workspace</button>
        <a class="nav-item" href="#library"><span>▦</span> Video library</a>
        <a class="nav-item" href="#analysis"><span>✦</span> Analyses</a>
      </nav>
      <div class="side-note">
        <span class="pulse"></span>
        <b>Local development</b>
        <p>Demo intelligence provider active</p>
      </div>
      <div class="profile">
        <div class="avatar">{{ user?.displayName?.slice(0, 1)?.toUpperCase() || 'U' }}</div>
        <div><b>{{ user?.displayName }}</b><small>@{{ user?.username }}</small></div>
        <button title="Sign out" @click="logout">↗</button>
      </div>
    </aside>

    <main class="workspace">
      <header>
        <div><p class="kicker">Intelligence workspace</p><h1>Good {{ new Date().getHours() < 12 ? 'morning' : 'afternoon' }}, {{ user?.displayName }}.</h1></div>
        <button class="quiet" @click="loadWorkspace">↻ Refresh</button>
      </header>

      <p v-if="error" class="error banner">{{ error }} <button @click="error = ''">×</button></p>
      <div v-if="toast" class="toast">✓ {{ toast }}</div>

      <section class="ingest panel" id="library">
        <div class="section-heading"><div><p class="step">01 · Add source</p><h2>Bring in a video</h2></div><span>Upload MP4/WebM or use a public URL</span></div>
        <div class="source-grid">
          <label class="drop-zone">
            <input type="file" accept="video/*" hidden @change="uploadFile = $event.target.files[0]" />
            <div class="source-icon">↑</div>
            <div><b>{{ uploadFile?.name || 'Choose a video file' }}</b><small>{{ uploadFile ? 'Ready to upload' : 'Click to browse your computer' }}</small></div>
            <button v-if="uploadFile" class="small-button" type="button" :disabled="busy" @click.prevent="upload">{{ uploadProgress ? `${uploadProgress}%` : 'Upload' }}</button>
          </label>
          <div class="url-box">
            <div class="source-icon">↗</div>
            <input v-model="importUrl" type="url" placeholder="https://youtube.com/watch?v=…" @keyup.enter="addUrl" />
            <button class="small-button" :disabled="busy || !importUrl" @click="addUrl">Add URL</button>
          </div>
        </div>
        <div v-if="videos.length" class="video-strip">
          <button v-for="video in videos" :key="video.id" class="video-chip" :class="{ selected: selectedVideoId === video.id }" @click="selectedVideoId = video.id">
            <span class="video-thumb">▶</span><span><b>{{ video.title }}</b><small>{{ video.sourceType === 'UPLOAD' ? 'Uploaded video' : 'Public URL' }} · {{ video.status }}</small></span>
            <i @click.stop="removeVideo(video)">×</i>
          </button>
        </div>
      </section>

      <section class="builder panel">
        <div class="section-heading"><div><p class="step">02 · Set the lens</p><h2>What should the analysis deliver?</h2></div><span v-if="selectedVideo">Working with <b>{{ selectedVideo.title }}</b></span></div>
        <div class="mode-grid">
          <button v-for="option in [
            ['SUMMARY','Brief','Clear overview and key ideas'],
            ['STUDY','Study','Concepts, definitions, and review'],
            ['MEETING','Meeting','Decisions, owners, and next steps'],
            ['HOW_TO','How-to','Ordered instructions and cautions']
          ]" :key="option[0]" :class="{ selected: form.mode === option[0] }" @click="form.mode = option[0]">
            <b>{{ option[1] }}</b><small>{{ option[2] }}</small>
          </button>
        </div>
        <label class="goal-field">Analysis goal<textarea v-model="form.goal" rows="2" /></label>
        <div class="settings-row">
          <label>Language<select v-model="form.language"><option>English</option><option>Spanish</option><option>Chinese</option><option>Auto-detect</option></select></label>
          <label>Detail<select v-model="form.detail"><option value="BRIEF">Brief</option><option value="STANDARD">Standard</option><option value="DETAILED">Detailed</option></select></label>
          <button class="primary" :disabled="busy || !selectedVideoId" @click="startAnalysis">Analyze video <span>→</span></button>
        </div>
      </section>

      <section class="analysis-layout" id="analysis">
        <aside class="history panel">
          <div class="section-heading compact"><div><p class="step">Library</p><h2>Recent analyses</h2></div><span>{{ jobs.length }}</span></div>
          <div v-if="!jobs.length" class="empty-small">Your completed work will appear here.</div>
          <button v-for="job in jobs" :key="job.id" class="history-item" :class="{ selected: selectedJobId === job.id }" @click="selectJob(job.id)">
            <span class="state-dot" :class="job.state.toLowerCase()"></span>
            <span><b>{{ prettyMode(job.mode) }}</b><small>{{ job.stage }} · {{ job.progress }}%</small></span>
            <time>{{ new Date(job.createdAt).toLocaleDateString([], { month: 'short', day: 'numeric' }) }}</time>
          </button>
        </aside>

        <article class="result panel">
          <div v-if="!selectedJob" class="empty-state"><span>✦</span><h2>Your analysis canvas is ready</h2><p>Add a video, choose an analysis lens, and create an evidence-backed brief.</p></div>
          <template v-else>
            <div class="result-top">
              <div><p class="step">{{ selectedJob.mode }} · {{ selectedJob.detail }}</p><h2>{{ result?.title || selectedVideo?.title || 'Analyzing video' }}</h2></div>
              <div class="result-actions" v-if="selectedJob.state === 'COMPLETED'"><button @click="rate(1)">♡ Helpful</button><button @click="download('markdown')">↓ Markdown</button><button @click="download('docx')">↓ Word</button></div>
            </div>
            <div v-if="isRunning" class="progress-card">
              <div class="progress-copy"><span class="spinner"></span><div><b>{{ selectedJob.message }}</b><small>{{ selectedJob.stage }} · live worker update</small></div><strong>{{ selectedJob.progress }}%</strong></div>
              <div class="progress-track"><i :style="{ width: `${selectedJob.progress}%` }"></i></div>
              <div class="pipeline"><span v-for="stage in ['Ingest','Transcribe','Visuals','Retrieve','Plan','Execute','Critic']" :key="stage">{{ stage }}</span></div>
            </div>
            <div v-else-if="selectedJob.state === 'FAILED'" class="failed-card"><b>Analysis stopped</b><p>{{ selectedJob.error }}</p><button class="primary" @click="retry">Retry analysis</button></div>
            <div v-else-if="result" class="document">
              <section class="summary"><p class="section-label">Executive summary</p><p>{{ result.executiveSummary }}</p></section>
              <section><p class="section-label">Key points</p><ul class="key-points"><li v-for="point in result.keyPoints" :key="point">{{ point }}</li></ul></section>
              <section v-if="result.executionPlan?.length"><p class="section-label">Execution plan</p><ol class="actions"><li v-for="item in result.executionPlan" :key="item">{{ item }}</li></ol></section>
              <section><p class="section-label">Chapters</p><div class="timeline"><article v-for="chapter in result.chapters" :key="chapter.startSeconds"><time>{{ clock(chapter.startSeconds) }}</time><div><h3>{{ chapter.title }}</h3><p>{{ chapter.summary }}</p></div></article></div></section>
              <section><p class="section-label">Evidence trail</p><div class="evidence-grid"><article v-for="item in result.evidence" :key="`${item.timestampSeconds}-${item.claim}`"><span>{{ clock(item.timestampSeconds) }} · {{ item.source }}</span><p>{{ item.claim }}</p></article></div></section>
              <section v-if="result.actionItems?.length"><p class="section-label">Action items</p><ol class="actions"><li v-for="item in result.actionItems" :key="item">{{ item }}</li></ol></section>
              <section v-if="result.quality" class="quality-card"><p class="section-label">Quality review</p><div class="quality-score"><strong>{{ result.quality.score }}</strong><span>/ 100<br>{{ result.quality.passed ? 'Passed' : 'Needs review' }}</span></div><ul><li v-for="check in result.quality.checks" :key="check">✓ {{ check }}</li><li v-for="warning in result.quality.warnings" :key="warning" class="warning">⚠ {{ warning }}</li></ul></section>
              <section class="follow-up">
                <p class="section-label">Ask this video</p>
                <div class="suggestions"><button v-for="item in result.suggestedQuestions" :key="item" @click="question = item">{{ item }}</button></div>
                <div class="conversation"><div v-for="message in conversation" :key="message.id" :class="message.role.toLowerCase()"><b>{{ message.role === 'USER' ? 'You' : 'VideoBrief' }}</b><p>{{ message.content }}</p></div></div>
                <form @submit.prevent="ask"><input v-model="question" placeholder="Ask a follow-up grounded in this analysis…" /><button class="primary">Ask →</button></form>
              </section>
            </div>
          </template>
        </article>
      </section>
    </main>
  </div>
</template>
