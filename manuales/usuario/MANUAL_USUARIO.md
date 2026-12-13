# Manual de Usuario — Asistente Virtual UPT (RAG + MCP)

**Universidad Privada de Tacna — Portal de Asistencia Documental y Servicios Académicos**  
**Versión:** `v1.9` · **URL de acceso:** `https://asistente-upt.sytes.net`

---

## 1. Perfiles de Acceso

La plataforma atiende a tres perfiles con vistas diferenciadas según permisos:

| Perfil | Acceso | Qué puede realizar |
|---|---|---|
| **Usuario Público / Invitado** | `/` y `/asistente` (sin cuenta) | Consultar dudas en lenguaje natural sobre manuales técnicos vigentes (en todas las carpetas o filtrando una colección), abrir citas PDF directamente en la página exacta (`#page=N`), consultar el detalle de pasos y registrar solicitudes de atención humana cuando no hay evidencia. |
| **Estudiante Autenticado** | `/login` → `/portal` | Todo lo anterior más consulta de herramientas MCP personales de solo lectura (`Mi horario`, `Mis trámites` y `Calendario académico`) bajo su propia identidad. |
| **Administrador Documental** | `/login` → `/admin` | Cargar nuevos manuales PDF (hasta `35 MB`) asignándolos a una **Carpeta / Colección**, filtrar el catálogo por carpeta, revisar su estado de indexación (`PENDIENTE`, `PROCESADO`, `ERROR`, `ELIMINADO`), descargar el original y retirar documentos obsoletos de forma sincronizada. |

---

## 2. Uso como Usuario Público (`/` y `/asistente`)

1. Ingresa a `https://asistente-upt.sytes.net`.
2. En el cuadro **"Escribe tu consulta..."** (o en la vista completa **`/asistente`**), puedes empezar saludando (`"hola"`, `"¿qué puedes hacer?"`) para ver la guía rápida de capacidades y ejemplos, o escribir directamente tu pregunta técnica en español.
3. **(Opcional) Filtrar por carpeta o colección:** en la barra lateral de `/asistente` (o encima del chat en `/portal`), elige en **Carpeta de documentos** si deseas buscar en **Todas las carpetas** o únicamente en una colección específica (por ejemplo, **`Manuales Técnicos`**).
4. En segundos recibirás la respuesta estructurada con tres garantías:
   - **Citas verificables y clicables:** debajo de la respuesta se listan los manuales consultados con título, **número de página** y fragmento exacto; al hacer clic en cada tarjeta se abre el PDF oficial directamente en esa página (`/file#page=N`).
   - **Panel de detalle bajo demanda:** la interfaz se mantiene limpia por defecto; si deseas auditar cómo se construyó la respuesta, pulsa **Ver detalle** en la barra superior para ver los pasos de validación, búsqueda documental, consulta MCP y verificación de fuentes.
   - **Abstención segura y derivación humana:** si el tema no existe en los manuales oficiales vigentes, el asistente **no inventa respuestas** y habilita la tarjeta para **registrar un ticket de atención con un asesor**.

---

## 3. Uso como Estudiante (`/portal`)

1. Haz clic en **Ingresar** en la barra superior (`/login`).
2. Inicia sesión con tus credenciales de estudiante. El sistema te redirigirá automáticamente a `/portal`.
3. Además de consultar manuales PDF por carpeta, puedes preguntar directamente:
   - *"¿Qué clases tengo mañana?"* → invoca la herramienta MCP `getStudentSchedule` bajo tu identidad autenticada.
   - *"¿Cómo va mi trámite TRM-2026-014?"* → invoca `getStudentTramites`.
   - *"¿Cuál es el calendario académico vigente?"* → invoca `getAcademicCalendar`.
   - *"¿Quién soy?"* → confirma tu sesión activa sin consumir inferencia del modelo.
4. Al terminar, utiliza el botón **Cerrar sesión** (o **Salir**) para proteger tus datos personales.

---

## 4. Uso como Administrador Documental (`/admin`)

1. Inicia sesión en `/login` con credenciales de administrador (`ROLE_ADMIN`).
2. **Cargar un nuevo PDF en una carpeta:**
   - Asigna un **Título oficial**, escribe o selecciona una **Carpeta / Colección** (por defecto `Manuales Técnicos`, o crea una nueva para pruebas sin mezclar con el corpus oficial) y selecciona un archivo `.pdf` legítimo con capa de texto extraíble (máximo `35 MB`, sin JavaScript embebido).
   - Presiona **Subir e Indexar**. El estado pasará automáticamente de `PENDIENTE` a `PROCESADO` mostrando la cantidad de fragmentos indexados.
   - Si el PDF es inválido o escaneado sin texto, el sistema mostrará un error claro (`HTTP 400` / `HTTP 413`) sin alterar los documentos existentes.
3. **Filtrar y gestionar documentos vigentes:**
   - Usa el selector **Filtrar carpeta** encima de la tabla para ver solo los documentos de una colección.
   - Presiona **Ver PDF** para inspeccionar el archivo o **Eliminar** para marcarlo como `ELIMINADO` y retirar sus fragmentos en el acto del índice vectorial.
4. **Monitorear estado de IA y nodos:**
   - Pulsa **Verificar estado del sistema** en la parte superior para consultar en tiempo real el estado del nodo activo (*ProjectSevera* en `MATTEOXPC` o *Respaldo API IA*) y el conteo de documentos/fragmentos indexados.

---

## 5. Buenas Prácticas de Consulta

- Para preguntas específicas de configuración o comandos, incluye el nombre técnico del servicio o propiedad (por ejemplo, `server.port`, `WireGuard`, `firewall`, `pwd`).
- Si existen carpetas de prueba además de `Manuales Técnicos`, selecciona la carpeta deseada para acotar la búsqueda.
- Verifica siempre el enlace de fuente y página (`#page=N`) antes de aplicar un procedimiento crítico en servidores reales.
- No compartas credenciales de administrador ni subas documentos con información confidencial en colecciones públicas.
