// ---------------------------------------------------------------------------
// Tema claro / oscuro. Por defecto sigue al sistema; el botón de la barra fija
// uno u otro y se recuerda en este navegador. Los oscuro-*.css (y el logo blanco)
// llevan data-oscuro: aquí solo se cambia su atributo media.
// ---------------------------------------------------------------------------
(() => {
  const CLAVE = 'sc-tema';
  const SISTEMA = '(prefers-color-scheme: dark)';
  const consulta = window.matchMedia(SISTEMA);

  const leer = () => {
    try {
      const valor = localStorage.getItem(CLAVE);
      return valor === 'claro' || valor === 'oscuro' ? valor : null;
    } catch (e) {
      return null;
    }
  };

  let elegido = leer();
  const esOscuro = () => (elegido ? elegido === 'oscuro' : consulta.matches);

  const ICONO_LUNA = '<svg class="icono" viewBox="0 0 24 24" aria-hidden="true"><path d="M20 14.5A8 8 0 0 1 9.5 4 8 8 0 1 0 20 14.5z"/></svg>';
  const ICONO_SOL = '<svg class="icono" viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></svg>';

  function aplicar() {
    const oscuro = esOscuro();
    const media = elegido ? (oscuro ? 'all' : 'not all') : SISTEMA;
    document.querySelectorAll('[data-oscuro]').forEach(el => { el.media = media; });
    document.documentElement.dataset.tema = oscuro ? 'oscuro' : 'claro';
    document.documentElement.style.colorScheme = oscuro ? 'dark' : 'light';
    document.querySelectorAll('.cambiar-tema').forEach(boton => {
      const texto = oscuro ? 'Cambiar a modo claro' : 'Cambiar a modo oscuro';
      boton.innerHTML = oscuro ? ICONO_SOL : ICONO_LUNA;
      boton.title = texto;
      boton.setAttribute('aria-label', texto);
    });
  }

  function alternar() {
    elegido = esOscuro() ? 'claro' : 'oscuro';
    try {
      localStorage.setItem(CLAVE, elegido);
    } catch (e) {
      // Sin almacenamiento (modo privado): el cambio vale hasta recargar.
    }
    aplicar();
  }

  aplicar(); // los <link> ya están en el DOM: este script va al final del <head>
  consulta.addEventListener('change', () => { if (!elegido) aplicar(); });

  document.addEventListener('DOMContentLoaded', () => {
    const boton = document.createElement('button');
    boton.type = 'button';
    boton.className = 'cambiar-tema secundario';
    boton.addEventListener('click', alternar);
    const barra = document.querySelector('.barra-derecha');
    if (barra) {
      barra.insertBefore(boton, barra.querySelector('.usuario-chip') || barra.firstChild);
    } else {
      boton.classList.add('flotante');
      document.body.appendChild(boton);
    }
    aplicar(); // también el logo blanco del <body>
  });
})();
