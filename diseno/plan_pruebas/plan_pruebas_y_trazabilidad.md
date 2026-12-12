# Plan de Pruebas y Trazabilidad (Unidad II → Unidad III)

**Referencia base:** Informe de Unidad II (Capítulo 11) y Matriz Ejecutable en [tests/matriz_pruebas.md](../../tests/matriz_pruebas.md).

---

## 1. Alcance de las Pruebas

1. **Pruebas Unitarias e Integración Local:**
   - **Backend Java (Maven + JUnit 5 + Spring Boot Test):** `CircuitBreakerTest`, `DocumentValidationTest`, `HexagonalArchitectureTest`, `McpSecurityTest`, `SecurityAccessTest`, `SeveraOutageTest` (**15/15 aprobadas**).
   - **Motor Python (`unittest` + FastAPI `TestClient`):** salud, rechazo `401`, ciclo indexar-consultar-abstener-eliminar, rechazo de PDF inválido y recuperación híbrida BM25 bilingüe (**5/5 aprobadas**).
2. **Pruebas de Producción en Vivo (`https://asistente-upt.sytes.net`):**
   - Orquestador automatizado: [implementacion/scripts/run-unit3-suite.py](../../implementacion/scripts/run-unit3-suite.py).
   - Verificación de endpoints, Bootstrap autoalojado y bloqueo de puertos internos: [implementacion/scripts/verify-production.ps1](../../implementacion/scripts/verify-production.ps1).

---

## 2. Artefactos de Prueba y Resultados

| Artefacto | Propósito | Ruta en repositorio |
|---|---|---|
| Matriz detallada de pruebas | Procedimiento paso a paso `PF-01..08`, `PN-01..11`, `PI-01..10`, `FI-01..06`, `FW-01..06` | [tests/matriz_pruebas.md](../../tests/matriz_pruebas.md) |
| Catálogo del corpus | Manifiesto técnico con los 20 PDFs reales (`DOC-01..20`, SHA-256, páginas y editor) | [tests/corpus-manifest.csv](../../tests/corpus-manifest.csv) |
| Gold Set | 20 preguntas verificadas (5 directas, 5 código exacto, 5 ambiguas multidocumento, 5 fuera de corpus) | [tests/questions.jsonl](../../tests/questions.jsonl) |
| Resultados Gold Set | Latencia por pregunta, documentos citados, abstención y resultado `PASA/FALLA` (`20/20 <= 60s`, `19/20` aciertos) | [tests/results_goldset.csv](../../tests/results_goldset.csv) |
| Matriz consolidada de resultados | Estado global de las 41 pruebas de Unidad III | [tests/results.csv](../../tests/results.csv) |
| Evidencia JSON unificada | Salidas crudas sanitizadas de `PN-03`, `PN-10`, `Gold Set`, `PI-01..10` y `PF-05` | [tests/evidencia_ejecucion_u3.json](../../tests/evidencia_ejecucion_u3.json) |
