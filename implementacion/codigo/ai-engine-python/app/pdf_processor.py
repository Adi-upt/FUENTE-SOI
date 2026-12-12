"""Extracción de texto PDF por página, validación SHA-256 y fragmentación con trazabilidad."""

from dataclasses import dataclass
import hashlib
import io
import re
from typing import List

from pypdf import PdfReader


class PdfValidationError(ValueError):
    """Error lanzado cuando un PDF es inválido, está corrupto, cifrado o no contiene texto."""


@dataclass
class DocumentChunk:
    chunk_id: str
    document_id: str
    version: int
    title: str
    page: int
    text: str

    def to_dict(self) -> dict:
        return {
            "chunkId": self.chunk_id,
            "documentId": self.document_id,
            "version": self.version,
            "title": self.title,
            "page": self.page,
            "text": self.text,
        }

    @classmethod
    def from_dict(cls, data: dict) -> "DocumentChunk":
        return cls(
            chunk_id=str(data["chunkId"]),
            document_id=str(data["documentId"]),
            version=int(data["version"]),
            title=str(data["title"]),
            page=int(data["page"]),
            text=str(data["text"]),
        )


def compute_sha256(file_bytes: bytes) -> str:
    """Calcula la huella SHA-256 hexadecimal de un archivo."""
    return hashlib.sha256(file_bytes).hexdigest()


def _normalize_whitespace(text: str) -> str:
    return re.sub(r"\s+", " ", text or "").strip()


def extract_and_chunk_pdf(
    file_bytes: bytes,
    document_id: str,
    version: int,
    title: str,
    expected_sha256: str = "",
    chunk_size_words: int = 220,
    chunk_overlap_words: int = 40,
    max_pages: int = 1200,
) -> List[DocumentChunk]:
    """Valida el PDF, extrae texto por página y genera fragmentos con solapamiento."""
    if not file_bytes or not file_bytes.lstrip().startswith(b"%PDF-"):
        raise PdfValidationError("El archivo no tiene firma válida %PDF-.")

    actual_sha256 = compute_sha256(file_bytes)
    if expected_sha256 and actual_sha256.lower() != expected_sha256.strip().lower():
        raise PdfValidationError("El hash SHA-256 no coincide con el esperado.")

    try:
        reader = PdfReader(io.BytesIO(file_bytes))
    except Exception as exc:
        raise PdfValidationError(f"No se pudo leer el archivo PDF: {exc}") from exc

    if reader.is_encrypted:
        raise PdfValidationError("El PDF está cifrado y no se admite en el prototipo.")

    if len(reader.pages) == 0:
        raise PdfValidationError("El PDF no contiene páginas.")

    if len(reader.pages) > max_pages:
        raise PdfValidationError(f"El PDF excede el límite máximo de {max_pages} páginas.")

    step = max(1, chunk_size_words - chunk_overlap_words)
    chunks: List[DocumentChunk] = []

    for page_idx, page in enumerate(reader.pages, start=1):
        try:
            raw_text = page.extract_text() or ""
        except Exception:
            raw_text = ""
        cleaned = _normalize_whitespace(raw_text)
        if not cleaned:
            continue

        words = cleaned.split(" ")
        if len(words) <= chunk_size_words:
            chunk_id = f"{document_id}-v{version}-p{page_idx}-c1"
            chunks.append(
                DocumentChunk(
                    chunk_id=chunk_id,
                    document_id=document_id,
                    version=version,
                    title=title,
                    page=page_idx,
                    text=cleaned,
                )
            )
            continue

        local_idx = 1
        for start in range(0, len(words), step):
            window = words[start : start + chunk_size_words]
            if not window:
                break
            chunk_id = f"{document_id}-v{version}-p{page_idx}-c{local_idx}"
            chunks.append(
                DocumentChunk(
                    chunk_id=chunk_id,
                    document_id=document_id,
                    version=version,
                    title=title,
                    page=page_idx,
                    text=" ".join(window),
                )
            )
            local_idx += 1
            if start + chunk_size_words >= len(words):
                break

    if not chunks:
        raise PdfValidationError("El PDF no contiene texto extraíble (posible documento escaneado sin OCR).")

    return chunks
