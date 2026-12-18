"""Generador de carga de Sección Crítica: solo biblioteca estándar de Python.

Mide tres escenarios con usuarios concurrentes, cada uno con su propia sesión:
  login      inicio de sesión (BCrypt) de N alumnos a la vez
  oferta     GET /oferta repetido R veces por cada alumno
  matricula  N alumnos piden la MISMA sección a la vez (contención por SELECT ... FOR UPDATE)

Uso:
  python3 rendimiento/carga.py --url http://localhost:18080 --usuarios 50 --repeticiones 20 --seccion 123

Requiere los alumnos de rendimiento/sembrar.sql (contraseña Matricula2026). Imprime percentiles por escenario
y un JSON final para pegarlo en el informe.
"""
import argparse
import http.cookiejar
import json
import re
import statistics
import threading
import time
import urllib.parse
import urllib.request

CSRF = re.compile(r'name="_csrf" value="([^"]+)"')
CLAVE = "Matricula2026"


class SinRedireccion(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


class PoliticaLocal(http.cookiejar.DefaultCookiePolicy):
    """El perfil prod marca la cookie como Secure; en la medición local (http://localhost) se envía igual."""

    def return_ok_secure(self, cookie, request):
        return True


class Alumno:
    def __init__(self, base, codigo):
        self.base = base
        self.codigo = codigo
        self.jar = http.cookiejar.CookieJar(PoliticaLocal())
        self.web = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar), SinRedireccion())

    def _pedir(self, ruta, datos=None):
        cuerpo = urllib.parse.urlencode(datos).encode() if datos is not None else None
        try:
            with self.web.open(self.base + ruta, data=cuerpo, timeout=60) as r:
                return r.status, r.headers.get("Location", ""), r.read().decode("utf-8", "replace")
        except urllib.error.HTTPError as e:
            return e.code, e.headers.get("Location", ""), ""

    def csrf(self, ruta):
        return CSRF.search(self._pedir(ruta)[2]).group(1)

    def login(self):
        token = self.csrf("/login")
        inicio = time.perf_counter()
        estado, destino, _ = self._pedir("/login", {"codigo": self.codigo, "clave": CLAVE, "_csrf": token})
        duracion = time.perf_counter() - inicio
        return duracion, estado == 302 and destino.endswith("/inicio")

    def oferta(self):
        inicio = time.perf_counter()
        estado, _, _ = self._pedir("/oferta")
        return time.perf_counter() - inicio, estado == 200

    def matricular(self, seccion, token):
        inicio = time.perf_counter()
        estado, destino, _ = self._pedir("/matricular", {"seccion": seccion, "_csrf": token})
        return time.perf_counter() - inicio, estado == 302


def en_paralelo(tareas):
    """Lanza todas las tareas a la vez (barrera) y devuelve sus resultados y el tiempo total."""
    resultados = [None] * len(tareas)
    barrera = threading.Barrier(len(tareas))

    def correr(i, tarea):
        barrera.wait()
        resultados[i] = tarea()

    hilos = [threading.Thread(target=correr, args=(i, t)) for i, t in enumerate(tareas)]
    inicio = time.perf_counter()
    for h in hilos:
        h.start()
    for h in hilos:
        h.join()
    return resultados, time.perf_counter() - inicio


def resumen(nombre, muestras, total):
    tiempos = sorted(d * 1000 for d, _ in muestras)
    errores = sum(1 for _, ok in muestras if not ok)

    def pct(p):
        return tiempos[min(len(tiempos) - 1, int(round(p / 100 * (len(tiempos) - 1))))]

    fila = {
        "escenario": nombre, "peticiones": len(tiempos), "errores": errores,
        "p50_ms": round(pct(50), 1), "p95_ms": round(pct(95), 1), "p99_ms": round(pct(99), 1),
        "max_ms": round(tiempos[-1], 1), "media_ms": round(statistics.fmean(tiempos), 1),
        "rps": round(len(tiempos) / total, 1),
    }
    print(f"{nombre:<10} n={fila['peticiones']:<5} err={errores:<3} p50={fila['p50_ms']:>7} "
          f"p95={fila['p95_ms']:>7} p99={fila['p99_ms']:>7} max={fila['max_ms']:>7} ms  {fila['rps']} req/s")
    return fila


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--url", default="http://localhost:18080")
    p.add_argument("--usuarios", type=int, default=50)
    p.add_argument("--repeticiones", type=int, default=20)
    p.add_argument("--seccion", type=int, required=True)
    a = p.parse_args()

    alumnos = [Alumno(a.url, f"2099{n:04d}P") for n in range(1, a.usuarios + 1)]
    filas = []

    logins, total = en_paralelo([al.login for al in alumnos])
    filas.append(resumen("login", logins, total))

    # Calentamiento: la primera vista compila plantillas y llena la caché de Thymeleaf y del JIT.
    for al in alumnos[:5]:
        al.oferta()

    def ronda(al):
        return lambda: [al.oferta() for _ in range(a.repeticiones)]

    rondas, total = en_paralelo([ronda(al) for al in alumnos])
    filas.append(resumen("oferta", [m for r in rondas for m in r], total))

    tokens = [al.csrf("/oferta") for al in alumnos]
    pedidos, total = en_paralelo([lambda al=al, t=t: al.matricular(a.seccion, t) for al, t in zip(alumnos, tokens)])
    filas.append(resumen("matricula", pedidos, total))

    print(json.dumps(filas, ensure_ascii=False))


if __name__ == "__main__":
    main()
