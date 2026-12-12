# Manual de Usuario — Asistente Virtual UPT (RAG + MCP)

**Universidad Privada de Tacna — Portal de Asistencia Documental y Servicios Académicos**  
**URL de acceso:** `https://asistente-upt.sytes.net`

---

## 1. Perfiles de Acceso

La plataforma atiende a tres perfiles con vistas diferenciadas según permisos:

| Perfil | Acceso | Qué puede realizar |
|---|---|---|
| **Usuario Público / Invitado** | `/` y `/asistente` (sin cuenta) | Consultar dudas en lenguaje natural sobre manuales técnicos vigentes, revisar citas con número de página, ver la traza de 5 pasos y registrar solicitud de atención humana cuando no hay evidencia. |
| **Estudiante Autenticado** | `/login` → `/portal` | Todo lo anterior más consulta de herramientas MCP personales de solo lectura (`Mi horario`, `Mis trámites` y `Calendario académico`). |
| **Administrador Documental** | `/login` → `/admin` | Cargar nuevos manuales PDF (hasta `35 MB`), revisar su estado de indexación (`PENDIENTE`, `PROCESADO`, `ERROR`, `ELIMINADO`), descargar el original y retirar documentos obsoletos de forma sincronizada. |

---

## 2. Uso como Usuario Público (`/` y `/asistente`)

1. Ingresa a `https://asistente-upt.sytes.net`.
2. En el cuadro **"Escribe tu consulta..."** (o en la pestaña **`/asistente`**), escribe tu pregunta en español y presiona **Preguntar** (o pulsa alguno de los atajos sugeridos).
3. En segundos recibirás la respuesta estructurada con tres garantías:
   - **Citas verificables:** debajo de la respuesta se listan los manuales consultados indicando título del documento, **número de página** y fragmento exacto.
   - **Traza completa en 5 pasos:** al hacer clic en *"Ver traza completa"* podrás verificar cada etapa (*1. Validación → 2. Documentos → 3. Tus datos MCP → 4. Generación → 5. Verificación*).
   - **Abstención segura y derivación humana:** si el tema no existe en los manuales oficiales vigentes (por ejemplo, trámites externos fuera del corpus), el asistente **no inventa respuestas** y habilita la tarjeta para **registrar un ticket de atención con un asesor**.

---

## 3. Uso como Estudiante (`/portal`)

1. Haz clic en **Ingresar** en la barra superior (`/login`).
2. Inicia sesión con tus credenciales de estudiante. El sistema te redirigirá automáticamente a `/portal`.
3. Además de consultar manuales PDF, puedes preguntar directamente:
   - *"¿Qué clases tengo en mi horario?"* → invoca la herramienta MCP `getStudentSchedule` bajo tu identidad autenticada.
   - *"¿Cuál es el estado de mi trámite?"* → invoca `getStudentTramites`.
   - *"¿Cuál es el calendario académico vigente?"* → invoca `getAcademicCalendar`.
4. Al terminar, utiliza el botón **Cerrar sesión** para proteger tus datos personales.

---

## 4. Uso como Administrador Documental (`/admin`)

1. Inicia sesión en `/login` con credenciales de administrador (`ROLE_ADMIN`).
2. **Cargar un nuevo PDF:**
   - Selecciona un archivo `.pdf` legítimo con capa de texto extraíble (máximo `35 MB`, sin JavaScript embebido) y asigna un título descriptivo.
   - Presiona **Cargar e indexar**. El estado pasará automáticamente de `PENDIENTE` a `PROCESADO` mostrando la cantidad de fragmentos indexados.
   - Si el PDF es inválido o no contiene texto extraíble, el sistema mostrará un error claro (`HTTP 400` / estado `ERROR`) sin corromper los documentos existentes.
3. **Eliminar un documento vigente:**
   - Presiona **Eliminar** en la fila correspondiente. El documento pasa a estado `ELIMINADO` y sus fragmentos se retiran en el acto del motor de búsqueda vectorial para que no vuelva a ser citado.
4. **Monitorear estado de IA y nodos:**
   - En la parte superior del panel se visualiza el estado en tiempo real del Circuit Breaker (`CLOSED`, `OPEN` o `HALF_OPEN`), el nodo activo (*ProjectSevera* o *Respaldo API IA*) y el conteo de documentos/fragmentos indexados.

---

## 5. Buenas Prácticas de Consulta

- Para preguntas específicas de configuración o comandos, incluye el nombre técnico del servicio o propiedad (por ejemplo, `server.port`, `WireGuard`, `firewall`, `pwd`).
- Verifica siempre las tarjetas de fuente y página antes de aplicar un procedimiento crítico en servidores reales.
- No compartas credenciales de administrador ni subas documentos con información confidencial en colecciones públicas.
