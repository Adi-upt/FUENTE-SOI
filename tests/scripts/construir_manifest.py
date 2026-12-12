#!/usr/bin/env python3
"""
Construye tests/corpus-manifest.csv a partir de los PDFs en tests/corpus/.

Para cada PDF calcula: páginas, tamaño en bytes, huella SHA-256 y verifica
que tenga capa de texto extraíble (no escaneado).

Uso (desde la carpeta tests/):
    pip install pypdf
    python scripts/construir_manifest.py

Requisito: los PDFs deben llamarse como en catalogo_corpus.csv
(DOC-01_....pdf, DOC-02_....pdf, ...). Basta con que empiecen por "DOC-XX".
"""
import csv
import hashlib
import sys
from pathlib import Path

try:
    from pypdf import PdfReader
except ImportError:
    sys.exit("Falta pypdf. Instala con:  pip install pypdf")

BASE = Path(__file__).resolve().parent.parent          # carpeta tests/
CORPUS = BASE / "corpus"
CATALOGO = BASE / "catalogo_corpus.csv"
SALIDA = BASE / "corpus-manifest.csv"

MIN_CARACTERES_POR_PAGINA = 200   # umbral para considerar que hay capa de texto
PAGINAS_MUESTRA = 10              # páginas revisadas para la verificación


def sha256(ruta: Path) -> str:
    h = hashlib.sha256()
    with ruta.open("rb") as f:
        for bloque in iter(lambda: f.read(1024 * 1024), b""):
            h.update(bloque)
    return h.hexdigest().upper()


def revisar_texto(reader: PdfReader) -> tuple[bool, int]:
    n = len(reader.pages)
    # muestra repartida por el documento (evita portada/índice)
    paso = max(1, n // PAGINAS_MUESTRA)
    indices = list(range(min(2, n - 1), n, paso))[:PAGINAS_MUESTRA] or [0]
    total = 0
    for i in indices:
        try:
            total += len((reader.pages[i].extract_text() or "").strip())
        except Exception:
            pass
    promedio = total // len(indices)
    return promedio >= MIN_CARACTERES_POR_PAGINA, promedio


def main() -> None:
    catalogo = {}
    with CATALOGO.open(encoding="utf-8") as f:
        for fila in csv.DictReader(f):
            catalogo[fila["ID"]] = fila

    pdfs = {p.name[:6].upper(): p for p in CORPUS.glob("*.pdf")}
    filas, problemas = [], []

    for doc_id, meta in catalogo.items():
        ruta = pdfs.get(doc_id)
        if ruta is None:
            problemas.append(f"{doc_id}: falta el PDF en tests/corpus/ ({meta['archivo']})")
            continue
        try:
            reader = PdfReader(str(ruta))
            paginas = len(reader.pages)
            con_texto, prom = revisar_texto(reader)
        except Exception as e:
            problemas.append(f"{doc_id}: no se pudo leer ({e})")
            continue
        if not con_texto:
            problemas.append(f"{doc_id}: parece escaneado (prom. {prom} caracteres/página). Reemplazar.")
        filas.append({
            "ID": doc_id,
            "titulo": meta["titulo"],
            "version": meta["version"],
            "paginas": paginas,
            "tamano_bytes": ruta.stat().st_size,
            "tamano_MB": round(ruta.stat().st_size / 1048576, 2),
            "sha256": sha256(ruta),
            "capa_texto": "SI" if con_texto else "NO",
            "archivo": ruta.name,
            "editor": meta["editor"],
            "tema": meta["tema"],
            "url": meta["url_descarga"],
        })

    with SALIDA.open("w", newline="", encoding="utf-8") as f:
        campos = ["ID", "titulo", "version", "paginas", "tamano_bytes", "tamano_MB",
                  "sha256", "capa_texto", "archivo", "editor", "tema", "url"]
        w = csv.DictWriter(f, fieldnames=campos)
        w.writeheader()
        w.writerows(filas)

    print(f"Manifest generado: {SALIDA}  ({len(filas)}/20 documentos)")
    if problemas:
        print("\nRevisar:")
        for p in problemas:
            print("  -", p)
    else:
        print("Los 20 PDFs tienen capa de texto. Corpus listo.")


if __name__ == "__main__":
    main()
