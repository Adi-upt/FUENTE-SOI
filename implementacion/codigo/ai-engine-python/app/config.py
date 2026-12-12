"""Configuración centralizada del motor RAG ProjectSevera mediante variables de entorno."""

from dataclasses import dataclass
import os
from pathlib import Path


@dataclass
class Settings:
    host: str
    port: int
    api_key: str
    data_dir: Path
    llm_provider: str
    llama_server_url: str
    llm_model: str
    gemini_api_key: str
    groq_api_key: str
    embedding_provider: str
    min_score_threshold: float
    chunk_size_words: int
    chunk_overlap_words: int
    llm_timeout_seconds: float

    @classmethod
    def from_env(cls) -> "Settings":
        embedding_provider = os.getenv("EMBEDDING_PROVIDER", "auto").strip().lower()
        default_threshold = "0.65" if embedding_provider == "e5" else "0.20"
        return cls(
            host=os.getenv("AI_ENGINE_HOST", "127.0.0.1").strip(),
            port=int(os.getenv("AI_ENGINE_PORT", "8000")),
            api_key=os.getenv("AI_ENGINE_API_KEY", "").strip(),
            data_dir=Path(os.getenv("DATA_DIR", "./data")).resolve(),
            llm_provider=os.getenv("LLM_PROVIDER", "extractive").strip().lower(),
            llama_server_url=os.getenv("LLAMA_SERVER_URL", "http://127.0.0.1:5000").strip().rstrip("/"),
            llm_model=os.getenv("LLM_MODEL", "Qwen2.5-14B-Instruct").strip(),
            gemini_api_key=os.getenv("GEMINI_API_KEY", "").strip(),
            groq_api_key=os.getenv("GROQ_API_KEY", "").strip(),
            embedding_provider=embedding_provider,
            min_score_threshold=float(os.getenv("MIN_SCORE_THRESHOLD", default_threshold)),
            chunk_size_words=int(os.getenv("CHUNK_SIZE_WORDS", "220")),
            chunk_overlap_words=int(os.getenv("CHUNK_OVERLAP_WORDS", "40")),
            llm_timeout_seconds=float(os.getenv("LLM_TIMEOUT_SECONDS", "45.0")),
        )
