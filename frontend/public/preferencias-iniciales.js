// Aplica tema e idioma ANTES del primer render para evitar el destello del modo incorrecto.
// Archivo externo (no inline) para cumplir la CSP script-src 'self' del proxy de staging.
try {
  // 'system' es un valor historico: se resuelve una sola vez aqui; sin valor, claro.
  var p = localStorage.getItem('incidesec.theme');
  var dark = p === 'dark' || (p === 'system' && matchMedia('(prefers-color-scheme: dark)').matches);
  document.documentElement.classList.toggle('dark', dark);
  var l = localStorage.getItem('incidesec.lang');
  document.documentElement.lang = l === 'en' || l === 'es' ? l : (navigator.language || 'es').toLowerCase().indexOf('en') === 0 ? 'en' : 'es';
} catch (e) {}
