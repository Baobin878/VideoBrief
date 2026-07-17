# VideoBrief

> Turn long videos into structured, evidence-backed knowledge.

VideoBrief is a full-stack AI video intelligence workspace. It accepts an uploaded video or a public YouTube URL, runs a durable multimodal analysis job, and produces chapters, timestamped evidence, action items, follow-up answers, and editable Markdown or Word reports.

The application includes a zero-cost demo pipeline for local exploration and a Gemini-powered pipeline for real video understanding.

## Highlights

- Multimodal video analysis with Google Gemini
- Four analysis modes for different research goals
- Timestamped chapters, evidence, key points, and action items
- Grounded follow-up questions using hybrid evidence retrieval
- Planner, executor, and critic workflow with one bounded revision pass
- Resumable 5 MB uploads and public YouTube URL ingestion
- Asynchronous processing with durable job state and live SSE progress
- Local accounts, hashed passwords, opaque sessions, and per-user data isolation
- Markdown and editable Word (`.docx`) export
- Demo mode that runs without an API key

## Architecture

```mermaid
flowchart LR
    UI["Vue 3 workspace"] --> API["Spring Boot REST API"]
    UI <-->|"Server-Sent Events"| Events["Live job progress"]

    API --> Auth["Spring Security<br/>opaque sessions"]
    API --> Media["Upload and URL ingestion"]
    API --> Jobs["Durable analysis jobs"]

    Media --> Storage["Local media storage"]
    Jobs --> DB[("H2 / PostgreSQL")]
    Jobs --> Guardrails["Idempotency, rate limits, retries"]
    Jobs --> Pipeline["Analysis pipeline"]

    Pipeline --> Gemini["Gemini multimodal AI"]
    Pipeline --> Context["Optional FFmpeg, yt-dlp, Tesseract"]
    Gemini --> Retrieval["Hybrid evidence retrieval"]
    Context --> Retrieval
    Retrieval --> Agents["Planner -> Executor -> Critic"]
    Agents --> Results["Structured analysis"]
    Results --> Export["Markdown and Word reports"]
    Results --> Followup["Grounded follow-up Q&A"]
```

### Processing flow

1. The client registers a video from a public URL or resumes a chunked upload.
2. The API validates ownership and the source, creates an idempotent job, persists it, and returns immediately.
3. A bounded background executor processes the job while SSE events update the browser in real time.
4. Gemini analyzes speech, visuals, slide text, and chronology. Optional local tools add keyframes and OCR context.
5. The pipeline builds a structured result and a critic scores completeness, evidence quality, chronology, and goal coverage.
6. Low-scoring output receives one targeted revision pass, keeping model cost and latency bounded.
7. Results are stored for follow-up retrieval, feedback, retry, and document export.

More detail is available in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Technology stack

| Layer | Technologies |
|---|---|
| Frontend | Vue 3, Vite, JavaScript, Fetch API, Server-Sent Events |
| Backend | Java 21, Spring Boot 3.5, Spring Security, Spring Data JPA, Bean Validation |
| AI | Google Gen AI Java SDK, Gemini multimodal models, structured JSON generation |
| Data | H2 for local development, PostgreSQL-ready persistence |
| Documents | Apache POI for editable Word export, Markdown generation |
| Media | Resumable uploads, yt-dlp, FFmpeg, optional Tesseract OCR |
| Operations | Maven, npm, Docker Compose, health checks, graceful shutdown |
| Testing | JUnit 5, Spring Boot Test, MockMvc, Spring Security Test |

## Engineering skills demonstrated

- Full-stack application design with clear frontend, API, domain, and infrastructure boundaries
- REST API design, validation, consistent error responses, and authenticated resource ownership
- Secure password hashing and random opaque session-token authentication
- Asynchronous job orchestration, state-machine persistence, startup recovery, and SSE streaming
- AI system design with structured outputs, rate limiting, exponential backoff, quality evaluation, and bounded retries
- Multimodal prompting and evidence-grounded retrieval for reliable follow-up answers
- Safe public URL validation, resumable file transfer, storage confinement, and request deduplication
- Relational data modeling with JPA and development-to-production database adapters
- Automated integration testing across authentication, upload, analysis, retrieval, and document export
- Production-oriented configuration through environment variables and optional containerized services

## Run locally

### Requirements

- JDK 21
- Node.js 22 or newer
- A Gemini API key only if using the real AI pipeline
- Optional: FFmpeg, yt-dlp, and Tesseract for local media enrichment

### 1. Configure the application

Copy `.env.example` to `.env`.

For a no-key local demo:

```env
AI_PROVIDER=demo
```

For real Gemini analysis:

```env
AI_PROVIDER=gemini
GOOGLE_API_KEY=your-api-key
GEMINI_MODEL=gemini-3.5-flash
```

Never commit your `.env` file or API key.

### 2. Start the backend

From PowerShell:

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-21'
.\scripts\start-backend.ps1
```

The API starts at `http://localhost:8080`.

### 3. Start the frontend

In another PowerShell terminal:

```powershell
.\scripts\start-client.ps1
```

Open `http://localhost:5173`, create a local account, and add a video.

## Verify the project

```powershell
Set-Location server
.\mvnw.cmd test

Set-Location ..\client
npm install
npm run build
```

The backend tests cover authentication errors, protected ownership, resumable upload storage, URL security, analysis quality, hybrid retrieval, and Markdown/Word export. A live Gemini smoke test is opt-in so the normal test suite does not consume API quota.

## Optional services

`docker-compose.yml` provides PostgreSQL, Redis, MinIO, and Qdrant for future production adapters:

```powershell
docker compose up -d
```

The current zero-setup development path uses H2, local media storage, an in-process executor, and local hybrid retrieval. The architecture keeps those boundaries explicit so external adapters can be introduced independently.

## Repository structure

```text
VideoBrief/
|- client/                  Vue 3 application
|- server/                  Spring Boot API and test suite
|  `- src/main/java/
|     |- auth/              Accounts, sessions, security filter
|     |- video/             URL ingestion, uploads, media storage
|     |- analysis/          Jobs, Gemini pipeline, retrieval, exports
|     `- config/            Security and async configuration
|- docs/                    Architecture documentation
|- scripts/                 Local startup helpers
|- docker-compose.yml       Optional infrastructure services
`- .env.example             Safe configuration template
```

## Security notes

- API keys and local environment files are ignored by Git.
- Passwords are stored using adaptive password hashing.
- Session tokens are random; only their SHA-256 digests are persisted.
- Public video URLs are validated to reject private-network and unsafe destinations.
- Uploaded media is confined to application-controlled storage paths.

## License

This project is available under the [MIT License](LICENSE).