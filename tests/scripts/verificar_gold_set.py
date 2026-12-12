#!/usr/bin/env python3
"""
Verifica el Gold Set (questions.jsonl) contra los PDFs reales del corpus.

- Preguntas con evidencia: busca en qué página(s) aparecen TODAS las
  palabras clave y rellena "pagina_esperada" y "fragmento" automáticamente.
- Preguntas fuera de corpus: confirma que sus palabras clave NO aparecen
  en ningún PDF (así se demuestra que la abstención es la respuesta correcta).

Genera:
    questions.verificado.jsonl   (gold set con páginas y fragmentos exactos)
    reporte_gold_set.txt         (evidencia para el informe)

Uso (desde tests/):
    pip install pypdf
    python scripts/verificar_gold_set.py
Luego revisa el reporte y, si todo está bien, renombra
questions.verificado.jsonl -> questions.jsonl
"""
import json
import re
import sys
from pathlib import Path

try:
    from pypdf import PdfReader
except ImportError:
    sys.exit("Falta pypdf. Instala con:  pip install pypdf")

BASE = Path(__file__).resolve().parent.parent
CORPUS = BASE / "corpus"
ENTRADA = BASE / "questions.jsonl"
SALIDA = BASE / "questions.verificado.jsonl"
REPORTE = BASE / "reporte_gold_set.txt"

_cache: dict[str, list[str]] = {}


def normalizar(t: str) -> str:
    t = t.replace("­", "")              # guiones suaves
    t = re.sub(r"-\s*\n\s*", "", t)          # palabras cortadas con guion al final de línea
    t = re.sub(r"\s+", " ", t)
    return t.lower()


def paginas_de(doc_id: str) -> list[str]:
    if doc_id not in _cache:
        rutas = [p for p in CORPUS.glob("*.pdf") if p.name.upper().startswith(doc_id)]
        if not rutas:
            _cache[doc_id] = []
        else:
            reader = PdfReader(str(rutas[0]))
            _cache[doc_id] = [normalizar(p.extract_text() or "") for p in reader.pages]
    return _cache[doc_id]


def es_indice_o_portada(texto: str) -> bool:
    """Evita citar el índice (table of contents) o la portada como evidencia."""
    if "table of contents" in texto or "índice general" in texto or "tabla de contenidos" in texto:
        return True
    if texto.count("....") >= 5 or texto.count(". . . .") >= 5:
        return True
    if len(re.findall(r"\b\d+\.\d+(?:\.\d+)?\.\s", texto)) >= 15:   # índice de RFC
        return True
    return len(texto) < 600                                         # portada o página casi vacía


def fragmento(texto: str, clave: str, ancho: int = 160) -> str:
    i = texto.find(clave.lower())
    if i < 0:
        return ""
    return "…" + texto[max(0, i - ancho // 2): i + ancho].strip() + "…"


def main() -> None:
    preguntas = [json.loads(l) for l in ENTRADA.read_text(encoding="utf-8").splitlines() if l.strip()]
    todos = sorted({p.name[:6].upper() for p in CORPUS.glob("*.pdf")})
    lineas, ok, total = [], 0, 0

    for q in preguntas:
        total += 1
        if q["abstencion_esperada"]:
            hallazgos = []
            for d in todos:
                for n, pag in enumerate(paginas_de(d), 1):
                    for k in q.get("keywords_ausencia", []):
                        if k.lower() in pag:
                            hallazgos.append(f"{d} p.{n} '{k}'")
            if hallazgos:
                lineas.append(f"[REVISAR] {q['id']} fuera de corpus, pero aparece: {', '.join(hallazgos[:5])}")
                lineas.append("          -> cambia la pregunta por otra verdaderamente ausente.")
            else:
                ok += 1
                lineas.append(f"[OK] {q['id']} confirmada FUERA del corpus (0 coincidencias en {len(todos)} PDFs)")
            continue

        q.setdefault("fragmento_evidencia", {})
        todo_bien = True
        for d in q["doc_fuente"]:
            paginas = paginas_de(d)
            if not paginas:
                lineas.append(f"[FALTA] {q['id']} {d}: PDF no encontrado en corpus/")
                todo_bien = False
                continue
            claves = [k.lower() for k in q["keywords_evidencia"][d]]
            coincide = [n for n, pag in enumerate(paginas, 1) if all(k in pag for k in claves)]
            buenas = [n for n in coincide if not es_indice_o_portada(paginas[n - 1])]
            coincide = buenas or coincide
            if coincide:
                q["pagina_esperada"][d] = coincide[0]
                q["fragmento_evidencia"][d] = fragmento(paginas[coincide[0] - 1], claves[0])
                extra = f" (también en {coincide[1:6]})" if len(coincide) > 1 else ""
                lineas.append(f"[OK] {q['id']} {d} -> página física {coincide[0]}{extra}")
            else:
                todo_bien = False
                lineas.append(f"[REVISAR] {q['id']} {d}: no hay página con todas las claves {claves}."
                              " Ajusta keywords_evidencia o elige otra pregunta.")
        ok += todo_bien

    SALIDA.write_text("\n".join(json.dumps(q, ensure_ascii=False) for q in preguntas) + "\n", encoding="utf-8")
    resumen = f"\nRESULTADO: {ok}/{total} preguntas verificadas.\n(Página = número de página física del PDF, empezando en 1.)\n"
    REPORTE.write_text("\n".join(lineas) + resumen, encoding="utf-8")
    print("\n".join(lineas) + resumen)
    print(f"Archivo generado: {SALIDA.name}  |  Reporte: {REPORTE.name}")


if __name__ == "__main__":
    main()
