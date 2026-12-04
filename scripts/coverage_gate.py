#!/usr/bin/env python3
"""Compare los contadores globales de dos informes JaCoCo sin redondear."""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def counters(path):
    root = ET.parse(path).getroot()
    if root.tag != 'report':
        raise ValueError('El archivo no es un informe JaCoCo')
    found = {}
    for item in root.findall('counter'):
        kind = item.get('type')
        if kind in ('LINE', 'BRANCH'):
            if kind in found:
                raise ValueError(f'Contador duplicado: {kind}')
            covered, missed = int(item.get('covered')), int(item.get('missed'))
            if covered < 0 or missed < 0 or covered + missed == 0:
                raise ValueError(f'Contador inválido: {kind}')
            found[kind] = (covered, covered + missed)
    if set(found) != {'LINE', 'BRANCH'}:
        raise ValueError('Faltan contadores globales LINE o BRANCH')
    return found


def compare(base, candidate):
    result = True
    for kind in ('LINE', 'BRANCH'):
        b, bt = base[kind]
        c, ct = candidate[kind]
        ok = c * bt >= b * ct
        print(f'{kind}: base {b}/{bt} ({100*b/bt:.4f}%), candidato {c}/{ct} ({100*c/ct:.4f}%): {"OK" if ok else "REGRESIÓN"}')
        result &= ok
    return result


def main():
    if len(sys.argv) != 3:
        print('Uso: python scripts/coverage_gate.py BASE.xml CANDIDATO.xml', file=sys.stderr)
        return 2
    try:
        return 0 if compare(counters(Path(sys.argv[1])), counters(Path(sys.argv[2]))) else 1
    except (OSError, ET.ParseError, ValueError, TypeError) as exc:
        print(f'Error de cobertura: {exc}', file=sys.stderr)
        return 2


if __name__ == '__main__':
    sys.exit(main())
