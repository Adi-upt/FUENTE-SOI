#!/usr/bin/env python3
"""
Ejecuta las 20 preguntas del Gold Set contra el chatbot ya desplegado y
mide PN-06 (RNF-06: >= 18 de 20 consultas en <= 60 s) y PN-11 (RNF-11: >= 16 de 20
respuestas sustentadas, incluidas las 5 abstenciones), según el Informe de Unidad II.

IMPORTANTE: el endpoint y los nombres de campos los define el backend
(Emerson). Ajusta las 4 constantes de CONFIGURACIÓN antes de ejecutar.

Uso:
    python scripts/ejecutar_gold_set.py https://<dominio>/api/chat
"""
import csv
import json
import ssl
import sys
import time
import urllib.request
from datetime import datetime
from pathlib import Path

# ---------------- CONFIGURACIÓN (ajustar con el backend) ----------------
CAMPO_PREGUNTA = "question"          # campo JSON que recibe la pregunta
CAMPO_RESPUESTA = "answer"           # campo JSON con el texto de respuesta
CAMPO_CITAS = "citations"            # lista de citas [{"documentId":..,"title":..,"page":..}]
MARCAS_ABSTENCION = ["no encontré", "no se encontró", "no hay evidencia",
                     "no tengo información", "fuera de los documentos", "evidencia suficiente"]
DEFAULT_URL = "https://asistente-upt.sytes.net/api/chat/query"
TIMEOUT_S = 90
VERIFICAR_TLS = True                 # True en producción con certificado válido
# ------------------------------------------------------------------------

BASE = Path(__file__).resolve().parent.parent
GOLD = BASE / ("questions.verificado.jsonl" if (BASE / "questions.verificado.jsonl").exists() else "questions.jsonl")
SALIDA = BASE / "results_goldset.csv"


def preguntar(url: str, texto: str) -> tuple[dict, float]:
    datos = json.dumps({CAMPO_PREGUNTA: texto}).encode("utf-8")
    req = urllib.request.Request(url, data=datos, headers={"Content-Type": "application/json"})
    ctx = None if VERIFICAR_TLS else ssl._create_unverified_context()
    t0 = time.perf_counter()
    with urllib.request.urlopen(req, timeout=TIMEOUT_S, context=ctx) as r:
        cuerpo = json.loads(r.read().decode("utf-8"))
    return cuerpo, time.perf_counter() - t0


def main() -> None:
    url = sys.argv[1] if len(sys.argv) >= 2 else DEFAULT_URL
    preguntas = [json.loads(l) for l in GOLD.read_text(encoding="utf-8").splitlines() if l.strip()]
    filas, aciertos = [], 0

    for q in preguntas:
        try:
            r, seg = preguntar(url, q["pregunta"])
            texto = str(r.get(CAMPO_RESPUESTA, ""))
            citas = r.get(CAMPO_CITAS, []) or []
            insufficient = bool(r.get("insufficientEvidence", False))
            error = ""
        except Exception as e:
            texto, citas, insufficient, seg, error = "", [], False, TIMEOUT_S, str(e)

        se_abstuvo = insufficient or (any(m in texto.lower() for m in MARCAS_ABSTENCION) and not citas)
        import re as _re
        docs_citados = set()
        for c in citas:
            raw_id = str(c.get("documentId", c.get("doc", ""))).upper()
            raw_title = str(c.get("title", "")).upper()
            for m in _re.findall(r"DOC-\d{2}", raw_id + " " + raw_title):
                docs_citados.add(m)
            if raw_id[:6]:
                docs_citados.add(raw_id[:6])
        if q["abstencion_esperada"]:
            correcto = se_abstuvo
        else:
            correcto = bool(docs_citados & set(q["doc_fuente"]))
        correcto = correcto and not error
        aciertos += correcto
        filas.append({
            "id": q["id"], "tipo": q["tipo"], "latencia_s": round(seg, 2),
            "abstencion_esperada": q["abstencion_esperada"], "se_abstuvo": se_abstuvo,
            "docs_esperados": ";".join(q["doc_fuente"]), "docs_citados": ";".join(sorted(docs_citados)),
            "resultado": "PASA" if correcto else "FALLA (revisar manualmente)",
            "respuesta": texto[:300].replace("\n", " "), "error": error,
        })
        print(f"{q['id']}: {'PASA' if correcto else 'FALLA'}  {seg:.1f}s")

    with SALIDA.open("w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=list(filas[0].keys()))
        w.writeheader()
        w.writerows(filas)
    lat = sorted(f["latencia_s"] for f in filas)
    a_tiempo = sum(1 for f in filas if f["latencia_s"] <= 60 and not f["error"])
    print(f"\nPN-06 / RNF-06: {a_tiempo}/20 completadas en <= 60 s (meta >= 18) -> {'CUMPLE' if a_tiempo >= 18 else 'NO CUMPLE'}")
    print(f"        latencia máx {lat[-1]} s | mediana {lat[len(lat)//2]} s")
    print(f"PN-11 / RNF-11: {aciertos}/20 sustentadas (meta >= 16, incluye 5 abstenciones) -> {'CUMPLE' if aciertos >= 16 else 'NO CUMPLE'}")
    print(f"Detalle en {SALIDA.name}  ({datetime.now():%Y-%m-%d %H:%M})")
    print("Nota: la evaluación automática es preliminar; valida a mano la fidelidad de cada respuesta.")


if __name__ == "__main__":
    main()
