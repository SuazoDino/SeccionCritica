"""Genera el modo oscuro: static/oscuro-app.css y static/oscuro-matricula.css, a partir de app.css y matricula.css.

Repite cada regla que declara colores, con el mismo selector y dentro de @media (prefers-color-scheme: dark):
  - Fondos, textos y bordes: se invierte la luminosidad conservando el tono y la saturación, así los contrastes
    del modo claro se mantienen (texto oscuro sobre claro pasa a texto claro sobre oscuro).
  - Sombras: siguen siendo oscuras (una sombra clara sería un brillo).
Las variables de :root se transforman igual. Cada archivo se carga junto a su original (ver fragmentos.html) y,
al final de todo, static/oscuro-ajustes.css con los retoques hechos a mano. En modo claro no tienen efecto.

Uso (desde Prototipo/): python3 herramientas/modo_oscuro.py
Volver a ejecutarlo cada vez que cambien los colores de app.css o matricula.css.
"""
import colorsys
import pathlib
import re

ESTATICOS = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources/static"
FUENTES = ["app.css", "matricula.css"]

PROPIEDADES = re.compile(r"^(color|background(-color|-image)?|border(-(top|right|bottom|left))?(-color)?|outline(-color)?|"
                         r"box-shadow|text-shadow|fill|stroke|caret-color|accent-color|text-decoration-color|"
                         r"column-rule(-color)?|--[\w-]+)$")
COLOR = re.compile(r"#[0-9a-fA-F]{3,8}\b|rgba?\([^)]*\)|\b(white|black)\b")
NOMBRES = {"white": "#ffffff", "black": "#000000"}

# Luminosidad del resultado: L' = MIN + (1 - L) * (MAX - MIN). Blanco → fondo de tarjeta, tinta → texto claro.
MIN, MAX = 0.115, 0.93


def a_rgba(texto):
    texto = NOMBRES.get(texto.lower(), texto)
    if texto.startswith("#"):
        h = texto[1:]
        if len(h) in (3, 4):
            h = "".join(c * 2 for c in h)
        r, g, b = (int(h[i:i + 2], 16) for i in (0, 2, 4))
        a = int(h[6:8], 16) / 255 if len(h) == 8 else 1.0
        return r, g, b, a
    partes = [p.strip() for p in re.split(r"[,\s/]+", texto[texto.index("(") + 1:-1]) if p.strip()]
    r, g, b = (float(p) for p in partes[:3])
    a = float(partes[3].rstrip("%")) / (100 if partes[3].endswith("%") else 1) if len(partes) > 3 else 1.0
    return r, g, b, a


def texto_color(r, g, b, a):
    r, g, b = (max(0, min(255, round(c))) for c in (r, g, b))
    if a >= 0.999:
        return f"#{r:02x}{g:02x}{b:02x}"
    return f"#{r:02x}{g:02x}{b:02x}{round(a * 255):02x}"


def invertir(color):
    r, g, b, a = a_rgba(color)
    h, l, s = colorsys.rgb_to_hls(r / 255, g / 255, b / 255)
    l2 = MIN + (1 - l) * (MAX - MIN)
    # Casi blancos (fondos) y casi negros (tinta) se vuelven grises con un leve tono: sin esto el fondo
    # #f6f7f2 saldría amarillento y el texto, cian. Los pasteles se vuelven tintes oscuros más apagados.
    if l > 0.94:
        s *= 0.1
    elif l > 0.9 or l < 0.18:
        s *= 0.3
    elif l > 0.8:
        s *= 0.6
    r2, g2, b2 = colorsys.hls_to_rgb(h, l2, s)
    return texto_color(r2 * 255, g2 * 255, b2 * 255, a)


def sombra(color):
    _, _, _, a = a_rgba(color)
    return texto_color(0, 0, 0, min(1.0, a * 2.2))


# Zonas que ya son oscuras en el diseño original y se dejan igual: el panel con la foto del login.
CONSERVAR = re.compile(r"^\.acceso(-marca)?(?![\w-])")


def transformar(propiedad, valor):
    """El valor con sus colores en versión oscura; sin colores literales (var(), url()) queda igual."""
    funcion = sombra if propiedad in ("box-shadow", "text-shadow") else invertir
    sin_urls = re.sub(r"url\([^)]*\)", "", valor)
    if not COLOR.search(sin_urls):
        return valor
    return COLOR.sub(lambda m: funcion(m.group(0)), valor)


def bloques(css):
    """Divide el CSS en (cabecera, cuerpo) de primer nivel, respetando llaves anidadas."""
    i, n = 0, len(css)
    while i < n:
        inicio = css.find("{", i)
        if inicio < 0:
            return
        cabecera = css[i:inicio].strip()
        nivel, j = 1, inicio + 1
        while nivel and j < n:
            nivel += {"{": 1, "}": -1}.get(css[j], 0)
            j += 1
        yield cabecera, css[inicio + 1:j - 1]
        i = j


def procesar(css, sangria="    "):
    salida = []
    for cabecera, cuerpo in bloques(css):
        if cabecera.startswith("@media") or cabecera.startswith("@supports"):
            interno = procesar(cuerpo, sangria + "    ")
            if interno:
                salida.append(f"{sangria}{cabecera} {{\n{interno}{sangria}}}\n")
            continue
        if cabecera.startswith("@"):
            continue  # @keyframes, @font-face: sin colores que importen
        selector = " ".join(cabecera.split())
        if all(CONSERVAR.match(parte.strip()) for parte in selector.split(",")):
            continue
        # Se copian TODAS las declaraciones de color de la regla, también las que usan var(): así el orden de
        # la cascada es el mismo que en el original (si no, una regla oscura anterior le ganaría a una
        # posterior del CSS claro que solo usa variables).
        declaraciones = []
        for decl in re.split(r";(?![^(]*\))", cuerpo):
            if ":" not in decl:
                continue
            propiedad, valor = (p.strip() for p in decl.split(":", 1))
            if PROPIEDADES.match(propiedad):
                declaraciones.append(f"{sangria}    {propiedad}: {transformar(propiedad, valor)};")
        if declaraciones:
            salida.append(f"{sangria}{selector} {{\n" + "\n".join(declaraciones) + f"\n{sangria}}}\n")
    return "".join(salida)


def main():
    for nombre in FUENTES:
        css = re.sub(r"/\*.*?\*/", "", (ESTATICOS / nombre).read_text(encoding="utf-8"), flags=re.S)
        salida = ESTATICOS / f"oscuro-{nombre}"
        salida.write_text(
            f"/* GENERADO por herramientas/modo_oscuro.py a partir de {nombre}: no editar a mano.\n"
            "   Los retoques manuales van en oscuro-ajustes.css. Sin @media: el <link> lleva media=\"(prefers-color-scheme:\n"
            "   dark)\" y tema.js lo cambia a \"all\" o \"not all\" cuando el usuario elige claro u oscuro. */\n"
            + procesar(css, sangria=""), encoding="utf-8")
        print(f"{salida.name}: {salida.stat().st_size} bytes")


if __name__ == "__main__":
    main()
