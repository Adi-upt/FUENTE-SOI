/**
 * Utilidades seguras de renderizado Markdown y retroalimentación excluyente para el Asistente RAG + MCP.
 */
window.SeveraChatUi = (() => {
  function escapeHtml(text) {
    return String(text ?? '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function formatInline(escapedLine) {
    return escapedLine
      .replace(/`([^`\n]+)`/g, '<code class="px-1 bg-light border rounded">$1</code>')
      .replace(/\*\*([^*\n]+)\*\*/g, '<strong>$1</strong>')
      .replace(/(^|[^\*])\*([^*\n]+)\*/g, '$1<em>$2</em>');
  }

  function renderSafeMarkdown(rawText) {
    const cleaned = String(rawText ?? '')
      .replace(/\s*【\d+(?:†[^】]*)?】/g, '')
      .trim();
    if (!cleaned) return '';

    const lines = escapeHtml(cleaned).split(/\r?\n/);
    const htmlParts = [];
    let inList = false;

    for (const line of lines) {
      const trimmed = line.trim();
      const bulletMatch = trimmed.match(/^(?:[-*•]|\d+\.)\s+(.*)$/);
      if (bulletMatch) {
        if (!inList) {
          htmlParts.push('<ul class="mb-2 ps-3">');
          inList = true;
        }
        htmlParts.push(`<li>${formatInline(bulletMatch[1])}</li>`);
        continue;
      }

      if (inList) {
        htmlParts.push('</ul>');
        inList = false;
      }

      if (!trimmed) {
        continue;
      }
      htmlParts.push(`<p class="mb-2 last-mb-0">${formatInline(trimmed)}</p>`);
    }

    if (inList) {
      htmlParts.push('</ul>');
    }
    return htmlParts.join('');
  }

  function wireExclusiveFeedback(container, question) {
    const buttons = Array.from(container.querySelectorAll('.btn-fb'));
    if (!buttons.length) return;
    let voted = false;

    buttons.forEach(btn => {
      btn.addEventListener('click', async () => {
        if (voted) return;
        voted = true;
        const helpful = btn.getAttribute('data-helpful') === 'true';

        buttons.forEach(other => {
          other.disabled = true;
          other.classList.add('opacity-50');
        });
        btn.classList.remove('opacity-50');
        btn.classList.add('fw-semibold');
        btn.textContent = helpful ? 'Útil ✓' : 'No útil ✓';

        try {
          await fetch('/api/chat/feedback', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ helpful, question })
          });
        } catch (err) {
          // Mantiene estado visual incluso ante latencia de red
        }
      });
    });
  }

  function formatSourceTag(toolName) {
    const labels = {
      getStudentSchedule: 'Mi horario',
      getStudentTramites: 'Mis trámites',
      getAcademicCalendar: 'Calendario académico',
      getDocumentIndexStatus: 'Catálogo oficial',
      getServiceStatus: 'Estado del sistema'
    };
    return labels[toolName] || toolName;
  }

  return {
    escapeHtml,
    renderSafeMarkdown,
    wireExclusiveFeedback,
    formatSourceTag
  };
})();
