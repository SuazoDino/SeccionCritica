// ---------------------------------------------------------------------------
// Diálogos con SweetAlert2. Si la librería no cargó, todo sigue funcionando con
// los avisos del servidor y el confirm() del navegador.
// ---------------------------------------------------------------------------
// Mismo tema que la página (sistema o el elegido con el botón de tema.js), leído al abrir cada diálogo.
const temaDialogo = () => ({ theme: document.documentElement.dataset.tema === 'oscuro' ? 'dark' : 'light' });

const MixinDialogo = window.Swal ? Swal.mixin({
  buttonsStyling: false,
  reverseButtons: true,
  focusCancel: false,
  customClass: {
    popup: 'sc-popup',
    title: 'sc-titulo',
    htmlContainer: 'sc-texto',
    actions: 'sc-acciones',
    confirmButton: 'boton',
    cancelButton: 'boton secundario',
  },
}) : null;

const MixinAviso = window.Swal ? Swal.mixin({
  toast: true,
  position: 'top-end',
  showConfirmButton: false,
  showCloseButton: true,
  customClass: { popup: 'sc-toast' },
  didOpen: toast => {
    toast.addEventListener('mouseenter', Swal.stopTimer);
    toast.addEventListener('mouseleave', Swal.resumeTimer);
  },
}) : null;
const Dialogo = MixinDialogo && { fire: opciones => MixinDialogo.fire({ ...temaDialogo(), ...opciones }) };
const Aviso = MixinAviso && { fire: opciones => MixinAviso.fire({ ...temaDialogo(), ...opciones }) };

// Error de una operación: modal claro, en vez del <dialog> del servidor.
const errorDialog = document.getElementById('error-matricula');
if (errorDialog) {
  const mensaje = errorDialog.querySelector('#error-mensaje')?.textContent || '';
  if (Dialogo) {
    errorDialog.remove();
    Dialogo.fire({
      icon: 'error',
      title: 'No pudimos confirmar la operación',
      text: mensaje,
      confirmButtonText: 'Entendido',
    });
  } else if (typeof errorDialog.showModal === 'function') {
    errorDialog.showModal();
  } else {
    errorDialog.setAttribute('open', '');
  }
}

// Mensajes de éxito y error del servidor (.alerta): globo en la esquina. El de éxito se cierra solo a los
// 6 segundos (se pausa con el mouse encima); el de error se queda hasta cerrarlo, para que se alcance a leer.
// avisos.js ya los ocultó antes de pintar la página; sin SweetAlert2 se vuelven a mostrar en la página.
if (Aviso) {
  window.avisosMostrados = true;
  document.querySelectorAll('.contenido .alerta.exito, .contenido .alerta.error').forEach(alerta => {
    const exito = alerta.classList.contains('exito');
    Aviso.fire({
      icon: exito ? 'success' : 'error',
      title: alerta.textContent.trim(),
      timer: exito ? 6000 : undefined,
      timerProgressBar: exito,
    });
  });
} else {
  document.documentElement.classList.remove('avisos-flotantes');
}

// Confirmación antes de enviar. Atributos del formulario:
//   data-confirmar         texto de la pregunta (obligatorio para confirmar)
//   data-confirmar-titulo  título del diálogo
//   data-confirmar-boton   texto del botón de aceptar
//   data-peligro           la acción deshace algo: botón rojo e ícono de advertencia
function bloquearBoton(form) {
  const button = form.querySelector('button[type="submit"], button:not([type])');
  if (button) {
    button.disabled = true;
    button.textContent = 'Procesando…';
  }
}

document.querySelectorAll('form[method="post"]').forEach(form => {
  form.addEventListener('submit', event => {
    if (form.dataset.confirmar && !form.dataset.confirmado) {
      event.preventDefault();
      event.stopImmediatePropagation();
      const peligro = 'peligro' in form.dataset;
      if (!Dialogo) {
        if (confirm(form.dataset.confirmar)) { form.dataset.confirmado = '1'; bloquearBoton(form); form.submit(); }
        return;
      }
      Dialogo.fire({
        icon: peligro ? 'warning' : 'question',
        title: form.dataset.confirmarTitulo || '¿Confirmas esta acción?',
        text: form.dataset.confirmar, // texto plano: los nombres vienen de la base y no se interpretan como HTML
        showCancelButton: true,
        confirmButtonText: form.dataset.confirmarBoton || 'Sí, continuar',
        cancelButtonText: 'Cancelar',
        customClass: {
          popup: 'sc-popup',
          title: 'sc-titulo',
          htmlContainer: 'sc-texto',
          actions: 'sc-acciones',
          confirmButton: peligro ? 'boton boton-peligro' : 'boton',
          cancelButton: 'boton secundario',
        },
      }).then(resultado => {
        if (!resultado.isConfirmed) return;
        form.dataset.confirmado = '1';
        bloquearBoton(form);
        form.submit();
      });
      return;
    }
    bloquearBoton(form);
  });
});

// Al volver con el botón "atrás" el navegador puede restaurar la página con los botones bloqueados.
window.addEventListener('pageshow', event => {
  if (event.persisted) window.location.reload();
});

// Los eventos que se superponen se distribuyen en carriles sin ocultarse.
document.querySelectorAll('.columna-dia').forEach(day => {
  const events = [...day.querySelectorAll('.evento')].sort((a, b) => +a.dataset.inicio - +b.dataset.inicio);
  let group = [], end = -1;
  function layout() {
    const lanes = [];
    for (const event of group) {
      let lane = lanes.findIndex(until => until <= +event.dataset.inicio);
      if (lane < 0) lane = lanes.length;
      lanes[lane] = +event.dataset.fin;
      event.dataset.lane = lane;
    }
    for (const event of group) {
      event.style.left = `calc(${100 * +event.dataset.lane / lanes.length}% + 3px)`;
      event.style.width = `calc(${100 / lanes.length}% - 6px)`;
    }
  }
  for (const event of events) {
    if (+event.dataset.inicio >= end) { layout(); group = []; end = -1; }
    group.push(event); end = Math.max(end, +event.dataset.fin);
  }
  layout();
});

const daySelect = document.getElementById('dia-agenda');
if (daySelect) {
  const mobile = window.matchMedia('(max-width:700px)');
  function showDay() {
    document.querySelectorAll('.agenda [data-dia]').forEach(column => {
      column.classList.toggle('dia-oculto', mobile.matches && column.dataset.dia !== daySelect.value);
    });
  }
  daySelect.addEventListener('change', showDay);
  mobile.addEventListener('change', showDay);
  showDay();
}

// Búsqueda y filtros de la oferta, sin recargar la página.
const buscador = document.getElementById('buscar-curso');
if (buscador) {
  const normalizar = texto => texto.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
  const cursos = [...document.querySelectorAll('.curso-fila')];
  const botones = [...document.querySelectorAll('.filtro')];
  const sinResultados = document.querySelector('.sin-resultados');
  let filtro = 'todos';

  function aplicar() {
    const consulta = normalizar(buscador.value.trim());
    let visibles = 0;
    for (const curso of cursos) {
      const coincide = (filtro === 'todos' || curso.dataset.filtro === filtro)
        && normalizar(curso.dataset.busqueda).includes(consulta);
      curso.hidden = !coincide;
      if (coincide) visibles++;
    }
    sinResultados.hidden = visibles > 0;
  }

  botones.forEach(boton => boton.addEventListener('click', () => {
    filtro = boton.dataset.filtro;
    botones.forEach(b => {
      b.classList.toggle('activo', b === boton);
      b.setAttribute('aria-pressed', String(b === boton));
    });
    aplicar();
  }));
  buscador.addEventListener('input', aplicar);
}

// Búsqueda y filtros de las tablas del panel de administración (ocupación, cursos y alumnos).
document.querySelectorAll('.barra-oferta[data-tabla]').forEach(barra => {
  const tabla = document.getElementById(barra.dataset.tabla);
  if (!tabla) return;
  const normalizar = texto => (texto || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
  const filas = [...tabla.querySelectorAll('tbody tr')];
  const entrada = barra.querySelector('.buscar-tabla');
  const botones = [...barra.querySelectorAll('.filtro')];
  const contenedor = tabla.closest('.tarjeta-tabla');
  const sinResultados = contenedor && contenedor.nextElementSibling?.classList.contains('sin-resultados')
    ? contenedor.nextElementSibling : null;
  let filtro = 'todos';

  function aplicar() {
    const consulta = normalizar(entrada ? entrada.value.trim() : '');
    let visibles = 0;
    for (const fila of filas) {
      const etiquetas = (fila.dataset.filtro || '').split(/\s+/);
      const coincide = (filtro === 'todos' || etiquetas.includes(filtro))
        && normalizar(fila.dataset.busqueda).includes(consulta);
      fila.hidden = !coincide;
      if (coincide) visibles++;
    }
    if (sinResultados) sinResultados.hidden = visibles > 0;
    if (contenedor) contenedor.hidden = visibles === 0;
  }

  botones.forEach(boton => boton.addEventListener('click', () => {
    filtro = boton.dataset.filtro;
    botones.forEach(b => {
      b.classList.toggle('activo', b === boton);
      b.setAttribute('aria-pressed', String(b === boton));
    });
    aplicar();
  }));
  if (entrada) entrada.addEventListener('input', aplicar);
});

// Página de error: "Regresar" solo aparece si hay una página anterior en esta pestaña.
document.querySelectorAll('[data-regresar]').forEach(boton => {
  if (history.length > 1) boton.hidden = false;
  boton.addEventListener('click', () => history.back());
});

// Horario de una sesión (Cursos y secciones): muestra la duración, sugiere el fin 2 horas después del inicio
// y atenúa las horas de la práctica cuando se elige "Sin práctica".
document.querySelectorAll('[data-selector-sesion]').forEach(caja => {
  const inicio = caja.querySelector('select[name$="Inicio"]');
  const fin = caja.querySelector('select[name$="Fin"]');
  const aviso = caja.querySelector('.duracion-sesion');
  const minutos = valor => { const [h, m] = (valor || '').split(':').map(Number); return h * 60 + m; };
  const texto = sel => sel.selectedOptions[0]?.textContent.trim() || '';
  const sinDia = () => caja.querySelector('input[type=radio][value=""]')?.checked;

  function actualizar() {
    const sinPractica = sinDia();
    caja.classList.toggle('sin-practica', !!sinPractica);
    aviso.classList.remove('mal');
    if (sinPractica) { aviso.textContent = 'La sección no tendrá práctica.'; return; }
    if (!inicio.value || !fin.value) { aviso.textContent = ''; return; }
    const duracion = minutos(fin.value) - minutos(inicio.value);
    if (duracion <= 0) {
      aviso.textContent = 'La hora de fin debe ser después de la de inicio.';
      aviso.classList.add('mal');
      return;
    }
    const horas = Math.floor(duracion / 60), resto = duracion % 60;
    const largo = (horas ? `${horas} ${horas === 1 ? 'hora' : 'horas'}` : '') + (resto ? `${horas ? ' y ' : ''}${resto} min` : '');
    aviso.textContent = `${largo} · ${texto(inicio)} a ${texto(fin)}`;
  }

  inicio.addEventListener('change', () => {
    // Sugerencia: 2 horas después, si el fin está vacío o quedó antes del inicio.
    if (inicio.value && (!fin.value || minutos(fin.value) <= minutos(inicio.value))) {
      const sugerido = minutos(inicio.value) + 120;
      const valor = `${String(Math.floor(sugerido / 60)).padStart(2, '0')}:${String(sugerido % 60).padStart(2, '0')}`;
      if ([...fin.options].some(o => o.value === valor)) fin.value = valor;
    }
    actualizar();
  });
  fin.addEventListener('change', actualizar);
  caja.querySelectorAll('input[type=radio]').forEach(r => r.addEventListener('change', actualizar));
  actualizar();
});
