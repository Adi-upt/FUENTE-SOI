"""API FastAPI del subsistema RAG ProjectSevera (puerto 8000, aislado de SISVET)."""

import os
import time
from typing import Any, Dict, List, Optional

from fastapi import Depends, FastAPI, File, Form, Header, HTTPException, UploadFile
from pydantic import BaseModel, Field

from .config import Settings
from .llm_client import LlmClient
from .pdf_processor import PdfValidationError, extract_and_chunk_pdf
from .vector_store import PersistentVectorStore


class ActiveDocumentRef(BaseModel):
    documentId: str
    version: int = Field(ge=1)


class QueryRequest(BaseModel):
    question: str = Field(min_length=1, max_length=2000)
    activeDocuments: Optional[List[ActiveDocumentRef]] = None
    topK: int = Field(default=5, ge=1, le=10)
    mcpContext: Optional[Dict[str, Any]] = None


class CitationDto(BaseModel):
    chunkId: str
    documentId: str
    version: int
    title: str
    page: int
    snippet: str
    score: float


class QueryResponse(BaseModel):
    answer: str
    insufficientEvidence: bool
    citations: List[CitationDto]
    modelUsed: str
    retrievalMs: int
    generationMs: int
    indexGeneration: str


def create_app(custom_settings: Optional[Settings] = None) -> FastAPI:
    settings = custom_settings or Settings.from_env()
    store = PersistentVectorStore(settings.data_dir, settings.embedding_provider)
    llm_client = LlmClient(settings)

    app = FastAPI(title="ProjectSevera RAG Engine", version="1.0.0")
    app.state.settings = settings
    app.state.store = store
    app.state.llm_client = llm_client

    def verify_api_key(x_api_key: Optional[str] = Header(default=None, alias="X-API-Key")) -> None:
        expected = settings.api_key
        if expected and x_api_key != expected:
            raise HTTPException(status_code=401, detail="API key inválida o ausente.")

    @app.get("/health")
    def health() -> Dict[str, Any]:
        stats = store.stats()
        return {
            "status": "UP",
            "service": "project-severa-rag",
            "llmProvider": settings.llm_provider,
            "llmReachable": llm_client.check_llm_reachable(),
            **stats,
        }

    @app.post("/api/v1/documents/index", dependencies=[Depends(verify_api_key)])
    async def index_document(
        file: UploadFile = File(...),
        documentId: str = Form(...),
        version: int = Form(1),
        title: str = Form(...),
        sha256: str = Form(""),
    ) -> Dict[str, Any]:
        file_bytes = await file.read()
        try:
            chunks = extract_and_chunk_pdf(
                file_bytes=file_bytes,
                document_id=documentId,
                version=version,
                title=title,
                expected_sha256=sha256,
                chunk_size_words=settings.chunk_size_words,
                chunk_overlap_words=settings.chunk_overlap_words,
            )
        except PdfValidationError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc

        chunk_count = store.index_document(documentId, version, chunks)
        return {
            "documentId": documentId,
            "version": version,
            "status": "PROCESADO",
            "chunkCount": chunk_count,
            "indexGeneration": store.index_generation,
        }

    @app.delete("/api/v1/documents/{document_id}", dependencies=[Depends(verify_api_key)])
    def delete_document(document_id: str, version: Optional[int] = None) -> Dict[str, Any]:
        removed = store.delete_document(document_id, version)
        return {
            "documentId": document_id,
            "status": "ELIMINADO",
            "removedChunks": removed,
            "indexGeneration": store.index_generation,
        }

    @app.post("/api/v1/query", response_model=QueryResponse, dependencies=[Depends(verify_api_key)])
    def query_documents(payload: QueryRequest) -> QueryResponse:
        t0 = time.perf_counter()
        active_refs = (
            [d.model_dump() for d in payload.activeDocuments]
            if payload.activeDocuments is not None
            else None
        )
        if payload.mcpContext is not None:
            scored = []
            retrieval_ms = 0
        else:
            search_query = llm_client.expand_query_for_retrieval(payload.question)
            scored = store.search(search_query, active_documents=active_refs, top_k=payload.topK)
            retrieval_ms = int((time.perf_counter() - t0) * 1000)

        t1 = time.perf_counter()
        try:
            outcome = llm_client.generate_answer(
                question=payload.question,
                evidence=scored,
                mcp_context=payload.mcpContext,
            )
        except Exception as exc:
            raise HTTPException(
                status_code=503, detail=f"Error en generación LLM de ProjectSevera: {exc}"
            ) from exc
        generation_ms = int((time.perf_counter() - t1) * 1000)

        cited_set = set(outcome.citation_ids)
        citations = [
            CitationDto(
                chunkId=item.chunk.chunk_id,
                documentId=item.chunk.document_id,
                version=item.chunk.version,
                title=item.chunk.title,
                page=item.chunk.page,
                snippet=item.chunk.text[:240],
                score=round(item.score, 4),
            )
            for item in scored
            if (not outcome.insufficient_evidence and item.chunk.chunk_id in cited_set)
        ]

        return QueryResponse(
            answer=outcome.answer,
            insufficientEvidence=outcome.insufficient_evidence,
            citations=citations,
            modelUsed=outcome.model_used,
            retrievalMs=retrieval_ms,
            generationMs=generation_ms,
            indexGeneration=store.index_generation,
        )

    return app


app = create_app()
