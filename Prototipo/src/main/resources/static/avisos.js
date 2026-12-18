// Se carga en el <head>, antes de pintar: los avisos del servidor (.alerta) se mostrarán como globo en la
// esquina (matricula.js), así que se ocultan desde el principio para que no parpadeen arriba de la página.
// Respaldo: si matricula.js no llega a ejecutarse en 3 segundos, el aviso vuelve a verse en la página.
document.documentElement.classList.add('avisos-flotantes');
setTimeout(() => {
  if (!window.avisosMostrados) document.documentElement.classList.remove('avisos-flotantes');
}, 3000);
