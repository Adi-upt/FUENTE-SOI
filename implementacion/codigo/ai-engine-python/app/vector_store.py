"""Índice vectorial persistente con soporte FAISS/SentenceTransformers y respaldo NumPy."""

from dataclasses import dataclass
import hashlib
import json
import os
from pathlib import Path
import re
import threading
import unicodedata
from typing import Dict, List, Optional, Tuple
import uuid

import numpy as np

from .pdf_processor import DocumentChunk

try:
    import faiss  # type: ignore
except ImportError:
    faiss = None

try:
    from sentence_transformers import SentenceTransformer  # type: ignore
except ImportError:
    SentenceTransformer = None


_SPANISH_STOPWORDS = {
    "de", "la", "el", "los", "las", "un", "una", "unos", "unas", "y", "o", "en",
    "a", "para", "por", "con", "sin", "sobre", "que", "como", "cual", "cuales",
    "se", "su", "sus", "del", "al", "es", "son", "esta", "este", "esto", "si", "no",
}


def _normalize_token_text(text: str) -> str:
    nfkd = unicodedata.normalize("NFKD", text.lower())
    stripped = "".join(ch for ch in nfkd if not unicodedata.combining(ch))
    return re.sub(r"[^a-z0-9_\-\s]", " ", stripped)


class LightweightEmbeddingProvider:
    """Vectorizador determinístico L2-normalizado (palabras + n-gramas) sin descarga externa."""

    name = "lightweight-hash-2048"
    dim = 2048

    def _embed_one(self, text: str) -> np.ndarray:
        vec = np.zeros(self.dim, dtype=np.float32)
        cleaned = _normalize_token_text(text)
        tokens = [t for t in cleaned.split() if len(t) > 1 and t not in _SPANISH_STOPWORDS]
        if not tokens:
            tokens = cleaned.split()

        features: List[Tuple[str, float]] = []
        for tok in tokens:
            features.append((f"w:{tok}", 2.0))
            if len(tok) >= 4:
                for i in range(len(tok) - 2):
                    features.append((f"g3:{tok[i:i+3]}", 0.5))

        for i in range(len(tokens) - 1):
            features.append((f"bi:{tokens[i]}_{tokens[i+1]}", 1.5))

        for feat, weight in features:
            digest = hashlib.blake2b(feat.encode("utf-8"), digest_size=8).digest()
            val = int.from_bytes(digest, "little")
            idx = val % self.dim
            sign = 1.0 if ((val >> 63) & 1) == 0 else -1.0
            vec[idx] += sign * weight

        norm = float(np.linalg.norm(vec))
        if norm > 0.0:
            vec /= norm
        return vec

    def embed_passages(self, texts: List[str]) -> np.ndarray:
        if not texts:
            return np.zeros((0, self.dim), dtype=np.float32)
        return np.vstack([self._embed_one(t) for t in texts]).astype(np.float32)

    def embed_query(self, query: str) -> np.ndarray:
        return self._embed_one(query).reshape(1, -1).astype(np.float32)


class E5EmbeddingProvider:
    """Proveedor denso multilingual-e5-small en CPU cuando sentence-transformers está instalado."""

    def __init__(self, model_name: str = "intfloat/multilingual-e5-small") -> None:
        if SentenceTransformer is None:
            raise RuntimeError("sentence-transformers no está instalado.")
        self.name = model_name
        self._model = SentenceTransformer(model_name, device="cpu")

    def embed_passages(self, texts: List[str]) -> np.ndarray:
        if not texts:
            return np.zeros((0, 384), dtype=np.float32)
        prefixed = [f"passage: {t}" for t in texts]
        arr = self._model.encode(prefixed, normalize_embeddings=True, convert_to_numpy=True)
        return np.asarray(arr, dtype=np.float32)

    def embed_query(self, query: str) -> np.ndarray:
        arr = self._model.encode([f"query: {query}"], normalize_embeddings=True, convert_to_numpy=True)
        return np.asarray(arr, dtype=np.float32)


@dataclass
class ScoredChunk:
    chunk: DocumentChunk
    score: float


class PersistentVectorStore:
    """Almacén vectorial persistente con lock de escritura, reemplazo atómico y filtrado activo."""

    def __init__(self, data_dir: Path, embedding_provider: str = "auto") -> None:
        self.data_dir = Path(data_dir)
        self.data_dir.mkdir(parents=True, exist_ok=True)
        self.chunks_path = self.data_dir / "chunks.jsonl"
        self.vectors_path = self.data_dir / "vectors.npy"
        self.faiss_path = self.data_dir / "index.faiss"
        self.manifest_path = self.data_dir / "manifest.json"
        self._lock = threading.RLock()

        self.embedder = self._build_embedder(embedding_provider)
        self.use_faiss = faiss is not None and embedding_provider == "e5"
        self.chunks: List[DocumentChunk] = []
        self.vectors: Optional[np.ndarray] = None
        self.faiss_index = None
        self.index_generation: str = "gen-0"

        self._load()

    @staticmethod
    def _build_embedder(mode: str):
        if mode == "e5":
            return E5EmbeddingProvider()
        if mode == "auto" and SentenceTransformer is not None and os.getenv("ENABLE_E5_AUTO", "0") == "1":
            try:
                return E5EmbeddingProvider()
            except Exception:
                pass
        return LightweightEmbeddingProvider()

    def _atomic_write_bytes(self, target: Path, payload: bytes) -> None:
        tmp = target.with_name(f"{target.name}.{uuid.uuid4().hex}.tmp")
        with open(tmp, "wb") as fh:
            fh.write(payload)
            fh.flush()
            os.fsync(fh.fileno())
        os.replace(tmp, target)

    def _rebuild_index_structures(self) -> None:
        if not self.chunks:
            self.vectors = np.zeros((0, getattr(self.embedder, "dim", 384)), dtype=np.float32)
            self.faiss_index = None
            return

        if self.vectors is None or self.vectors.shape[0] != len(self.chunks):
            self.vectors = self.embedder.embed_passages([c.text for c in self.chunks])

        if self.use_faiss and faiss is not None and self.vectors.shape[0] > 0:
            idx = faiss.IndexFlatIP(self.vectors.shape[1])
            idx.add(self.vectors)
            self.faiss_index = idx
        else:
            self.faiss_index = None

    def _save(self) -> None:
        self.index_generation = f"gen-{uuid.uuid4().hex[:8]}"
        lines = "\n".join(json.dumps(c.to_dict(), ensure_ascii=False) for c in self.chunks)
        if lines:
            lines += "\n"
        self._atomic_write_bytes(self.chunks_path, lines.encode("utf-8"))

        vec_tmp = self.vectors_path.with_name(f"{self.vectors_path.name}.{uuid.uuid4().hex}.tmp.npy")
        arr = self.vectors if self.vectors is not None else np.zeros((0, 0), dtype=np.float32)
        np.save(vec_tmp, arr)
        os.replace(vec_tmp, self.vectors_path)

        if self.use_faiss and faiss is not None and self.faiss_index is not None:
            faiss_tmp = self.faiss_path.with_name(f"{self.faiss_path.name}.{uuid.uuid4().hex}.tmp")
            faiss.write_index(self.faiss_index, str(faiss_tmp))
            os.replace(faiss_tmp, self.faiss_path)

        manifest = {
            "indexGeneration": self.index_generation,
            "embedder": self.embedder.name,
            "backend": "faiss" if self.use_faiss else "numpy",
            "chunkCount": len(self.chunks),
            "documentCount": len({(c.document_id, c.version) for c in self.chunks}),
        }
        self._atomic_write_bytes(
            self.manifest_path, json.dumps(manifest, indent=2, ensure_ascii=False).encode("utf-8")
        )

    def _load(self) -> None:
        with self._lock:
            if not self.chunks_path.exists():
                self._rebuild_index_structures()
                return

            loaded: List[DocumentChunk] = []
            with open(self.chunks_path, "r", encoding="utf-8") as fh:
                for line in fh:
                    line = line.strip()
                    if line:
                        loaded.append(DocumentChunk.from_dict(json.loads(line)))
            self.chunks = loaded

            if self.vectors_path.exists():
                self.vectors = np.load(self.vectors_path)
            if self.manifest_path.exists():
                manifest = json.loads(self.manifest_path.read_text(encoding="utf-8"))
                self.index_generation = manifest.get("indexGeneration", "gen-0")
                if manifest.get("embedder") != self.embedder.name:
                    self.vectors = None

            self._rebuild_index_structures()

    def index_document(self, document_id: str, version: int, new_chunks: List[DocumentChunk]) -> int:
        with self._lock:
            retained_pairs = [
                (i, c) for i, c in enumerate(self.chunks) if c.document_id != document_id
            ]
            retained_chunks = [c for _, c in retained_pairs]
            if self.vectors is not None and len(retained_pairs) > 0 and self.vectors.shape[0] == len(self.chunks):
                retained_vecs = self.vectors[[i for i, _ in retained_pairs]]
            else:
                retained_vecs = None

            new_vecs = self.embedder.embed_passages([c.text for c in new_chunks])
            self.chunks = retained_chunks + new_chunks
            if retained_vecs is not None and retained_vecs.shape[0] > 0:
                self.vectors = np.vstack([retained_vecs, new_vecs]).astype(np.float32)
            else:
                self.vectors = new_vecs

            self._rebuild_index_structures()
            self._save()
            return len(new_chunks)

    def delete_document(self, document_id: str, version: Optional[int] = None) -> int:
        with self._lock:
            kept_indices: List[int] = []
            removed = 0
            for i, chunk in enumerate(self.chunks):
                matches = chunk.document_id == document_id and (version is None or chunk.version == version)
                if matches:
                    removed += 1
                else:
                    kept_indices.append(i)

            if removed == 0:
                return 0

            self.chunks = [self.chunks[i] for i in kept_indices]
            if self.vectors is not None and kept_indices and self.vectors.shape[0] >= max(kept_indices) + 1:
                self.vectors = self.vectors[kept_indices]
            else:
                self.vectors = None

            self._rebuild_index_structures()
            self._save()
            return removed

    def search(
        self,
        query: str,
        active_documents: Optional[List[Dict[str, int]]] = None,
        top_k: int = 5,
    ) -> List[ScoredChunk]:
        with self._lock:
            if not self.chunks or self.vectors is None or self.vectors.shape[0] == 0:
                return []

            allowed_set = None
            if active_documents is not None:
                allowed_set = {(str(d["documentId"]), int(d["version"])) for d in active_documents}
                if not allowed_set:
                    return []

            q_vec = self.embedder.embed_query(query)
            scores = np.dot(self.vectors, q_vec.T).reshape(-1)
            order = np.argsort(-scores)

            results: List[ScoredChunk] = []
            for idx in order:
                chunk = self.chunks[int(idx)]
                if allowed_set is not None and (chunk.document_id, chunk.version) not in allowed_set:
                    continue
                results.append(ScoredChunk(chunk=chunk, score=float(scores[int(idx)])))
                if len(results) >= top_k:
                    break
            return results

    def stats(self) -> dict:
        with self._lock:
            return {
                "indexGeneration": self.index_generation,
                "embedder": self.embedder.name,
                "backend": "faiss" if self.use_faiss else "numpy",
                "chunkCount": len(self.chunks),
                "documentCount": len({(c.document_id, c.version) for c in self.chunks}),
            }
