# Architecture

VideoBrief uses clear service boundaries so its zero-setup development path and production adapters can evolve independently.

```mermaid
flowchart LR
    Browser[Vue workspace] --> Auth[Opaque session filter]
    Browser --> Uploads[Resumable upload API]
    Browser --> Jobs[Analysis job API]
    Jobs --> Events[SSE event hub]
    Jobs --> Durable[(H2 or PostgreSQL)]
    Jobs --> Limits[Token buckets and idempotency]
    Jobs --> Pipeline[Video analysis pipeline]
    Pipeline --> Gemini[Gemini multimodal understanding]
    Pipeline --> Local[Optional FFmpeg + Tesseract context]
    Pipeline --> Retrieve[Hybrid evidence retriever]
    Retrieve --> Agent["Planner -> Executor -> Critic"]
    Agent --> Retry{Quality passed?}
    Retry -->|No, one retry| Retrieve
    Retry -->|Yes| Result[Structured result]
    Result --> Exports[Markdown + Word]
```

## Main request flow

1. Authentication stores a BCrypt-derived password hash and returns a random opaque token. Only its SHA-256 digest is persisted.
2. Files are split into 5 MB pieces. Missing indexes can be queried and resent; completion verifies the reconstructed byte count.
3. The create-analysis route validates ownership, computes an idempotency fingerprint, persists a queued job, and returns immediately.
4. A bounded executor runs the job. Each stage is saved to the database and broadcast through SSE. Startup recovery resubmits queued and interrupted work.
5. Gemini reads the public YouTube video or uploaded file natively. When enabled, a local adapter adds 30-second keyframes and parallel OCR evidence.
6. The requested goal, transcript/visual evidence, and structured schema drive the first result. The critic scores completeness, chronology, goal coverage, evidence density, and source diversity.
7. A failed critic triggers one targeted evidence-and-revision pass. The round cap bounds model cost and latency.
8. Follow-up questions rank evidence with lexical overlap plus a local vector cosine score, then ask Gemini to verify the answer against the original video.

## Adapter status

| Concern | Tested default | Production evolution |
|---|---|---|
| Database | H2 file or memory | PostgreSQL from Compose |
| Media | Confined local filesystem | MinIO adapter |
| Queue/checkpoint | Bounded executor + database recovery | Durable broker + Redis hot state |
| Retrieval | Local lexical/hashed-vector hybrid | Embeddings + Qdrant |
| Rate limit | In-process token buckets | Redis-distributed token buckets |
| Video context | Gemini native multimodal | Optional FFmpeg/yt-dlp/Tesseract enrichment |

The Compose services make the external dependencies easy to start, but the current code does not falsely require or claim an adapter that has not been connected. The interfaces and data boundaries are intentionally placed where those replacements belong.