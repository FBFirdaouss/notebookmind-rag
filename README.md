# NotebookMind

**Assistant pedagogique RAG + GraphRAG pour etudiants.** Importez jusqu'a 4 documents PDF/DOCX
par notebook, interrogez-les, obtenez des reponses sourcees, et explorez le graphe des concepts.

> **Statut : etape 12/12 — projet termine.** Authentification JWT, notebooks (CRUD, isolation,
> quota atomique de 4 documents), import documentaire (PDF/DOCX, GridFS, extraction, chunking),
> embeddings Gemini, index ChromaDB, ingestion asynchrone, chat RAG source avec memoire, citations
> et refus explicite, extraction et exploration du graphe, fusion hybride RRF et comparaison des
> trois modes, applications Web et Mobile, evaluation RAGAS puis durcissement final sont
> implementes et verifies de bout en bout (voir [`docs/17-hardening-demo.md`](docs/17-hardening-demo.md)).

---

## 1. Stack technique

| Couche | Technologies |
|---|---|
| Backend | Java 21, Spring Boot 3.5.16, Spring Security, Validation, Actuator |
| Auth | JWT access 15 min, refresh opaque rotatif 7 j (hache SHA-256), BCrypt 12 |
| IA | LangChain4j 1.25.0, Gemini (`gemini-3.5-flash-lite`), embeddings `gemini-embedding-001` |
| Donnees | MongoDB 9.x (metier + graphe + GridFS), ChromaDB 1.5.9 (vecteurs) |
| Extraction | Apache Tika 4.3.0, PDFBox 3.0.8 (pages), POI 6.0.0 (DOCX) |
| Web | React 19 + Vite 6 + React Router DOM 7 (JavaScript), Vitest 5, CSS maison |
| Mobile | React Native 0.88.2 + Expo SDK 58 (JavaScript), Jest 30, SecureStore |
| Evaluation | Python 3.12 + RAGAS 0.4.4 |

---

## 2. Prerequis

- **JDK 21** — `C:\Program Files\Java\jdk-21` (le PATH peut pointer vers une JVM plus recente ;
  les scripts forcent `JAVA_HOME` sur le JDK 21).
- **Maven 3.9+**
- **Node.js 22+ / npm 11+**
- **uv** (Python 3.12 pour ChromaDB et RAGAS) : <https://docs.astral.sh/uv/>
- **MongoDB Community 9.x** installe comme service Windows.
- **Cle Gemini** : <https://aistudio.google.com/apikey> (requise a l'etape 5).

Verification :

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\check-prerequisites.ps1
```

---

## 3. Demarrage rapide

```powershell
# 1. Variables d'environnement
Copy-Item .env.example .env
# editer .env : GEMINI_API_KEY, JWT_SECRET

# 2. MongoDB
powershell -ExecutionPolicy Bypass -File .\scripts\start-mongo.ps1

# 3. ChromaDB (cree le venv Python 3.12 si besoin)
powershell -ExecutionPolicy Bypass -File .\scripts\start-chroma.ps1

# 4. Backend (Java 21 force par le script)
powershell -ExecutionPolicy Bypass -File .\scripts\start-backend.ps1

# 5. Frontend Web (dans un autre terminal ; installe npm au premier lancement)
powershell -ExecutionPolicy Bypass -File .\scripts\start-web.ps1

# 6. Application mobile (dans un autre terminal ; QR code Expo Go ou touche a/i)
powershell -ExecutionPolicy Bypass -File .\scripts\start-mobile.ps1
```

Resultats attendus :

| URL | Resultat |
|---|---|
| `http://localhost:8080/actuator/health` | `{"status":"UP"}` (MongoDB inclus) |
| `http://127.0.0.1:8000/api/v2/heartbeat` | heartbeat ChromaDB |
| `http://localhost:8080/swagger-ui.html` | documentation OpenAPI interactive |
| `http://localhost:8080/v3/api-docs` | specification JSON |
| `http://localhost:5173` | interface Web React (proxy `/api` vers le backend) |
| `http://localhost:8080/api/v1/notebooks` | `401` ProblemDetail `UNAUTHORIZED` (protection active) |

Tests :

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21'

# Tests unitaires + contexte Spring (78 tests)
mvn -f backend/pom.xml test

# Tests unitaires + integration MongoDB/GridFS/Chroma via failsafe
# (AuthFlowIT, NotebookFlowIT, DocumentFlowIT, ChatFlowIT, GraphFlowIT,
#  HybridFlowIT, ChromaVectorStoreIT : 32 tests + 1 ignore si Chroma est arrete)
mvn -f backend/pom.xml verify

# Tests frontend Web (Vitest + Testing Library : 28 tests, build et audit inclus)
npm --prefix web test
npm --prefix web run build
npm --prefix web audit

# Tests mobile (Jest : 25 tests, doctor Expo et audit inclus)
Push-Location mobile; npm test; npx expo-doctor; npm audit; Pop-Location

# Tests evaluation (pytest : 14 tests ; lance ensuite une execution complete avec le script)
.venv-eval\Scripts\python.exe -m pytest evaluation/tests -q
powershell -ExecutionPolicy Bypass -File .\scripts\run-evaluation.ps1
```

> Les tests d'integration utilisent la base `notebookmind_test` et necessitent MongoDB demarre.
> `ChromaVectorStoreIT` necessite ChromaDB ; s'il est absent, ce test est ignore et la suite reste
> verte. Avec Chroma demarre, aucun test n'est ignore.

### Verifier l'authentification manuellement

```powershell
$body = @{ email = 'demo@test.local'; password = 'MotDePasse123'; displayName = 'Demo' } | ConvertTo-Json
$auth = Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/auth/register `
        -ContentType 'application/json' -Body $body
$auth.accessToken

Invoke-RestMethod -Uri http://localhost:8080/api/v1/users/me `
        -Headers @{ Authorization = "Bearer $($auth.accessToken)" }
```

Resultat attendu : un `accessToken`, un `refreshToken`, puis le profil `demo@test.local`.

### Verifier les notebooks manuellement

```powershell
$token = $auth.accessToken
$headers = @{ Authorization = "Bearer $token" }

$notebook = Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/notebooks `
        -Headers $headers -ContentType 'application/json' `
        -Body (@{ title = 'Cours reseaux'; description = 'Chapitre TCP/IP' } | ConvertTo-Json)

Invoke-RestMethod -Uri http://localhost:8080/api/v1/notebooks -Headers $headers
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/notebooks/$($notebook.id)/stats" -Headers $headers
```

Resultat attendu : page avec un notebook, `documentCount=0`, `documentLimit=4`,
`remainingDocuments=4`.

### Verifier l'import documentaire manuellement

```powershell
$token = $auth.accessToken
$headers = @{ Authorization = "Bearer $token" }

# Upload d'un PDF ou DOCX (multipart, partie "file")
curl.exe -X POST -H "Authorization: Bearer $token" `
  -F "file=@C:\cours.pdf;type=application/pdf" `
  http://localhost:8080/api/v1/notebooks/$($notebook.id)/documents

# Statut d'un document (polling jusqu'a READY ou FAILED)
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/notebooks/$($notebook.id)/documents/<docId>/status" `
        -Headers $headers

# Reindexation sans re-upload
Invoke-RestMethod -Method Post `
        -Uri "http://localhost:8080/api/v1/notebooks/$($notebook.id)/documents/<docId>/reindex" `
        -Headers $headers
```

Resultat attendu : l'upload repond `201` avec le statut `UPLOADED`, puis le polling atteint
`READY` (extraction + embeddings + index Chroma). `pageCount` est reel pour un PDF, `0` pour un
DOCX, et `chunkCount > 0`. Un fichier corrompu atteint `FAILED` : le fichier est conserve pour une
reindexation, et la place reste consommee. Le detail du pipeline est dans
[`docs/10-ingestion.md`](docs/10-ingestion.md).

### Verifier le chat RAG manuellement

```powershell
$token = $auth.accessToken
$headers = @{ Authorization = "Bearer $token" }

$conversation = Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/api/v1/notebooks/$($notebook.id)/conversations" `
  -Headers $headers -ContentType 'application/json' -Body '{}'

$ask = Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/api/v1/conversations/$($conversation.id)/messages" `
  -Headers $headers -ContentType 'application/json' `
  -Body (@{
      question = 'Difference entre TCP et UDP ?'
      mode = 'RAG'
      clientRequestId = [guid]::NewGuid().ToString()
  } | ConvertTo-Json)

# Poller jusqu'a COMPLETED (ou FAILED)
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/conversations/$($conversation.id)/messages/$($ask.answer.id)" `
  -Headers $headers
```

Resultat attendu : `202` immediat avec `answer.status=PENDING`, puis une reponse `COMPLETED`
avec `grounded=true` et des `sources` reelles (document, page, extrait). Sans document dans le
notebook, la reponse est un refus explicite avec `grounded=false` et aucune source. Le detail est
dans [`docs/11-chat-rag.md`](docs/11-chat-rag.md).

### Verifier le GraphRAG manuellement

```powershell
$token = $auth.accessToken
$headers = @{ Authorization = "Bearer $token" }

# 1. Construire ou reconstruire le graphe (asynchrone)
Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/api/v1/notebooks/$($notebook.id)/graph/reindex" `
  -Headers $headers

# 2. Suivre le statut jusqu'a INDEXED, puis explorer
$graph = Invoke-RestMethod `
  -Uri "http://localhost:8080/api/v1/notebooks/$($notebook.id)/graph" `
  -Headers $headers
$graph.status   # INDEXING -> INDEXED
$graph.nodes    # entites avec alias et preuves
$graph.edges    # relations fusionnees

# 3. Rechercher une entite et afficher son voisinage sur 2 sauts
$search = Invoke-RestMethod `
  -Uri "http://localhost:8080/api/v1/notebooks/$($notebook.id)/graph/search?q=TCP" `
  -Headers $headers
Invoke-RestMethod `
  -Uri "http://localhost:8080/api/v1/notebooks/$($notebook.id)/graph/entities/$($search.nodes[0].id)?depth=2" `
  -Headers $headers

# 4. Poser une question en mode GRAPH_RAG
$conversation = Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/api/v1/notebooks/$($notebook.id)/conversations" `
  -Headers $headers -ContentType 'application/json' -Body '{}'

$ask = Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/api/v1/conversations/$($conversation.id)/messages" `
  -Headers $headers -ContentType 'application/json' `
  -Body (@{
      question = 'Que garantit le protocole TCP ?'
      mode = 'GRAPH_RAG'
      clientRequestId = [guid]::NewGuid().ToString()
  } | ConvertTo-Json)
```

Resultat attendu : le graphe passe `INDEXING` puis `INDEXED` avec des noeuds et aretes issus des
documents. Une question couverte renvoie `grounded=true` avec des sources reelles ; une question
hors graphe renvoie le refus type. Si le graphe n'est pas encore `INDEXED`, la reponse est
`FAILED` avec `errorCode=GRAPH_NOT_INDEXED` : relancez la reindexation. Le detail est dans
[`docs/12-graph-rag.md`](docs/12-graph-rag.md).

### Verifier l'hybride et comparer les modes manuellement

```powershell
$token = $auth.accessToken
$headers = @{ Authorization = "Bearer $token" }

# 1. Question en mode HYBRID (necessite des documents READY)
$ask = Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/api/v1/conversations/$($conversation.id)/messages" `
  -Headers $headers -ContentType 'application/json' `
  -Body (@{
      question = 'Que garantit le protocole TCP ?'
      mode = 'HYBRID'
      clientRequestId = [guid]::NewGuid().ToString()
  } | ConvertTo-Json)

# Poller jusqu'a COMPLETED comme pour RAG / GRAPH_RAG
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/conversations/$($conversation.id)/messages/$($ask.answer.id)" `
  -Headers $headers

# 2. Comparer les preuves des trois modes (synchrone, sans generation LLM)
Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/api/v1/notebooks/$($notebook.id)/retrieval/compare" `
  -Headers $headers -ContentType 'application/json' `
  -Body (@{ question = 'Que garantit le protocole TCP ?' } | ConvertTo-Json)
```

Resultat attendu : le chat `HYBRID` repond avec des sources issues de la fusion RRF (ou se rabat
proprement sur le vectoriel si le graphe n'est pas `INDEXED`). La comparaison renvoie trois entrees
`RAG`, `GRAPH_RAG`, `HYBRID`, chacune avec son statut, ses passages, ses faits et sa latence. Le
detail est dans [`docs/13-hybrid-rag.md`](docs/13-hybrid-rag.md).

### Verifier le frontend Web manuellement

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\start-web.ps1
# puis ouvrir http://localhost:5173
```

Resultat attendu : inscription/connexion, tableau de bord des notebooks, imports avec suivi
d'ingestion, chat dans les trois modes avec citations cliquables vers les sources, exploration
du graphe (recherche, voisinage, reindexation) et comparaison des preuves des trois modes. Le
detail est dans [`docs/14-web-frontend.md`](docs/14-web-frontend.md).

### Verifier l'application mobile manuellement

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\start-mobile.ps1
# Scanner le QR code avec Expo Go (appareil physique : EXPO_PUBLIC_API_BASE_URL=http://<IP-LAN>:8080)
# ou appuyer sur a (emulateur Android, defaut 10.0.2.2:8080) / i (simulateur iOS)
```

Resultat attendu : meme parcours que le Web (authentification persistante en SecureStore,
notebooks, import de document via le selecteur natif avec suivi d'ingestion, chat dans les trois
modes avec citations touchables, graphe en listes avec recherche et voisinage, comparaison des
preuves). Le detail est dans [`docs/15-mobile.md`](docs/15-mobile.md).

### Verifier l'evaluation RAGAS manuellement

```powershell
# MongoDB, ChromaDB et backend demarres (scripts start-mongo / start-chroma / start-backend)
powershell -ExecutionPolicy Bypass -File .\scripts\run-evaluation.ps1
# Sortie : evaluation/runs/<horodatage>/{results.jsonl, metrics.json, report.md}
```

Resultat attendu : les documents du corpus passent `READY`, le graphe `INDEXED`, les 8 questions
sont posees dans les trois modes, puis RAGAS produit les scores moyens par mode et le detail par
question. Premiere execution reelle (2026-12-12) : fidelite RAG 1.000, GraphRAG 0.875 (un refus
propre), Hybride 0.988. Le detail est dans [`docs/16-evaluation-ragas.md`](docs/16-evaluation-ragas.md).

---

## 4. Configuration

Toutes les valeurs sont surchargeables par variables d'environnement (voir `.env.example` et
`backend/src/main/resources/application.yml`). Les secrets ne sont **jamais** commites :
`.env` et `application-local.yml` sont ignores par git.

| Variable | Defaut | Role |
|---|---|---|
| `GEMINI_API_KEY` | — | Cle Gemini (chat + embeddings) |
| `GEMINI_CHAT_MODEL` | `gemini-3.5-flash-lite` | Modele de generation |
| `GEMINI_EMBEDDING_MODEL` | `gemini-embedding-001` | Modele d'embeddings |
| `GEMINI_EMBEDDING_DIMENSIONS` | `768` | Dimension des vecteurs |
| `MONGODB_URI` | `mongodb://localhost:27017/notebookmind` | Base metier |
| `CHROMA_URL` | `http://127.0.0.1:8000` | Serveur ChromaDB |
| `CHROMA_TENANT` | `default_tenant` | Tenant Chroma |
| `CHROMA_DATABASE` | `default_database` | Base Chroma |
| `JWT_SECRET` | — | Secret HMAC Base64 (>= 32 octets decodes ; generation : voir `.env.example`) |
| `EVAL_API_TOKEN` | — | Jeton du service RAGAS |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,http://localhost:8081` | Origines Web/Mobile |

---

## 5. Structure

```
notebookmind/
├── backend/          Spring Boot (monolithe modulaire, package-by-feature)
├── web/              React + Vite + React Router (etape 9, termine)
├── mobile/           Expo + React Native (etape 10, termine)
├── evaluation/       Python + RAGAS (etape 11, termine)
├── docs/             architecture, modele de donnees, API, runbook
├── scripts/          demarrage local MongoDB / ChromaDB / backend / web / mobile
└── .env.example
```

Detail du backend :

```
com.notebookmind
├── common/       configuration, erreurs RFC 7807, utilitaires, pagination
├── security/     JWT, filtre d'authentification, CORS, entry points
│   └── auth/     inscription, login, rotation des refresh tokens
├── user/         comptes, profil courant
├── notebook/     notebooks + quota de 4 documents (etape 3)
├── document/     upload, extraction, chunking, ingestion asynchrone (etapes 4-5)
├── embedding/    Gemini embeddings (etape 5)
├── vectorstore/  abstraction + ChromaDB (etape 5)
├── rag/          retrieval vectoriel, hybride, citations (etapes 6-8)
├── graph/        extraction et exploration du graphe (etape 7)
├── chat/         conversations + reponses asynchrones (etape 6)
└── evaluation/   API reservee a RAGAS (etape 11)
```

---

## 6. Contrat de chat asynchrone (phase 1)

Le chat est **asynchrone des la phase 1** :

1. `POST /api/v1/conversations/{id}/messages` cree la question `COMPLETED` et la reponse
   `PENDING`, puis repond **202** avec `conversation`, `question`, `answer` et `replayed`.
2. Le backend traite la question dans un executeur dedie (`aiExecutor`, concurrence 2).
3. Le client interroge `GET /api/v1/conversations/{id}/messages/{answerId}` toutes les ~1 s.
4. Statuts : `PENDING` -> `RETRIEVING` -> `GENERATING` -> `COMPLETED` (ou `FAILED`).
5. `clientRequestId` est unique par conversation : un rejeu renvoie **200** avec les memes
   identifiants, sans creer de doublon.
6. Les messages en cours sont marques `FAILED` au redemarrage (aucune reponse fantome).
7. Les trois modes `RAG`, `GRAPH_RAG` et `HYBRID` sont acceptes ; le mode est conserve sur la
   question et la reponse. `HYBRID` se rabat explicitement sur une source disponible si l'autre
   manque (voir [`docs/13-hybrid-rag.md`](docs/13-hybrid-rag.md)).

Ce contrat fonctionne a l'identique sur Web et Mobile, sans dependance au streaming HTTP.
Le streaming token par token pourra etre ajoute plus tard pour le Web.

---

## 7. Feuille de route

| Etape | Contenu | Statut |
|---|---|---|
| 1 | Socle backend, MongoDB, erreurs, OpenAPI, scripts | **Termine** |
| 2 | Authentification JWT (access + refresh rotatif) | **Termine** |
| 3 | Notebooks, isolation, quota atomique de 4 documents | **Termine** |
| 4 | Upload, extraction PDF/DOCX, chunking | **Termine** |
| 5 | Gemini embeddings, ChromaDB, ingestion asynchrone | **Termine** |
| 6 | Chat RAG asynchrone, memoire, citations, refus | **Termine** |
| 7 | GraphRAG : extraction, resolution, exploration | **Termine** |
| 8 | Hybrid Retrieval (RRF) + comparaison des modes | **Termine** |
| 9 | Frontend Web React | **Termine** |
| 10 | Application Mobile Expo | **Termine** |
| 11 | Evaluation RAGAS + rapports | **Termine** |
| 12 | Durcissement, documentation, demo | **Termine** |

---

## 8. Securite

- API stateless, JWT Bearer, aucun cookie de session.
- Routes publiques limitees a `/actuator/health`, `/actuator/info` et OpenAPI.
- Erreurs 5xx sans stack trace ; `traceId` renvoye dans l'en-tete `X-Request-Id`.
- Upload : type reel Tika (magic bytes), taille (15 Mo), SHA-256 anti-doublon et quota backend.
- Isolation stricte `ownerId` / `notebookId`, verifiee par `NotebookFlowIT`, `DocumentFlowIT`,
  `ChatFlowIT`, `GraphFlowIT` et `HybridFlowIT` (404 pour un compte etranger, jamais 403), y
  compris sur l'API de comparaison des modes.
- Citations validees cote serveur : marqueurs inventes supprimes, aucune page fabriquee, refus
  explicite apres une relance stricte ; GraphRAG ne bascule jamais sur le vectoriel, et l'hybride
  ne conserve que les faits dont un passage de preuve a survecu au budget.
- Suppression d'un notebook : documents, chunks, fichiers GridFS, collection Chroma,
  conversations, messages, noeuds et aretes du graphe nettoyes avant le notebook.
- Secrets uniquement en variables d'environnement.

Documentation detaillee : [`docs/01-architecture.md`](docs/01-architecture.md),
[`docs/07-security.md`](docs/07-security.md), [`docs/08-notebooks.md`](docs/08-notebooks.md),
[`docs/09-documents.md`](docs/09-documents.md), [`docs/10-ingestion.md`](docs/10-ingestion.md),
[`docs/12-graph-rag.md`](docs/12-graph-rag.md),
[`docs/13-hybrid-rag.md`](docs/13-hybrid-rag.md),
[`docs/14-web-frontend.md`](docs/14-web-frontend.md),
[`docs/15-mobile.md`](docs/15-mobile.md),
[`docs/16-evaluation-ragas.md`](docs/16-evaluation-ragas.md),
[`docs/17-hardening-demo.md`](docs/17-hardening-demo.md).
