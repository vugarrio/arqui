#!/usr/bin/env python3
"""
Chequeo de los diagramas Mermaid del monorepo.

Motivo: un diagrama mal formado NO avisa al commitear — se descubre al abrir el .md
y encontrarse un "Parse error on line N" en vez del dibujo. Este script detecta los
fallos que se nos han colado de verdad, sin necesidad de instalar mermaid-cli.

Qué detecta:
  1. Etiquetas de flecha  |texto|  sin comillas que contengan ( ) { } [ ]
     Mermaid interpreta '(' como inicio de una forma de nodo y aborta con
     "Expecting 'SQE', 'DOUBLECIRCLEEND', ... got 'PS'".
     Mal:  A -->|REST + JWT (cutover pendiente)| B
     Bien: A -->|"REST + JWT (cutover pendiente)"| B
  2. Comillas sin cerrar en una línea (típico del texto de nodo partido con un
     salto de línea literal). Usa <br/> en su lugar: renderiza igual en todos los
     visores (GitHub, VS Code, IntelliJ, previsualizadores).
  3. Bloques ```mermaid sin cierre.

Uso:
    python3 scripts/check-mermaid.py            # todo el repo desde la raíz
    python3 scripts/check-mermaid.py docs/      # solo un subdirectorio

Salida: 0 si todo correcto, 1 si hay algo que corregir (apto para CI o pre-commit).
"""
import re
import sys
import pathlib

# Directorios que nunca contienen documentación nuestra
SKIP = ('node_modules', '/target/', '/.git/', '/dist/', '/build/')

FORMAS = '(){}[]'


def revisar_bloque(ruta: str, bloque: list[tuple[int, str]]) -> list[str]:
    """Devuelve la lista de problemas encontrados en un bloque mermaid."""
    fallos = []
    for num, linea in bloque:
        # 1) etiquetas |...| sin entrecomillar con caracteres de forma
        for etiqueta in re.findall(r'\|([^|]*)\|', linea):
            texto = etiqueta.strip()
            if texto.startswith('"') and texto.endswith('"'):
                continue
            malos = [c for c in FORMAS if c in texto]
            if malos:
                fallos.append(
                    f'{ruta}:{num}: etiqueta sin comillas con {"".join(malos)} '
                    f'→ |{texto}|   (envuélvela: |"{texto}"|)'
                )
        # 2) comilla sin cerrar → normalmente un salto de línea literal en el nodo
        if linea.count('"') % 2 == 1:
            fallos.append(
                f'{ruta}:{num}: comilla sin cerrar, ¿salto de línea literal en el texto '
                f'del nodo? usa <br/>  → {linea.strip()[:70]}'
            )
    return fallos


def main() -> int:
    raiz = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else '.')
    if not raiz.exists():
        print(f'No existe la ruta: {raiz}', file=sys.stderr)
        return 2

    fallos: list[str] = []
    diagramas = 0

    for md in sorted(raiz.rglob('*.md')):
        ruta = str(md)
        if any(s in ruta for s in SKIP):
            continue
        try:
            lineas = md.read_text(encoding='utf-8').splitlines()
        except (UnicodeDecodeError, OSError):
            continue

        dentro = False
        apertura = 0
        bloque: list[tuple[int, str]] = []

        for num, linea in enumerate(lineas, start=1):
            if not dentro and linea.strip().startswith('```mermaid'):
                dentro, apertura, bloque = True, num, []
            elif dentro and linea.strip() == '```':
                diagramas += 1
                fallos.extend(revisar_bloque(ruta, bloque))
                dentro = False
            elif dentro:
                bloque.append((num, linea))

        if dentro:
            fallos.append(f'{ruta}:{apertura}: bloque ```mermaid sin cerrar')

    for f in fallos:
        print(f)

    print(f'\n{diagramas} diagramas mermaid revisados · {len(fallos)} problemas')
    return 1 if fallos else 0


if __name__ == '__main__':
    sys.exit(main())
