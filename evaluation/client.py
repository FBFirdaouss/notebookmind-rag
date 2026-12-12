"""Client HTTP du parcours public reel (register -> upload -> chat async -> polling).

Aucun endpoint dedie n'est requis : le harness exerce exactement le meme contrat que le Web
et le Mobile. Les erreurs HTTP sont levees en RuntimeError avec statut et corps tronque.
"""

import time
import uuid
from pathlib import Path

import httpx

PROCESSING_STATUSES = {
    "UPLOADED",
    "VALIDATING",
    "EXTRACTING",
    "CHUNKING",
    "CHUNKED",
    "EMBEDDING",
    "INDEXING_VECTORS",
    "EXTRACTING_GRAPH",
}


class NotebookMindClient:
    def __init__(self, base_url, transport=None, timeout=60.0):
        self.base_url = base_url.rstrip("/")
        self._http = httpx.Client(
            base_url=self.base_url, timeout=timeout, transport=transport
        )
        self._access_token = None

    def close(self):
        self._http.close()

    def _check(self, response, action):
        if response.status_code >= 400:
            body = response.text[:500]
            raise RuntimeError(
                f"{action} a echoue (HTTP {response.status_code}) : {body}"
            )
        return response

    def _headers(self):
        if self._access_token:
            return {"Authorization": f"Bearer {self._access_token}"}
        return {}

    def health(self):
        response = self._http.get("/actuator/health", timeout=10.0)
        return self._check(response, "Controle de sante").json()

    def register_eval_user(self, email, password="Evaluation123", display_name="Evaluation RAGAS"):
        response = self._http.post(
            "/api/v1/auth/register",
            json={
                "email": email,
                "password": password,
                "displayName": display_name,
            },
        )
        data = self._check(response, "Inscription").json()
        self._access_token = data["accessToken"]
        return data

    def create_notebook(self, title, description="Notebook d'evaluation RAGAS"):
        response = self._http.post(
            "/api/v1/notebooks",
            json={"title": title, "description": description},
            headers=self._headers(),
        )
        return self._check(response, "Creation du notebook").json()

    def delete_notebook(self, notebook_id):
        response = self._http.delete(
            f"/api/v1/notebooks/{notebook_id}", headers=self._headers()
        )
        self._check(response, "Suppression du notebook")

    def upload_document(self, notebook_id, path):
        path = Path(path)
        with path.open("rb") as handle:
            files = {"file": (path.name, handle)}
            response = self._http.post(
                f"/api/v1/notebooks/{notebook_id}/documents",
                files=files,
                headers=self._headers(),
            )
        return self._check(response, f"Import de {path.name}").json()

    def list_documents(self, notebook_id):
        response = self._http.get(
            f"/api/v1/notebooks/{notebook_id}/documents", headers=self._headers()
        )
        return self._check(response, "Liste des documents").json()

    def get_notebook(self, notebook_id):
        response = self._http.get(
            f"/api/v1/notebooks/{notebook_id}", headers=self._headers()
        )
        return self._check(response, "Lecture du notebook").json()

    def create_conversation(self, notebook_id):
        response = self._http.post(
            f"/api/v1/notebooks/{notebook_id}/conversations",
            json={},
            headers=self._headers(),
        )
        return self._check(response, "Creation de la conversation").json()

    def ask(self, conversation_id, question, mode):
        response = self._http.post(
            f"/api/v1/conversations/{conversation_id}/messages",
            json={
                "question": question,
                "mode": mode,
                "clientRequestId": str(uuid.uuid4()),
            },
            headers=self._headers(),
        )
        return self._check(response, "Envoi de la question").json()

    def get_message(self, conversation_id, message_id):
        response = self._http.get(
            f"/api/v1/conversations/{conversation_id}/messages/{message_id}",
            headers=self._headers(),
        )
        return self._check(response, "Suivi du message").json()

    def wait_documents_ready(self, notebook_id, timeout_seconds=300, interval=2.0):
        deadline = time.time() + timeout_seconds
        while True:
            documents = self.list_documents(notebook_id)
            failed = [d for d in documents if d.get("status") == "FAILED"]
            if failed:
                details = ", ".join(
                    f"{d.get('filename')} ({d.get('errorCode')})" for d in failed
                )
                raise RuntimeError(f"Ingestion en echec : {details}")
            if documents and all(d.get("status") == "READY" for d in documents):
                return documents
            if time.time() > deadline:
                raise TimeoutError(
                    "Delai depasse en attendant que les documents soient READY."
                )
            time.sleep(interval)

    def wait_graph_indexed(self, notebook_id, timeout_seconds=300, interval=2.0):
        deadline = time.time() + timeout_seconds
        while True:
            notebook = self.get_notebook(notebook_id)
            status = notebook.get("graphStatus")
            if status in ("INDEXED", "FAILED"):
                return status
            if time.time() > deadline:
                return status
            time.sleep(interval)

    def ask_and_wait(self, conversation_id, question, mode, timeout_seconds=180, interval=1.0):
        asked = self.ask(conversation_id, question, mode)
        answer_id = asked["answer"]["id"]
        deadline = time.time() + timeout_seconds
        while True:
            message = self.get_message(conversation_id, answer_id)
            if not message.get("processing"):
                return message
            if time.time() > deadline:
                raise TimeoutError(
                    f"Delai depasse en attendant la reponse ({mode}) : {question}"
                )
            time.sleep(interval)
