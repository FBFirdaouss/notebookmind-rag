import json

import httpx

from client import NotebookMindClient


class FakeBackend:
    """Transport httpx simule : aucun serveur, aucune cle requise."""

    def __init__(self):
        self.message_calls = 0
        self.auth_headers = []

    def handler(self, request):
        self.auth_headers.append(request.headers.get("authorization"))
        path = request.url.path
        if path == "/api/v1/auth/register":
            return httpx.Response(201, json={"accessToken": "eval-token", "user": {"id": "u1"}})
        if path == "/api/v1/notebooks":
            assert request.headers.get("authorization") == "Bearer eval-token"
            return httpx.Response(201, json={"id": "nb1", "graphStatus": "INDEXED"})
        if path == "/api/v1/notebooks/nb1/documents" and request.method == "POST":
            return httpx.Response(
                201, json={"id": "d1", "filename": "reseaux.docx", "status": "UPLOADED"}
            )
        if path == "/api/v1/notebooks/nb1/documents":
            return httpx.Response(
                200, json=[{"id": "d1", "filename": "reseaux.docx", "status": "READY"}]
            )
        if path == "/api/v1/notebooks/nb1/conversations":
            return httpx.Response(201, json={"id": "c1"})
        if path == "/api/v1/conversations/c1/messages" and request.method == "POST":
            body = json.loads(request.content)
            assert body["mode"] == "RAG"
            assert body["clientRequestId"]
            return httpx.Response(
                202,
                json={
                    "answer": {"id": "m1", "processing": True},
                    "question": {"id": "m0"},
                },
            )
        if path == "/api/v1/conversations/c1/messages/m1":
            self.message_calls += 1
            if self.message_calls == 1:
                return httpx.Response(
                    200, json={"id": "m1", "processing": True, "status": "GENERATING"}
                )
            return httpx.Response(
                200,
                json={
                    "id": "m1",
                    "processing": False,
                    "status": "COMPLETED",
                    "grounded": True,
                    "content": "TCP garantit une livraison fiable [S1].",
                    "sources": [
                        {
                            "marker": "[S1]",
                            "filename": "reseaux.docx",
                            "excerpt": "TCP garantit une livraison fiable et ordonnee.",
                        }
                    ],
                },
            )
        if path == "/api/v1/notebooks/nb1" and request.method == "DELETE":
            return httpx.Response(204)
        if path == "/api/v1/notebooks/nb1":
            return httpx.Response(200, json={"id": "nb1", "graphStatus": "INDEXED"})
        return httpx.Response(404, json={"detail": f"route inconnue {path}"})


def test_full_flow_with_fake_transport(tmp_path):
    backend = FakeBackend()
    client = NotebookMindClient(
        "http://test", transport=httpx.MockTransport(backend.handler)
    )
    try:
        client.register_eval_user("eval@test.local")
        notebook = client.create_notebook("Eval")
        assert notebook["id"] == "nb1"

        document_path = tmp_path / "reseaux.docx"
        document_path.write_bytes(b"factice")
        uploaded = client.upload_document("nb1", document_path)
        assert uploaded["filename"] == "reseaux.docx"

        documents = client.wait_documents_ready("nb1", timeout_seconds=5, interval=0.01)
        assert documents[0]["status"] == "READY"
        assert client.wait_graph_indexed("nb1", timeout_seconds=5, interval=0.01) == "INDEXED"

        conversation = client.create_conversation("nb1")
        answer = client.ask_and_wait(
            conversation["id"], "Que garantit TCP ?", "RAG", interval=0.01
        )
        assert answer["status"] == "COMPLETED"
        assert answer["grounded"] is True
        assert answer["sources"][0]["excerpt"].startswith("TCP garantit")

        client.delete_notebook("nb1")
    finally:
        client.close()


def test_http_error_includes_status():
    def handler(request):
        return httpx.Response(404, json={"detail": "Notebook introuvable"})

    client = NotebookMindClient("http://test", transport=httpx.MockTransport(handler))
    try:
        import pytest

        with pytest.raises(RuntimeError, match="HTTP 404"):
            client.get_notebook("absent")
    finally:
        client.close()
