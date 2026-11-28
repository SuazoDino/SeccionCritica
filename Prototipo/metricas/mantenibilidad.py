"""
Índice de Mantenibilidad (MI) por método, a partir del reporte de PMD (McCabe) y del código fuente.

    MI = 171 - 5.2 ln(V) - 0.23 CC - 16.2 ln(LOC)        (escala original; >85 alto, 65-85 moderado, <65 bajo)
    MI normalizado = max(0, MI * 100 / 171)              (escala 0-100; >=20 bueno, 10-19 moderado, <10 bajo)

V es el volumen de Halstead (N log2 n) calculado sobre los tokens del método, CC la complejidad ciclomática
que reporta PMD y LOC las líneas no vacías sin comentarios. Solo usa la biblioteca estándar de Python.

Uso: python3 metricas/mantenibilidad.py metricas/target/pmd.xml   (variable TOP=n para listar n métodos)
"""
import re, math, sys, os, xml.etree.ElementTree as ET
pmd = sys.argv[1]
KEYWORDS = set("""abstract assert boolean break byte case catch char class const continue default do double else enum
extends final finally float for goto if implements import instanceof int interface long native new package private
protected public return short static strictfp super switch synchronized this throw throws transient try void volatile
while var record yield""".split())
OPS = sorted(""">>>= <<= >>= >>> ... -> :: ++ -- && || == != <= >= += -= *= /= %= &= |= ^= << >> + - * / % = < > ! ~ ? : & | ^ ; , . ( ) [ ] { } @""".split(), key=len, reverse=True)
TOKEN = re.compile(r'"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|[A-Za-z_$][\w$]*|\d[\w.]*|' + "|".join(re.escape(o) for o in OPS))
LITERAL = re.compile(r'"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|/\*[\s\S]*?\*/|//[^\n]*')

def cuerpo(texto, linea):
    """Texto del método que empieza en `linea` (1-based), hasta su llave de cierre."""
    lineas = texto.split('\n'); inicio = sum(len(l) + 1 for l in lineas[:linea - 1])
    limpio = LITERAL.sub(lambda m: ' ' * len(m.group()), texto)   # mismas posiciones, sin llaves falsas
    i = limpio.find('{', inicio); fin_decl = limpio.find(';', inicio)
    if i < 0 or (0 <= fin_decl < i): return None
    nivel = 0
    for j in range(i, len(limpio)):
        if limpio[j] == '{': nivel += 1
        elif limpio[j] == '}':
            nivel -= 1
            if nivel == 0: return texto[inicio:j + 1]
    return None

def mi(codigo, cc):
    sin = re.sub(r'/\*[\s\S]*?\*/|//[^\n]*', '', codigo)
    loc = sum(1 for l in sin.splitlines() if l.strip())
    ops, opnds = [], []
    for t in TOKEN.findall(sin):
        (ops if t in KEYWORDS or not re.match(r'[\w"\'$]', t) else opnds).append(t)
    n = len(set(ops)) + len(set(opnds)); N = len(ops) + len(opnds)
    v = N * math.log2(n) if n > 1 else 1
    original = 171 - 5.2 * math.log(max(v, 1)) - 0.23 * cc - 16.2 * math.log(max(loc, 1))
    return original, max(0.0, original * 100 / 171), loc

ns = {'p': 'http://pmd.sourceforge.net/report/2.0.0'}
metodos = []
for f in ET.parse(pmd).getroot().findall('p:file', ns):
    ruta = f.get('name'); texto = open(ruta, encoding='utf-8').read()
    for v in f.findall('p:violation', ns):
        m = re.search(r"The (?:method|constructor) '([^']+)' has a cyclomatic complexity of (\d+)", ' '.join(v.text.split()))
        if not m: continue
        c = cuerpo(texto, int(v.get('beginline')))
        if c is None: continue
        orig, norm, loc = mi(c, int(m.group(2)))
        metodos.append((orig, norm, os.path.basename(ruta)[:-5], m.group(1).split('(')[0], int(m.group(2)), loc))

orig = [x[0] for x in metodos]; norm = [x[1] for x in metodos]
print(f"métodos {len(metodos)}  MI original promedio {sum(orig)/len(orig):.1f}  (normalizado 0-100: {sum(norm)/len(norm):.1f})")
print("escala original (SEI): >85 alto:", sum(o > 85 for o in orig), " 65-85 moderado:", sum(65 <= o <= 85 for o in orig), " <65 bajo:", sum(o < 65 for o in orig))
print("escala 0-100 (Visual Studio): >=20 bueno:", sum(n >= 20 for n in norm), " 10-19 moderado:", sum(10 <= n < 20 for n in norm), " <10 bajo:", sum(n < 10 for n in norm))
clases = {}
for x in metodos: clases.setdefault(x[2], []).append(x[0])
print("--- clases con MI original promedio más bajo")
for c, vs in sorted(clases.items(), key=lambda kv: sum(kv[1]) / len(kv[1]))[:8]: print(f"  {sum(vs)/len(vs):6.1f}  {c} ({len(vs)} métodos)")
print("--- métodos con MI más bajo")
for x in sorted(metodos)[:int(os.environ.get("TOP","8"))]: print(f"  {x[0]:6.1f} (0-100: {x[1]:5.1f})  {x[2]}.{x[3]}  McCabe {x[4]}  LOC {x[5]}")
