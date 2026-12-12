# NotebookMind

**An intelligent document assistant for students.** Create notebooks, upload up to
4 PDF or DOCX documents per notebook, ask questions in natural language, and get
answers **with citations** pointing to the exact document, page and excerpt used.
If the answer is not in the documents, the application says so explicitly instead
of inventing a source.

NotebookMind combines three retrieval modes — classic vector **RAG**, **GraphRAG**
over a knowledge graph, and a **Hybrid** fusion of both — on one backend serving a
React web app and an Expo mobile app, with a Python/RAGAS evaluation harness.

## Features

- **Notebooks with strict isolation** — each user only ever sees their own
  notebooks; foreign ids return `404`, never `403`. The 4-document limit per
  notebook is enforced atomically on the server.
- **Asynchronous ingestion** — upload → text extraction → chunking → Gemini
  embeddings → ChromaDB indexing, plus entity/relationship extraction into a
  knowledge graph stored in MongoDB. Progress is followed by polling
  (`READY`, graph `INDEXED`).
- **Sourced chat** — asynchronous questions (`202` + `PENDING` + polling) with
  conversation memory, idempotent submissions (`clientRequestId`) and server-side
  citation validation. Invented markers are removed; after one strict retry the
  assistant explicitly refuses (`grounded=false`) instead of hallucinating.
- **Three comparable retrieval modes**: `RAG` (vector similarity), `GRAPH_RAG`
  (graph facts with proof passages, never falling back to vectors) and `HYBRID`
  (deterministic Reciprocal Rank Fusion, `k=60`, graph weight `0.8`).
- **Knowledge graph exploration** — overview, entity search and neighbourhood
  traversal in the web app; searchable lists on mobile. The graph is a
  rebuildable index: MongoDB chunks and documents remain the source of truth.
- **Retrieval comparison API** — `POST /notebooks/{id}/retrieval/compare`
  returns, for one question, the evidence of the three modes (statuses,
  passages, facts, latency) without generating an answer; one embedding is
  shared by RAG and Hybrid.
- **Web and mobile clients** with the same contract: JWT access tokens
  (15 min) + rotating opaque refresh tokens (7 days, SHA-256 hashed), mobile
  tokens stored in the secure enclave (`expo-secure-store`).
- **RAGAS evaluation** — a Python harness that runs the real product path
  (register → upload → chat per mode → polling) and scores faithfulness,
  answer relevancy, context precision and context recall.

## How it works

```
PDF / DOCX upload
      │
      ▼
Type detection (Apache Tika) ──► text extraction (PDFBox pages / POI paragraphs)
      │
      ▼
Chunking (700 tokens, 120 overlap)
      │
      ├──► Embeddings (Gemini) ──► ChromaDB ──► vector retrieval        (RAG)
      │
      └──► Entity & relationship extraction (LLM, strict JSON)
                    ──► resolution ──► knowledge graph in MongoDB        (GraphRAG)

Question ──► Hybrid mode: RRF fusion of vector passages + graph passages
                    │
                    ▼
        Google Gemini (grounded prompt, cited sources only)
                    │
                    ▼
        Answer + citations [S1], [S2]…  — or an explicit refusal
```

## Technology stack

| Layer | Technologies |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Spring Security, Validation, Actuator, OpenAPI |
| Auth | JWT access (15 min) + rotating refresh token (7 days, hashed), BCrypt |
| AI | LangChain4j, Google Gemini (`gemini-3.5-flash-lite`), embeddings `gemini-embedding-001` (768 dims) |
| Data | MongoDB (business data, GridFS files, knowledge graph), ChromaDB (vectors) |
| Documents | Apache Tika (type detection), PDFBox (PDF pages), Apache POI (DOCX) |
| Web | React 19, Vite 6, React Router 7, Vitest + Testing Library |
| Mobile | React Native 0.88, Expo SDK 58, Jest |
| Evaluation | Python 3.12, RAGAS 0.4.4, Pytest |

## Repository structure

```
notebookmind/
├── backend/       Spring Boot modular monolith (package-by-feature)
│   └── src/main/java/com/notebookmind/
│       ├── common/      config, RFC 7807 errors, utilities, pagination
│       ├── security/    JWT filter, auth endpoints, refresh rotation
│       ├── user/        accounts and current profile
│       ├── notebook/    notebooks, atomic 4-document quota, graph status
│       ├── document/    upload, extraction, chunking, async ingestion
│       ├── embedding/   Gemini embeddings + fingerprint
│       ├── vectorstore/ ChromaDB adapter
│       ├── rag/         vector retrieval, hybrid RRF, prompts, citations
│       ├── graph/       extraction, resolution, exploration, GraphRAG chat
│       └── chat/        conversations, async messages, polling states
├── web/           React + Vite single-page application
├── mobile/        Expo (React Native) application
├── evaluation/    RAGAS harness: corpus generator, dataset, client, reports
└── scripts/       local startup scripts (MongoDB, ChromaDB, backend, web, mobile, evaluation)
```

## Prerequisites

- **JDK 21** and **Maven 3.9+**
- **Node.js 22+ / npm 11+**
- **uv** (creates the Python 3.12 environments for ChromaDB and evaluation)
- **MongoDB 9.x** installed as a local Windows service
- **A Gemini API key**: https://aistudio.google.com/apikey

Check your environment:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\check-prerequisites.ps1
```

## Configuration

Copy `.env.example` to `.env` (git-ignored) and fill in the values. Secrets are
only ever read from environment variables.

| Variable | Default | Purpose |
|---|---|---|
| `GEMINI_API_KEY` | — | Gemini key (chat + embeddings) |
| `GEMINI_CHAT_MODEL` | `gemini-3.5-flash-lite` | Generation model |
| `GEMINI_EMBEDDING_MODEL` | `gemini-embedding-001` | Embedding model |
| `GEMINI_EMBEDDING_DIMENSIONS` | `768` | Vector dimension |
| `MONGODB_URI` | `mongodb://localhost:27017/notebookmind` | MongoDB |
| `CHROMA_URL` | `http://127.0.0.1:8000` | ChromaDB server |
| `JWT_SECRET` | — | HMAC secret, Base64 decoding to **at least 32 bytes** |
| `EVAL_API_TOKEN` | — | Reserved evaluation token |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,http://localhost:8081` | Web / Expo origins |

Generate a compliant `JWT_SECRET` with PowerShell:

```powershell
$b=New-Object byte[] 48; $rng=[Security.Cryptography.RandomNumberGenerator]::Create(); $rng.GetBytes($b); [Convert]::ToBase64String($b)
```

## Quick start

Run each service in its own terminal, in this order:

```powershell
Copy-Item .env.example .env   # then edit .env: GEMINI_API_KEY, JWT_SECRET

powershell -ExecutionPolicy Bypass -File .\scripts\start-mongo.ps1
powershell -ExecutionPolicy Bypass -File .\scripts\start-chroma.ps1
powershell -ExecutionPolicy Bypass -File .\scripts\start-backend.ps1
powershell -ExecutionPolicy Bypass -File .\scripts\start-web.ps1
powershell -ExecutionPolicy Bypass -File .\scripts\start-mobile.ps1   # optional
```

| URL | What you get |
|---|---|
| `http://localhost:5173` | Web application |
| `http://localhost:8080/actuator/health` | Backend health (`{"status":"UP"}`) |
| `http://localhost:8080/swagger-ui.html` | Interactive OpenAPI documentation |
| `http://127.0.0.1:8000/api/v2/heartbeat` | ChromaDB heartbeat |

## Demo walkthrough

1. Create an account and a notebook.
2. In **Documents**, upload a PDF or DOCX course file and wait for the `Ready`
   status, then for the graph badge to show **Graph ready**.
3. In **Chat**, ask a question covered by the document in RAG mode, then click a
   citation marker to see the exact source (document, page, excerpt).
4. Ask the same idea in **GraphRAG** mode — answers come only from graph facts
   and their proof passages — then in **Hybrid** mode.
5. Ask a question the document does not answer: the assistant explicitly
   refuses instead of inventing a source.
6. Open the **Graph** tab: search an entity, click a node, and explore its
   neighbourhood. Use the **Comparison** tab to see, for one question, the
   evidence retained by RAG, GraphRAG and Hybrid.

## Main API endpoints (`/api/v1`)

| Area | Endpoints |
|---|---|
| Auth | `POST /auth/register`, `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout`, `GET /users/me` |
| Notebooks | `GET/POST /notebooks`, `GET/PATCH/DELETE /notebooks/{id}`, `GET /notebooks/{id}/stats` |
| Documents | `GET/POST /notebooks/{id}/documents`, `GET .../documents/{id}`, `GET .../status`, `POST .../reindex`, `DELETE .../{id}` |
| Chat | `GET/POST /notebooks/{id}/conversations`, `POST /conversations/{id}/messages` (202), `GET /conversations/{id}/messages`, `GET .../messages/{messageId}` (polling) |
| Graph | `GET /notebooks/{id}/graph`, `GET .../graph/search?q=`, `GET .../graph/entities/{entityId}?depth=2`, `POST .../graph/reindex` |
| Retrieval | `POST /notebooks/{id}/retrieval/compare` |

Errors are RFC 7807 ProblemDetails with `code`, field violations and `traceId`.
Pagination envelope: `{ content, page, size, totalElements, totalPages }`.

## Evaluation (RAGAS)

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\run-evaluation.ps1
```

The harness generates a small corpus (two DOCX files), creates a dedicated
evaluation user and notebook, uploads the corpus, waits for `READY`/`INDEXED`,
asks each dataset question in the three modes through the real chat API, then
scores the answers with RAGAS (faithfulness, answer relevancy, context
precision, context recall). Outputs land in
`evaluation/runs/<timestamp>/` (`results.jsonl`, `metrics.json`, `report.md`).
Use `--skip-ragas` for a collection-only run and `--from-results <file>` to
re-score a previous collection.

## Tests

```powershell
# Backend (unit + integration; integration uses MongoDB notebookmind_test,
# ChromaVectorStoreIT needs a running ChromaDB)
$env:JAVA_HOME='C:\Program Files\Java\jdk-21'
mvn -f backend/pom.xml verify            # 78 unit + 32 integration tests

npm --prefix web test                    # 28 tests
npm --prefix web run build

Push-Location mobile; npm test; npx expo-doctor; Pop-Location   # 25 tests

.venv-eval\Scripts\python.exe -m pytest evaluation/tests -q      # 14 tests
```

## Security and isolation notes

- Stateless API: Bearer JWT access token (15 min) + opaque refresh token
  (7 days) stored SHA-256-hashed and atomically rotated; logout revokes it.
- Every query is filtered by owner and notebook; a foreign notebook returns
  `404`, never `403`. The document quota is enforced by an atomic counter.
- Uploads are validated by real type (Tika magic bytes), size (15 MB) and
  SHA-256 duplicate detection, on top of the server-side quota.
- Citations are validated server-side: invented markers are stripped, pages are
  never fabricated, and ungrounded answers become explicit refusals.
- Secrets live only in environment variables; `.env` is git-ignored.

## Known limits

- Local services only (MongoDB, ChromaDB); no Docker packaging.
- Chat is asynchronous polling everywhere (about 1 s interval, 120 s timeout);
  there is no token streaming.
- The knowledge graph is rebuilt entirely on each change — fine at the scale of
  4 documents per notebook, and it keeps the graph consistent.
- The free Gemini tier rate limit (15 requests/min/model) can slow down heavy
  demos; the backend retries transient `429` responses automatically.
