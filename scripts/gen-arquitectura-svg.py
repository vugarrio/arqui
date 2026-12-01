"""Genera docs/assets/arquitectura.svg (diagrama de arquitectura del README).

Uso:  python3 scripts/gen-arquitectura-svg.py docs/assets/arquitectura.svg
El SVG es un artefacto generado: si cambia la arquitectura, edita este script y regenera.

Estilo "carriles" (como un gitGraph): cada capa es un carril horizontal con línea
punteada y etiqueta en píldora; Kafka es un bus horizontal grueso; los eventos se
pintan del color del micro que los publica.
"""
import sys
from xml.sax.saxutils import escape

OUT = sys.argv[1]
W, H = 1160, 650
CHAR = 6.4  # ancho medio aproximado por carácter a 11px

C = {
    "gw": "#6B7280",
    "user": "#7C5CD6",
    "product": "#2F6FD6",
    "order": "#E8603C",
    "notif": "#0F9D8F",
    "billing": "#C98A1B",
    "kafka": "#9CA3AF",
    "infra": "#6B7280",
    "front": "#374151",
}
TINT = {
    "gw": "#F3F4F6", "front": "#FFFFFF", "user": "#F1EDFC", "product": "#E8F0FC", "order": "#FDEDE8",
    "notif": "#E3F5F3", "billing": "#FBF3E2", "infra": "#F6F6F4",
}
INK = "#1F2937"
MUTED = "#6B7280"

out = []
add = out.append


def pill(cx, cy, text, color, bg="#FFFFFF", size=11, bold=False):
    w = len(text) * CHAR * size / 11 + 14
    h = size + 8
    weight = ' font-weight="600"' if bold else ""
    add(f'<rect x="{cx - w/2:.1f}" y="{cy - h/2:.1f}" width="{w:.1f}" height="{h}" rx="{h/2:.1f}" '
        f'fill="{bg}" stroke="{color}" stroke-width="1"/>')
    add(f'<text x="{cx:.1f}" y="{cy + size*0.36:.1f}" font-size="{size}" text-anchor="middle" '
        f'fill="{color}"{weight}>{escape(text)}</text>')


def node(cx, cy, w, h, key, lines):
    add(f'<rect x="{cx - w/2}" y="{cy - h/2}" width="{w}" height="{h}" rx="10" '
        f'fill="{TINT[key]}" stroke="{C[key]}" stroke-width="2"/>')
    n = len(lines)
    top = cy - (n - 1) * 8
    for i, (txt, cls) in enumerate(lines):
        if cls == "title":
            add(f'<text x="{cx}" y="{top + i*16 + 4}" font-size="14" font-weight="600" '
                f'text-anchor="middle" fill="{INK}">{escape(txt)}</text>')
        else:
            add(f'<text x="{cx}" y="{top + i*16 + 4}" font-size="11.5" text-anchor="middle" '
                f'fill="{MUTED}">{escape(txt)}</text>')


def path(d, color, width=4, dashed=False, arrow=None):
    dash = ' stroke-dasharray="6 5"' if dashed else ""
    mk = f' marker-end="url(#a-{arrow})"' if arrow else ""
    add(f'<path d="{d}" fill="none" stroke="{color}" stroke-width="{width}" '
        f'stroke-linecap="round" stroke-linejoin="round"{dash}{mk}/>')


def dot(cx, cy, color, hollow=False):
    fill = "#FFFFFF" if hollow else color
    add(f'<circle cx="{cx}" cy="{cy}" r="7" fill="{fill}" stroke="{color}" stroke-width="3"/>')


# ── Cabecera ────────────────────────────────────────────────────────────
add(f'<svg viewBox="0 0 {W} {H}" xmlns="http://www.w3.org/2000/svg" role="img" '
    f'aria-labelledby="ttl dsc" font-family="-apple-system, BlinkMacSystemFont, \'Segoe UI\', '
    f'Helvetica, Arial, sans-serif">')
add('<title id="ttl">Arquitectura de arqui tras la fase 6</title>')
add('<desc id="dsc">arqui-web (web y cms) entra por el gateway, que enruta a user-ms, product-ms, '
    'order-ms, notification-ms y billing-ms. product-ms y order-ms publican eventos en Kafka con '
    'outbox; order-ms consume los de producto, y notification-ms y billing-ms los de pedido. '
    'order-ms usa Redis para el carrito y el banco mock para cobrar; notification-ms usa Redis '
    'Pub/Sub para el push web SSE y un servidor SMTP para el email. Cada micro tiene su propia base de '
    'datos en PostgreSQL, y los seis servicios exportan trazas, logs y métricas a otel-lgtm.</desc>')
add('<defs>')
for k, col in C.items():
    add(f'<marker id="a-{k}" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5" '
        f'markerHeight="5" orient="auto-start-reverse"><path d="M0 0 L10 5 L0 10 z" fill="{col}"/></marker>')
add('</defs>')
add(f'<rect x="1" y="1" width="{W-2}" height="{H-2}" rx="14" fill="#FFFFFF" stroke="#E5E7EB" stroke-width="1.5"/>')

# ── Carriles ────────────────────────────────────────────────────────────
LANES = [("Frontend", 70, "product"), ("Edge", 168, "gw"), ("Microservicios", 300, "gw"),
         ("Kafka :9092", 430, "gw"), ("Infraestructura", 545, "gw")]
for label, y, _ in LANES:
    add(f'<line x1="170" y1="{y}" x2="{W-25}" y2="{y}" stroke="#D1D5DB" stroke-width="1.2" '
        f'stroke-dasharray="3 4"/>')
for label, y, _ in LANES:
    w = len(label) * CHAR * 12 / 11 + 20
    add(f'<rect x="{150 - w:.1f}" y="{y - 12}" width="{w:.1f}" height="24" rx="5" fill="#F3F4F6"/>')
    add(f'<text x="{150 - w/2:.1f}" y="{y + 4.5}" font-size="12.5" font-weight="500" '
        f'text-anchor="middle" fill="#374151">{escape(label)}</text>')

# Columnas de los micros
X = {"user": 250, "product": 410, "order": 570, "notif": 730, "billing": 890}
MY, MH, MW = 300, 66, 142           # centro, alto y ancho de los nodos de micro
MTOP, MBOT = MY - MH/2, MY + MH/2
GX, GY, GW_, GH = 570, 168, 380, 50  # gateway
BUS = 430

# ── Gateway → micros (raíl con esquinas redondeadas) ───────────────────
RAIL = 222
r = 14
path(f"M{GX} {GY + GH/2} L{GX} {RAIL}", C["gw"], 5)
for k, x in X.items():
    if x == GX:
        path(f"M{x} {RAIL} L{x} {MTOP - 2}", C["gw"], 5, arrow="gw")
        continue
    s = 1 if x > GX else -1
    path(f"M{GX} {RAIL} L{x - s*r} {RAIL} Q{x} {RAIL} {x} {RAIL + r} L{x} {MTOP - 2}",
         C["gw"], 5, arrow="gw")
ROUTES = {"user": "/api/auth · users · roles", "product": "/api/products",
          "order": "/api/cart · orders · …", "notif": "/api/notifications",
          "billing": "/api/invoices"}
for k, x in X.items():
    pill(x, 248, ROUTES[k], C["gw"], size=10.5)

# ── Frontend → gateway ─────────────────────────────────────────────────
WEBX, CMSX, FY = 480, 660, 70
for fx in (WEBX, CMSX):
    s = 1 if fx > GX else -1
    path(f"M{fx} {FY + 18} L{fx} {FY + 38} Q{fx} {FY + 48} {fx - s*10} {FY + 48} "
         f"L{GX + s*10} {FY + 48} Q{GX} {FY + 48} {GX} {FY + 58} L{GX} {GY - GH/2 - 2}",
         C["front"], 4, arrow="front")
node(WEBX, FY, 130, 36, "front", [("web · tienda :5174", "sub")])
node(CMSX, FY, 130, 36, "front", [("cms · gestión :5175", "sub")])
add(f'<text x="{WEBX}" y="{FY + 4}" font-size="13" font-weight="600" text-anchor="middle" '
    f'fill="{INK}"></text>')
pill(GX + 98, FY + 48, "REST + JWT", C["front"], size=10.5)

# ── Kafka: bus y eventos ───────────────────────────────────────────────
add(f'<line x1="345" y1="{BUS}" x2="{W - 45}" y2="{BUS}" stroke="{C["kafka"]}" '
    f'stroke-width="10" stroke-linecap="round"/>')
# product publica
path(f"M{X['product']} {MBOT + 2} L{X['product']} {BUS - 9}", C["product"], 4, arrow="product")
# order consume Product*
path(f"M{X['order'] - 34} {BUS - 9} L{X['order'] - 34} {MBOT + 2}", C["product"], 4, arrow="product")
# order publica
path(f"M{X['order']} {MBOT + 2} L{X['order']} {BUS - 9}", C["order"], 4, arrow="order")
# notification y billing consumen
for k in ("notif", "billing"):
    path(f"M{X[k]} {BUS - 9} L{X[k]} {MBOT + 2}", C["order"], 4, arrow="order")
dot(X["product"], BUS, C["product"])
dot(X["order"] - 34, BUS, C["product"], hollow=True)
dot(X["order"], BUS, C["order"])
dot(X["notif"], BUS, C["order"], hollow=True)
dot(X["billing"], BUS, C["order"], hollow=True)
pill(X["product"], 372, "Product* · outbox", C["product"])
pill(X["order"], 372, "Order* · outbox", C["order"])
pill(X["notif"], 360, "Paid · Shipped · Delivered", C["order"])
pill(X["billing"], 372, "OrderPaid → factura", C["order"])
add(f'<text x="{W - 45}" y="{BUS + 26}" font-size="10.5" text-anchor="end" fill="{MUTED}">'
    f'consumidores idempotentes + DLQ</text>')

# ── Infraestructura ────────────────────────────────────────────────────
IY = 545
PGX, BANKX, REDX = 250, 470, 760
# order → banco (izquierda) y → Redis (derecha)
ox = X["order"]
gl = (X['product'] + X['order']) / 2   # hueco product|order
gr = (X['order'] + X['notif']) / 2     # hueco order|notification
path(f"M{ox - MW/2} {MY + 18} L{gl + r} {MY + 18} Q{gl} {MY + 18} {gl} {MY + 18 + r} L{gl} {IY - 23 - 2}",
     C["order"], 2.5, dashed=True, arrow="order")
path(f"M{ox + MW/2} {MY + 18} L{gr - r} {MY + 18} Q{gr} {MY + 18} {gr} {MY + 18 + r} L{gr} {IY - r} Q{gr} {IY} {gr + r} {IY} L{REDX - 72} {IY}",
     C["order"], 2.5, dashed=True, arrow="order")
# notification → Redis (Pub/Sub)
path(f"M{X['notif'] + 34} {MBOT + 2} L{X['notif'] + 34} {IY - 25}", C["notif"], 2.5,
     dashed=True, arrow="notif")
# notification → SMTP (email)
SMTPX, LGTMX = 920, 1065
nx = X["notif"] + 62
path(f"M{nx} {MBOT + 2} L{nx} {IY - 60} Q{nx} {IY - 46} {nx + r} {IY - 46} L{SMTPX - r} {IY - 46} "
     f"Q{SMTPX} {IY - 46} {SMTPX} {IY - 32} L{SMTPX} {IY - 25}", C["notif"], 2.5, dashed=True, arrow="notif")
node(PGX, IY, 150, 46, "infra", [("PostgreSQL :5432", "title"), ("una BD por micro", "sub")])
node(SMTPX, IY, 130, 46, "infra", [("SMTP", "title"), ("email", "sub")])
node(LGTMX, IY, 140, 46, "infra", [("Observabilidad", "title"), ("otel-lgtm · Grafana", "sub")])
add(f'<text x="{LGTMX}" y="{IY + 40}" font-size="10.5" text-anchor="middle" fill="{MUTED}">'
    f'trazas · logs · métricas</text>')
node(BANKX, IY, 140, 46, "infra", [("banco (mock)", "title"), ("callback HMAC", "sub")])
node(REDX, IY, 140, 46, "infra", [("Redis :6379", "title"), ("carrito · Pub/Sub SSE", "sub")])

# ── Nodos (encima de las líneas) ───────────────────────────────────────
node(GX, GY, GW_, GH, "gw", [("gateway :8080", "title"),
                             ("punto único /api/** · JWT en el edge · X-Trace-Id", "sub")])
MICROS = {
    "user": [("user-ms :8081", "title"), ("userdb", "sub"), ("emite JWT RS256", "sub")],
    "product": [("product-ms :8085", "title"), ("productdb", "sub"), ("fichas y precios", "sub")],
    "order": [("order-ms :8084", "title"), ("orderdb", "sub"), ("carrito · pedidos · pago", "sub")],
    "notif": [("notification-ms", "title"), (":8082 · notificationdb", "sub"), ("email · push SSE", "sub")],
    "billing": [("billing-ms :8086", "title"), ("billingdb", "sub"), ("facturas · PDF", "sub")],
}
for k, lines in MICROS.items():
    node(X[k], MY, MW, MH, k, lines)

# ── Leyenda ─────────────────────────────────────────────────────────────
LY = H - 24
add(f'<line x1="40" y1="{LY}" x2="70" y2="{LY}" stroke="{C["gw"]}" stroke-width="4" stroke-linecap="round"/>')
add(f'<text x="78" y="{LY + 4}" font-size="11" fill="{MUTED}">REST síncrono vía gateway</text>')
add(f'<circle cx="262" cy="{LY}" r="6" fill="{C["order"]}"/>')
add(f'<text x="274" y="{LY + 4}" font-size="11" fill="{MUTED}">publica en Kafka</text>')
add(f'<circle cx="388" cy="{LY}" r="6" fill="#FFFFFF" stroke="{C["order"]}" stroke-width="3"/>')
add(f'<text x="400" y="{LY + 4}" font-size="11" fill="{MUTED}">consume (color = micro que publica)</text>')
add(f'<line x1="624" y1="{LY}" x2="654" y2="{LY}" stroke="{C["infra"]}" stroke-width="2.5" stroke-dasharray="6 5"/>')
add(f'<text x="662" y="{LY + 4}" font-size="11" fill="{MUTED}">usa infraestructura</text>')

add('</svg>')
open(OUT, "w", encoding="utf-8").write("\n".join(out) + "\n")
print("ok", OUT)
