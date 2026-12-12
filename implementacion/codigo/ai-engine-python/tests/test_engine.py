"""Pruebas unitarias e integración del motor RAG ProjectSevera."""

import hashlib
from pathlib import Path
import tempfile
import unittest

from fastapi.testclient import TestClient

from app.config import Settings
from app.main import create_app


def build_minimal_pdf(text: str) -> bytes:
    """Genera un PDF 1.4 válido en memoria con una página de texto extraíble."""
    safe_text = text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
    stream = f"BT\n/F1 12 Tf\n72 720 Td\n({safe_text}) Tj\nET\n".encode("latin-1", errors="replace")

    objects = [
        b"1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
        b"2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
        (
            b"3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] "
            b"/Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n"
        ),
        b"4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n",
        (
            f"5 0 obj\n<< /Length {len(stream)} >>\nstream\n".encode("ascii")
            + stream
            + b"endstream\nendobj\n"
        ),
    ]

    header = b"%PDF-1.4\n"
    body = bytearray(header)
    offsets = [0]
    for obj in objects:
        offsets.append(len(body))
        body.extend(obj)

    xref_pos = len(body)
    body.extend(f"xref\n0 {len(objects) + 1}\n".encode("ascii"))
    body.extend(b"0000000000 65535 f \n")
    for off in offsets[1:]:
        body.extend(f"{off:010d} 00000 n \n".encode("ascii"))

    body.extend(
        (
            f"trailer\n<< /Size {len(objects) + 1} /Root 1 0 R >>\n"
            f"startxref\n{xref_pos}\n%%EOF\n"
        ).encode("ascii")
    )
    return bytes(body)


class TestProjectSeveraEngine(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp_dir = tempfile.TemporaryDirectory()
        self.settings = Settings(
            host="127.0.0.1",
            port=8000,
            api_key="test-secret-key",
            data_dir=Path(self.tmp_dir.name),
            llm_provider="extractive",
            llama_server_url="http://127.0.0.1:5000",
            llm_model="Qwen2.5-14B-Instruct",
            gemini_api_key="",
            groq_api_key="",
            embedding_provider="lightweight",
            min_score_threshold=0.20,
            chunk_size_words=220,
            chunk_overlap_words=40,
            llm_timeout_seconds=10.0,
        )
        self.app = create_app(self.settings)
        self.client = TestClient(self.app)
        self.headers = {"X-API-Key": "test-secret-key"}

    def tearDown(self) -> None:
        self.tmp_dir.cleanup()

    def test_01_health_endpoint(self) -> None:
        resp = self.client.get("/health")
        self.assertEqual(resp.status_code, 200)
        body = resp.json()
        self.assertEqual(body["status"], "UP")
        self.assertEqual(body["service"], "project-severa-rag")

    def test_02_rejects_invalid_api_key(self) -> None:
        resp = self.client.post(
            "/api/v1/query",
            json={"question": "Como reiniciar IIS?"},
            headers={"X-API-Key": "wrong-key"},
        )
        self.assertEqual(resp.status_code, 401)

    def test_03_index_query_abstention_and_delete(self) -> None:
        pdf_bytes = build_minimal_pdf(
            "Manual de Configuracion IIS y Tailscale: El puerto HTTPS 443 redirige a 127.0.0.1:8080 mediante ARR. "
            "Codigo de verificacion operativo SEV-443."
        )
        sha = hashlib.sha256(pdf_bytes).hexdigest()

        idx_resp = self.client.post(
            "/api/v1/documents/index",
            files={"file": ("manual_iis.pdf", pdf_bytes, "application/pdf")},
            data={
                "documentId": "doc-iis-1",
                "version": "1",
                "title": "Manual IIS y Tailscale",
                "sha256": sha,
            },
            headers=self.headers,
        )
        self.assertEqual(idx_resp.status_code, 200, idx_resp.text)
        self.assertEqual(idx_resp.json()["status"], "PROCESADO")
        self.assertGreaterEqual(idx_resp.json()["chunkCount"], 1)

        q_resp = self.client.post(
            "/api/v1/query",
            json={
                "question": "A que puerto redirige IIS HTTPS 443 y cual es el codigo SEV-443?",
                "activeDocuments": [{"documentId": "doc-iis-1", "version": 1}],
                "topK": 3,
            },
            headers=self.headers,
        )
        self.assertEqual(q_resp.status_code, 200, q_resp.text)
        q_data = q_resp.json()
        self.assertFalse(q_data["insufficientEvidence"])
        self.assertEqual(len(q_data["citations"]), 1)
        self.assertEqual(q_data["citations"][0]["documentId"], "doc-iis-1")
        self.assertEqual(q_data["citations"][0]["page"], 1)

        abs_resp = self.client.post(
            "/api/v1/query",
            json={
                "question": "Cual es la distancia orbital del planeta Jupiter en kilometros?",
                "activeDocuments": [{"documentId": "doc-iis-1", "version": 1}],
                "topK": 3,
            },
            headers=self.headers,
        )
        self.assertEqual(abs_resp.status_code, 200)
        self.assertTrue(abs_resp.json()["insufficientEvidence"])
        self.assertEqual(abs_resp.json()["citations"], [])

        del_resp = self.client.delete(
            "/api/v1/documents/doc-iis-1?version=1",
            headers=self.headers,
        )
        self.assertEqual(del_resp.status_code, 200)
        self.assertGreaterEqual(del_resp.json()["removedChunks"], 1)

        after_del = self.client.post(
            "/api/v1/query",
            json={"question": "A que puerto redirige IIS HTTPS 443?"},
            headers=self.headers,
        )
        self.assertEqual(after_del.status_code, 200)
        self.assertTrue(after_del.json()["insufficientEvidence"])

    def test_04_rejects_invalid_pdf(self) -> None:
        bad_bytes = b"Esto no es un PDF real, es texto plano."
        resp = self.client.post(
            "/api/v1/documents/index",
            files={"file": ("falso.pdf", bad_bytes, "application/pdf")},
            data={"documentId": "doc-bad", "version": "1", "title": "Falso", "sha256": ""},
            headers=self.headers,
        )
        self.assertEqual(resp.status_code, 400)

    def test_05_bilingual_bm25_and_openai_citation_parsing(self) -> None:
        from app.llm_client import postprocess_llm_output
        from app.pdf_processor import DocumentChunk
        from app.vector_store import ScoredChunk

        pdf_en = build_minimal_pdf(
            "Server Backup Types: three primary types of backups exist: full, incremental, and differential."
        )
        sha = hashlib.sha256(pdf_en).hexdigest()
        idx_resp = self.client.post(
            "/api/v1/documents/index",
            files={"file": ("nist_backup.pdf", pdf_en, "application/pdf")},
            data={"documentId": "doc-backup", "version": "1", "title": "DOC-02 Server Security", "sha256": sha},
            headers=self.headers,
        )
        self.assertEqual(idx_resp.status_code, 200)

        q_resp = self.client.post(
            "/api/v1/query",
            json={
                "question": "¿Qué tipos de respaldo de servidor recomienda la guía?",
                "activeDocuments": [{"documentId": "doc-backup", "version": 1}],
                "topK": 3,
            },
            headers=self.headers,
        )
        self.assertEqual(q_resp.status_code, 200)
        q_data = q_resp.json()
        self.assertFalse(q_data["insufficientEvidence"])
        self.assertEqual(q_data["citations"][0]["documentId"], "doc-backup")

        fake_evidence = [
            ScoredChunk(chunk=DocumentChunk("c1", "d1", 1, "T1", 1, "uno"), score=0.5),
            ScoredChunk(chunk=DocumentChunk("c2", "d2", 1, "T2", 2, "dos"), score=0.4),
        ]
        outcome = postprocess_llm_output("El código es LLM01:2025【2†L1-L3】.", fake_evidence, "openai/gpt-oss-120b")
        self.assertFalse(outcome.insufficient_evidence)
        self.assertEqual(outcome.citation_ids, ["c2"])
        self.assertIn("[2]", outcome.answer)

    def test_06_mcp_context_skips_unrelated_pdf_citations(self) -> None:
        from app.llm_client import postprocess_llm_output

        pdf_debian = build_minimal_pdf("Debian Administrator Handbook page 313 package management apt.")
        sha = hashlib.sha256(pdf_debian).hexdigest()
        self.client.post(
            "/api/v1/documents/index",
            files={"file": ("debian.pdf", pdf_debian, "application/pdf")},
            data={"documentId": "doc-debian", "version": "1", "title": "DOC-17 Debian", "sha256": sha},
            headers=self.headers,
        )

        q_resp = self.client.post(
            "/api/v1/query",
            json={
                "question": "¿Qué clases tengo mañana?",
                "activeDocuments": [{"documentId": "doc-debian", "version": 1}],
                "topK": 4,
                "mcpContext": {
                    "toolName": "getStudentSchedule",
                    "summary": "Mañana tienes Sistemas Operativos I (08:00-10:00, Lab-402).",
                    "data": {"tomorrowClasses": [{"course": "Sistemas Operativos I"}]},
                },
            },
            headers=self.headers,
        )
        self.assertEqual(q_resp.status_code, 200, q_resp.text)
        body = q_resp.json()
        self.assertFalse(body["insufficientEvidence"])
        self.assertEqual(body["citations"], [])

        cleaned = postprocess_llm_output("Tu trámite está en revisión【1】 [5].", [], "openai/gpt-oss-120b")
        self.assertEqual(cleaned.citation_ids, [])
        self.assertNotIn("【", cleaned.answer)
        self.assertNotIn("[5]", cleaned.answer)


if __name__ == "__main__":
    unittest.main()
