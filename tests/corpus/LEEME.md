# Carpeta corpus/ — los 20 manuales PDF

Contiene los 20 PDFs del corpus (DOC-01 a DOC-20), descargados de sus fuentes oficiales y públicas. Los enlaces de descarga están en `../catalogo_corpus.csv` y los datos de cada archivo (páginas, tamaño, huella SHA-256) en `../corpus-manifest.csv`.

Para comprobar que un PDF no fue modificado, compara su huella con la del manifest:

```powershell
Get-FileHash .\DOC-01_introducing-windows-server-2016.pdf -Algorithm SHA256
```

Si se reemplaza o agrega un PDF, volver a ejecutar desde `tests/`:

```
python scripts/construir_manifest.py
python scripts/verificar_gold_set.py
```

Licencias: todos son de libre descarga; NIST e IETF son de uso público y The Linux Command Line está bajo CC BY-NC-ND 3.0. Para el repositorio público de GitHub, coordinar con el grupo si se suben los PDFs o solo el manifest con las URLs y hashes.
