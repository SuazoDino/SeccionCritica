"""Resume una grabación JFR: qué métodos propios y de librerías consumen el CPU de una petición.

Uso:
  jfr print --events jdk.ExecutionSample --stack-depth 80 grabacion.jfr > muestras.txt
  python3 rendimiento/perfil.py muestras.txt MatriculaController.oferta

Para cada muestra cuyo stack pasa por el filtro (p. ej. MatriculaController.oferta) cuenta:
  - el método de la cima (tiempo propio) y
  - el primer método de pe.uni.seccioncritica en el stack (a qué código nuestro se atribuye).
"""
import collections
import re
import sys

MARCO = re.compile(r"^\s+([\w.$<>]+)\(")


def muestras(ruta):
    actual = []
    for linea in open(ruta, encoding="utf-8"):
        if linea.startswith("jdk.ExecutionSample"):
            if actual:
                yield actual
            actual = []
        else:
            m = MARCO.match(linea)
            if m:
                actual.append(m.group(1))
    if actual:
        yield actual


def main():
    ruta, filtro = sys.argv[1], sys.argv[2]
    total = 0
    cima = collections.Counter()
    propio = collections.Counter()
    for pila in muestras(ruta):
        if not any(filtro in f for f in pila):
            continue
        total += 1
        cima[pila[0]] += 1
        propio[next((f for f in pila if f.startswith("pe.uni.seccioncritica")), "(librerías)")] += 1
    print(f"Muestras que pasan por {filtro}: {total}\n")
    print("Código propio más cercano a la cima:")
    for metodo, n in propio.most_common(12):
        print(f"  {100 * n / total:5.1f} %  {metodo}")
    print("\nMétodos en la cima del stack (tiempo propio):")
    for metodo, n in cima.most_common(15):
        print(f"  {100 * n / total:5.1f} %  {metodo}")


if __name__ == "__main__":
    main()
