"""Genera los diagramas SVG de docs/architecture.md (mismo estilo que docs/assets/arquitectura.svg).

Uso:  python3 scripts/gen-architecture-svgs.py docs/assets
Escribe:
  architecture-topologia.svg   topología real (micros, plataforma, Kafka, infraestructura)
  architecture-objetivo.svg    arquitectura objetivo de la tienda (con la masterdata de una fase futura)
  architecture-pedido.svg      máquina de estados del pedido (order-ms)

Son artefactos generados: si cambia la arquitectura, edita este script y regenera.
Estilo "carriles" (como un gitGraph): cada capa es un carril horizontal con línea punteada y
etiqueta; Kafka es un bus horizontal grueso; los eventos van del color del micro que los publica.
"""
import os
import sys
from xml.sax.saxutils import escape

OUT_DIR = sys.argv[1]
CHAR = 6.4  # ancho medio aproximado por carácter a 11px

C = {
    "gw": "#6B7280", "user": "#7C5CD6", "product": "#2F6FD6", "order": "#E8603C",
    "notif": "#0F9D8F", "billing": "#C98A1B", "kafka": "#9CA3AF", "infra": "#6B7280",
    "front": "#374151", "future": "#9CA3AF", "plat": "#7C5CD6", "fail": "#B91C1C",
}
TINT = {
    "gw": "#F3F4F6", "front": "#FFFFFF", "user": "#F1EDFC", "product": "#E8F0FC",
    "order": "#FDEDE8", "notif": "#E3F5F3", "billing": "#FBF3E2", "infra": "#F6F6F4",
    "future": "#FFFFFF", "fail": "#FDECEC", "plat": "#F1EDFC",
}
INK = "#1F2937"
MUTED = "#6B7280"
FONT = "-apple-system, BlinkMacSystemFont, 'Segoe UI', Helvetica, Arial, sans-serif"


class Svg:
    def __init__(self, w, h, title, desc):
        self.w, self.h, self.out = w, h, []
        self.add(f'<svg viewBox="0 0 {w} {h}" xmlns="http://www.w3.org/2000/svg" role="img" '
                 f'aria-labelledby="ttl dsc" font-family="{FONT}">')
        self.add(f'<title id="ttl">{escape(title)}</title>')
        self.add(f'<desc id="dsc">{escape(desc)}</desc>')
        self.add('<defs>')
        for k, col in C.items():
            self.add(f'<marker id="a-{k}" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5" '
                     f'markerHeight="5" orient="auto-start-reverse"><path d="M0 0 L10 5 L0 10 z" '
                     f'fill="{col}"/></marker>')
        self.add('</defs>')
        self.add(f'<rect x="1" y="1" width="{w-2}" height="{h-2}" rx="14" fill="#FFFFFF" '
                 f'stroke="#E5E7EB" stroke-width="1.5"/>')

    def add(self, s):
        self.out.append(s)

    def lanes(self, lanes, x_end=None, label_right=150):
        x_end = x_end or self.w - 25
        for _, y in lanes:
            self.add(f'<line x1="{label_right + 20}" y1="{y}" x2="{x_end}" y2="{y}" stroke="#D1D5DB" '
                     f'stroke-width="1.2" stroke-dasharray="3 4"/>')
        for label, y in lanes:
            w = len(label) * CHAR * 12 / 11 + 20
            self.add(f'<rect x="{label_right - w:.1f}" y="{y - 12}" width="{w:.1f}" height="24" rx="5" '
                     f'fill="#F3F4F6"/>')
            self.add(f'<text x="{label_right - w/2:.1f}" y="{y + 4.5}" font-size="12.5" font-weight="500" '
                     f'text-anchor="middle" fill="#374151">{escape(label)}</text>')

    def pill(self, cx, cy, text, color, bg="#FFFFFF", size=11, bold=False, dashed=False, align="center"):
        w = len(text) * CHAR * size / 11 * (1.12 if bold else 1) + 14
        if align == "left":
            cx += w / 2
        elif align == "right":
            cx -= w / 2
        h = size + 8
        weight = ' font-weight="600"' if bold else ""
        dash = ' stroke-dasharray="4 3"' if dashed else ""
        self.add(f'<rect x="{cx - w/2:.1f}" y="{cy - h/2:.1f}" width="{w:.1f}" height="{h}" '
                 f'rx="{h/2:.1f}" fill="{bg}" stroke="{color}" stroke-width="1"{dash}/>')
        self.add(f'<text x="{cx:.1f}" y="{cy + size*0.36:.1f}" font-size="{size}" text-anchor="middle" '
                 f'fill="{color}"{weight}>{escape(text)}</text>')

    def node(self, cx, cy, w, h, key, lines, dashed=False):
        dash = ' stroke-dasharray="6 4"' if dashed else ""
        self.add(f'<rect x="{cx - w/2}" y="{cy - h/2}" width="{w}" height="{h}" rx="10" '
                 f'fill="{TINT[key]}" stroke="{C[key]}" stroke-width="2"{dash}/>')
        n = len(lines)
        top = cy - (n - 1) * 8
        for txt, cls in lines:
            est = len(txt) * CHAR * (14 / 11 if cls == "title" else 11.5 / 11) * 0.95
            if est > w - 6:
                print(f"AVISO: '{txt}' (~{est:.0f}px) no cabe en una caja de {w}px", file=sys.stderr)
        for i, (txt, cls) in enumerate(lines):
            if cls == "title":
                self.add(f'<text x="{cx}" y="{top + i*16 + 4}" font-size="14" font-weight="600" '
                         f'text-anchor="middle" fill="{INK}">{escape(txt)}</text>')
            else:
                self.add(f'<text x="{cx}" y="{top + i*16 + 4}" font-size="11.5" text-anchor="middle" '
                         f'fill="{MUTED}">{escape(txt)}</text>')

    def path(self, d, color_key, width=4, dashed=False, arrow=True):
        dash = ' stroke-dasharray="6 5"' if dashed else ""
        mk = f' marker-end="url(#a-{color_key})"' if arrow else ""
        self.add(f'<path d="{d}" fill="none" stroke="{C[color_key]}" stroke-width="{width}" '
                 f'stroke-linecap="round" stroke-linejoin="round"{dash}{mk}/>')

    def dot(self, cx, cy, color_key, hollow=False, r=7):
        fill = "#FFFFFF" if hollow else C[color_key]
        self.add(f'<circle cx="{cx}" cy="{cy}" r="{r}" fill="{fill}" stroke="{C[color_key]}" '
                 f'stroke-width="3"/>')

    def bus(self, x1, x2, y, label=None):
        self.add(f'<line x1="{x1}" y1="{y}" x2="{x2}" y2="{y}" stroke="{C["kafka"]}" stroke-width="10" '
                 f'stroke-linecap="round"/>')
        if label:
            self.add(f'<text x="{x2}" y="{y + 26}" font-size="10.5" text-anchor="end" fill="{MUTED}">'
                     f'{escape(label)}</text>')

    def text(self, x, y, s, size=11, color=MUTED, anchor="start", weight=None):
        wt = f' font-weight="{weight}"' if weight else ""
        self.add(f'<text x="{x}" y="{y}" font-size="{size}" text-anchor="{anchor}" fill="{color}"{wt}>'
                 f'{escape(s)}</text>')

    def legend(self, items, y=None):
        """items: (kind, color_key, texto) con kind en line|dashed|dot|hollow|badge."""
        y = y or self.h - 24
        x = 40
        for kind, key, label in items:
            if kind in ("line", "dashed"):
                dash = ' stroke-dasharray="6 5"' if kind == "dashed" else ""
                width = 4 if kind == "line" else 2.5
                self.add(f'<line x1="{x}" y1="{y}" x2="{x + 30}" y2="{y}" stroke="{C[key]}" '
                         f'stroke-width="{width}" stroke-linecap="round"{dash}/>')
                tx = x + 38
            elif kind in ("dot", "hollow"):
                fill = "#FFFFFF" if kind == "hollow" else C[key]
                self.add(f'<circle cx="{x + 6}" cy="{y}" r="6" fill="{fill}" stroke="{C[key]}" '
                         f'stroke-width="3"/>')
                tx = x + 18
            else:  # badge
                self.add(f'<rect x="{x}" y="{y - 8}" width="16" height="16" rx="4" fill="{TINT[key]}" '
                         f'stroke="{C[key]}" stroke-width="1.5"/>')
                tx = x + 24
            self.text(tx, y + 4, label)
            x = tx + len(label) * CHAR + 28

    def save(self, name):
        self.add('</svg>')
        path = os.path.join(OUT_DIR, name)
        with open(path, "w", encoding="utf-8") as f:
            f.write("\n".join(self.out) + "\n")
        print("ok", path)


def gateway_rail(s, gx, gy, gh, xs, mtop, rail, routes, r=14):
    """Raíl del gateway a cada micro, con esquinas redondeadas y una píldora de ruta."""
    s.path(f"M{gx} {gy + gh/2} L{gx} {rail}", "gw", 5, arrow=False)
    for k, x in xs.items():
        if x == gx:
            s.path(f"M{x} {rail} L{x} {mtop - 2}", "gw", 5)
            continue
        d = 1 if x > gx else -1
        s.path(f"M{gx} {rail} L{x - d*r} {rail} Q{x} {rail} {x} {rail + r} L{x} {mtop - 2}", "gw", 5)
    for k, x in xs.items():
        if routes.get(k):
            s.pill(x, rail + 26, routes[k], C["gw"], size=10.5)


def badge(s, cx, cy, text="starter"):
    """Distintivo en la esquina de un micro: usa arqui-platform."""
    w = len(text) * CHAR * 9.5 / 11 + 12
    s.add(f'<rect x="{cx - w/2:.1f}" y="{cy - 8}" width="{w:.1f}" height="16" rx="4" fill="{TINT["plat"]}" '
          f'stroke="{C["plat"]}" stroke-width="1.5"/>')
    s.add(f'<text x="{cx:.1f}" y="{cy + 3.5}" font-size="9.5" text-anchor="middle" fill="{C["plat"]}" '
          f'font-weight="600">{escape(text)}</text>')


# ════════════════════════════════════════════════════════════════════════
# 1. Topología real
# ════════════════════════════════════════════════════════════════════════
def topologia():
    W, H = 1120, 700
    s = Svg(W, H, "Topología real de arqui (fases 0-6)",
            "arqui-web (web y cms) entra por el gateway, que enruta a user-ms, product-ms, order-ms, "
            "notification-ms y billing-ms; el stream SSE de notificaciones también pasa por el gateway. "
            "notification-ms, product-ms, order-ms y billing-ms usan arqui-platform (BOM y "
            "security-starter). product-ms y order-ms publican en Kafka con outbox; order-ms consume los "
            "eventos de producto, y notification-ms y billing-ms los de pedido. order-ms usa Redis para el "
            "carrito y el banco mock para cobrar; notification-ms usa Redis Pub/Sub para el fanout SSE y "
            "mailpit para el email. Los seis servicios exportan trazas, logs y métricas a otel-lgtm.")
    LY = {"Frontend": 70, "Edge": 168, "Microservicios": 305, "Kafka :9092": 432, "Infraestructura": 560}
    s.lanes(list(LY.items()))
    X = {"user": 250, "product": 410, "order": 570, "notif": 730, "billing": 890}
    MY, MH, MW = LY["Microservicios"], 66, 150
    MTOP, MBOT = MY - MH/2, MY + MH/2
    GX, GY, GH = 570, LY["Edge"], 50
    BUS = LY["Kafka :9092"]
    IY = LY["Infraestructura"]

    gateway_rail(s, GX, GY, GH, X, MTOP, 222, {
        "user": "/api/auth · users · roles", "product": "/api/products",
        "order": "/api/cart · orders · …", "notif": "/api/notifications · SSE",
        "billing": "/api/invoices"})

    # Frontend → gateway
    FY = LY["Frontend"]
    s.path(f"M{GX} {FY + 22} L{GX} {GY - GH/2 - 2}", "front", 4)
    s.node(GX, FY, 250, 44, "front", [("arqui-web · React 19", "title"), ("web :5174 · cms :5175", "sub")])
    s.pill(GX + 8, FY + 56, "REST + JWT + SSE", C["front"], size=10.5, align="left")

    # Kafka
    s.bus(345, W - 45, BUS, "consumidores idempotentes + DLQ")
    s.path(f"M{X['product']} {MBOT + 2} L{X['product']} {BUS - 9}", "product", 4)
    s.path(f"M{X['order'] - 34} {BUS - 9} L{X['order'] - 34} {MBOT + 2}", "product", 4)
    s.path(f"M{X['order']} {MBOT + 2} L{X['order']} {BUS - 9}", "order", 4)
    for k in ("notif", "billing"):
        s.path(f"M{X[k]} {BUS - 9} L{X[k]} {MBOT + 2}", "order", 4)
    s.dot(X["product"], BUS, "product")
    s.dot(X["order"] - 34, BUS, "product", hollow=True)
    s.dot(X["order"], BUS, "order")
    s.dot(X["notif"], BUS, "order", hollow=True)
    s.dot(X["billing"], BUS, "order", hollow=True)
    s.pill(X["product"], BUS - 54, "outbox", C["product"])
    s.pill(X["order"], BUS - 54, "outbox", C["order"])
    s.pill(X["notif"] - 8, BUS - 54, "Order*", C["order"], align="right")
    s.pill(X["billing"], BUS - 54, "OrderPaid", C["order"])

    # Infraestructura
    PGX, BANKX, REDX, SMTPX, LGTMX = 250, 470, 700, 875, 1030
    gl = (X["product"] + X["order"]) / 2
    gr = (X["order"] + X["notif"]) / 2
    r = 14
    s.path(f"M{X['order'] - MW/2} {MY + 18} L{gl + r} {MY + 18} Q{gl} {MY + 18} {gl} {MY + 18 + r} "
           f"L{gl} {IY - 25}", "order", 2.5, dashed=True)
    s.path(f"M{X['order'] + MW/2} {MY + 18} L{gr - r} {MY + 18} Q{gr} {MY + 18} {gr} {MY + 18 + r} "
           f"L{gr} {IY - 25}", "order", 2.5, dashed=True)
    s.path(f"M{X['notif'] + 34} {MBOT + 2} L{X['notif'] + 34} {IY - 25}", "notif", 2.5, dashed=True)
    nx = X["notif"] + 62
    s.path(f"M{nx} {MBOT + 2} L{nx} {IY - 60} Q{nx} {IY - 46} {nx + r} {IY - 46} L{SMTPX - r} {IY - 46} "
           f"Q{SMTPX} {IY - 46} {SMTPX} {IY - 32} L{SMTPX} {IY - 25}", "notif", 2.5, dashed=True)
    s.node(PGX, IY, 150, 46, "infra", [("PostgreSQL :5432", "title"), ("una BD por micro", "sub")])
    s.node(BANKX, IY, 140, 46, "infra", [("banco (mock)", "title"), ("callback HMAC", "sub")])
    s.node(REDX, IY, 140, 46, "infra", [("Redis :6379", "title"), ("carrito · Pub/Sub SSE", "sub")])
    s.node(SMTPX, IY, 140, 46, "infra", [("mailpit :1025", "title"), ("SMTP de desarrollo", "sub")])
    s.node(LGTMX, IY, 140, 46, "infra", [("otel-lgtm", "title"), ("OTLP :4318 · Grafana", "sub")])
    s.text(LGTMX, IY + 40, "trazas · logs · métricas", 10.5, MUTED, "middle")

    # Nodos encima de las líneas
    s.node(GX, GY, 380, GH, "gw", [("gateway :8080", "title"),
                                   ("SCG reactivo · CORS · JWT en el edge · X-Trace-Id", "sub")])
    MICROS = {
        "user": [("user-ms :8081", "title"), ("userdb", "sub"), ("JWT RS256 · JWKS", "sub")],
        "product": [("product-ms :8085", "title"), ("productdb", "sub"), ("fichas y precios", "sub")],
        "order": [("order-ms :8084", "title"), ("orderdb", "sub"), ("carrito · pedidos · pago", "sub")],
        "notif": [("notification-ms", "title"), (":8082 · notificationdb", "sub"), ("email · SMS · push", "sub")],
        "billing": [("billing-ms :8086", "title"), ("billingdb", "sub"), ("facturas · PDF", "sub")],
    }
    for k, lines in MICROS.items():
        s.node(X[k], MY, MW, MH, k, lines)
    for k in ("product", "order", "notif", "billing"):
        badge(s, X[k] + MW/2 - 26, MTOP)

    s.legend([("line", "gw", "REST síncrono vía gateway"), ("dot", "order", "publica en Kafka"),
              ("hollow", "order", "consume (color = quien publica)"),
              ("dashed", "infra", "usa infraestructura"),
              ("badge", "plat", "usa arqui-platform")])
    s.save("architecture-topologia.svg")


# ════════════════════════════════════════════════════════════════════════
# 2. Arquitectura objetivo de la tienda
# ════════════════════════════════════════════════════════════════════════
def objetivo():
    W, H = 1260, 620
    s = Svg(W, H, "Arquitectura objetivo de la tienda",
            "web y cms entran por el gateway, que enruta a user-ms, product-ms, order-ms, notification-ms, "
            "billing-ms y a un servicio de masterdata que se implementará en una fase futura. product-ms "
            "publica Product* y PriceChanged; order-ms publica OrderPaid v2, OrderExpired, OrderShipped y "
            "OrderDelivered; el servicio de masterdata publicará CategoryChanged y TaxRateChanged. order-ms "
            "consume Product*, notification-ms los eventos de pedido y billing-ms OrderPaid. order-ms "
            "cobra a través de un ACL con el banco mock, con callback asíncrono HMAC.")
    LY = {"Frontend": 70, "Edge": 168, "Servicios": 310,
          "Kafka :9092": 450, "Externos": 545}
    s.lanes(list(LY.items()))
    X = {"user": 255, "product": 425, "order": 595, "master": 765, "notif": 935, "billing": 1105}
    MY, MH, MW = LY["Servicios"], 80, 164
    MTOP, MBOT = MY - MH/2, MY + MH/2
    GX, GY, GH = 680, LY["Edge"], 50
    BUS = LY["Kafka :9092"]

    gateway_rail(s, GX, GY, GH, X, MTOP, 222, {})
    FY = LY["Frontend"]
    s.path(f"M{GX} {FY + 20} L{GX} {GY - GH/2 - 2}", "front", 4)
    s.node(GX, FY, 260, 40, "front", [("web :5174 · cms :5175", "title")])
    s.pill(GX + 72, FY + 52, "REST + JWT + SSE", C["front"], size=10.5)

    s.bus(330, W - 45, BUS, "arqui.product.events · arqui.order.events")
    # publicadores
    s.path(f"M{X['product']} {MBOT + 2} L{X['product']} {BUS - 9}", "product", 4)
    s.path(f"M{X['order']} {MBOT + 2} L{X['order']} {BUS - 9}", "order", 4)
    s.path(f"M{X['master']} {MBOT + 2} L{X['master']} {BUS - 9}", "future", 3, dashed=True)
    # consumidores
    s.path(f"M{X['order'] - 36} {BUS - 9} L{X['order'] - 36} {MBOT + 2}", "product", 4)
    for k in ("notif", "billing"):
        s.path(f"M{X[k]} {BUS - 9} L{X[k]} {MBOT + 2}", "order", 4)
    s.dot(X["product"], BUS, "product")
    s.dot(X["order"] - 36, BUS, "product", hollow=True)
    s.dot(X["order"], BUS, "order")
    s.dot(X["master"], BUS, "future", hollow=True)
    s.dot(X["notif"], BUS, "order", hollow=True)
    s.dot(X["billing"], BUS, "order", hollow=True)
    # order → banco (ACL)
    EY = LY["Externos"]
    gl = (X["product"] + X["order"]) / 2
    r = 14
    s.path(f"M{X['order'] - MW/2} {MY + 26} L{gl + r} {MY + 26} Q{gl} {MY + 26} {gl} {MY + 26 + r} "
           f"L{gl} {EY - 25}", "order", 2.5, dashed=True)
    s.pill(gl - 22, EY - 50, "ACL", C["order"], size=10.5)
    s.node(gl, EY, 210, 46, "infra", [("banco (mock) ✅", "title"), ("callback asíncrono HMAC", "sub")])

    s.pill(X["product"] - 10, BUS - 24, "Product* · PriceChanged ✅", C["product"], size=10.5, align="right")
    s.pill(X["order"], BUS - 70, "OrderPaid v2 · OrderExpired ✅", C["order"], size=10.5)
    s.pill(X["order"], BUS - 46, "OrderShipped · OrderDelivered ✅", C["order"], size=10.5)
    s.pill(X["master"], BUS - 22, "CategoryChanged · TaxRateChanged ⏳", C["future"], size=10.5,
           dashed=True)
    s.pill(X["notif"], BUS - 70, "Paid · Shipped · Delivered ✅", C["order"], size=10.5)
    s.pill(X["billing"], BUS - 46, "OrderPaid ✅", C["order"], size=10.5)

    s.node(GX, GY, 400, GH, "gw", [("gateway :8080 ✅", "title"),
                                   ("routing · CORS · JWT en el edge · traza W3C", "sub")])
    MICROS = {
        "user": ("user", [("user-ms :8081 ✅", "title"), ("JWT + JWKS", "sub")]),
        "product": ("product", [("product-ms :8085 ✅", "title"), ("fichas · precios", "sub")]),
        "order": ("order", [("order-ms :8084 ✅", "title"), ("carrito · pedidos · stock", "sub"),
                            ("cupones · backoffice", "sub"), ("módulo payment", "sub")]),
        "master": ("future", [("masterdata", "title"), ("categorías · IVA · marcas", "sub"),
                              ("⏳ fase futura", "sub")]),
        "notif": ("notif", [("notification-ms ✅", "title"), (":8082 · email", "sub"),
                            ("entrega digital · SSE", "sub")]),
        "billing": ("billing", [("billing-ms :8086 ✅", "title"), ("facturas · PDF", "sub")]),
    }
    for k, (key, lines) in MICROS.items():
        s.node(X[k], MY, MW, MH, key, lines, dashed=(key == "future"))

    s.legend([("line", "gw", "REST vía gateway"), ("dot", "order", "publica"),
              ("hollow", "order", "consume (color = quien publica)"),
              ("dashed", "future", "⏳ diseñado, aún no implementado"), ("dashed", "order", "integración externa")])
    s.save("architecture-objetivo.svg")


# ════════════════════════════════════════════════════════════════════════
# 3. Máquina de estados del pedido
# ════════════════════════════════════════════════════════════════════════
def pedido():
    W, H = 1060, 430
    s = Svg(W, H, "Máquina de estados del pedido (order-ms)",
            "El checkout crea el pedido en PENDING_PAYMENT (CREATED es efímero, dentro de la transacción). "
            "Desde PENDING_PAYMENT: cobro OK pasa a PAID, cobro KO a PAYMENT_FAILED y, al vencer el TTL de "
            "unos 15 minutos, a EXPIRED. Desde PAID: el backoffice lo pasa a SHIPPED y después a DELIVERED; "
            "un pedido 100 % digital pasa directo a DELIVERED. CANCELLED (refund) existe en el dominio "
            "pero no tiene caso de uso implementado.")
    LY = {"Digital": 90, "Camino feliz": 190, "Terminales": 310}
    s.lanes(list(LY.items()), label_right=140)
    MAIN = LY["Camino feliz"]
    X = {"start": 210, "pending": 370, "paid": 560, "shipped": 750, "delivered": 940}
    r = 18

    # línea principal
    s.path(f"M{X['start']} {MAIN} L{X['delivered']} {MAIN}", "order", 6, arrow=False)
    # atajo digital: PAID → DELIVERED por arriba
    dy = LY["Digital"]
    s.path(f"M{X['paid']} {MAIN} L{X['paid']} {dy + r} Q{X['paid']} {dy} {X['paid'] + r} {dy} "
           f"L{X['delivered'] - r} {dy} Q{X['delivered']} {dy} {X['delivered']} {dy + r} "
           f"L{X['delivered']} {MAIN - 12}", "user", 5)
    s.pill((X["paid"] + X["delivered"]) / 2, dy, "100 % digital, directo", C["user"], size=11)
    # ramas a terminales desde PENDING_PAYMENT
    ty = LY["Terminales"]
    fx1, fx2 = X["pending"] - 85, X["pending"] + 85
    s.path(f"M{X['pending']} {MAIN} L{X['pending']} {MAIN + 30} Q{X['pending']} {MAIN + 30 + r} "
           f"{X['pending'] - r} {MAIN + 30 + r} L{fx1 + r} {MAIN + 30 + r} Q{fx1} {MAIN + 30 + r} {fx1} "
           f"{MAIN + 30 + 2*r} L{fx1} {ty - 12}", "fail", 4)
    s.path(f"M{X['pending']} {MAIN + 30} L{X['pending']} {MAIN + 30} Q{X['pending']} {MAIN + 30 + r} "
           f"{X['pending'] + r} {MAIN + 30 + r} L{fx2 - r} {MAIN + 30 + r} Q{fx2} {MAIN + 30 + r} {fx2} "
           f"{MAIN + 30 + 2*r} L{fx2} {ty - 12}", "fail", 4)
    s.path(f"M{X['pending']} {MAIN + 8} L{X['pending']} {MAIN + 30}", "fail", 4, arrow=False)
    # CANCELLED desde PAID (sin caso de uso)
    cx = X["paid"] + 100
    s.path(f"M{X['paid']} {MAIN} L{X['paid']} {MAIN + 30} Q{X['paid']} {MAIN + 30 + r} {X['paid'] + r} "
           f"{MAIN + 30 + r} L{cx - r} {MAIN + 30 + r} Q{cx} {MAIN + 30 + r} {cx} {MAIN + 30 + 2*r} "
           f"L{cx} {ty - 12}", "future", 3, dashed=True)

    # puntos (encima de las líneas) y etiquetas de estado
    s.add(f'<circle cx="{X["start"]}" cy="{MAIN}" r="9" fill="{C["front"]}"/>')
    s.text(X["start"], MAIN + 32, "checkout", 11, MUTED, "middle")
    for k, label in (("pending", "PENDING_PAYMENT"), ("paid", "PAID"), ("shipped", "SHIPPED")):
        s.dot(X[k], MAIN, "order", r=9)
        s.pill(X[k], MAIN - 30, label, C["order"], size=11.5, bold=True)
    s.add(f'<circle cx="{X["delivered"]}" cy="{MAIN}" r="11" fill="#FFFFFF" stroke="{C["order"]}" '
          f'stroke-width="3"/><circle cx="{X["delivered"]}" cy="{MAIN}" r="5" fill="{C["order"]}"/>')
    s.pill(X["delivered"], MAIN + 34, "DELIVERED", C["order"], size=11.5, bold=True)
    # etiquetas de las transiciones de la línea principal
    s.pill((X["pending"] + X["paid"]) / 2, MAIN + 22, "cobro OK", C["order"], size=10.5)
    s.pill((X["paid"] + X["shipped"]) / 2 + 40, MAIN + 22, "backoffice", C["order"], size=10.5)
    s.pill((X["shipped"] + X["delivered"]) / 2, MAIN + 22, "backoffice", C["order"], size=10.5)

    # terminales
    for x, title, sub in ((fx1, "PAYMENT_FAILED", "cobro KO"), (fx2, "EXPIRED", "TTL ~15 min")):
        s.node(x, ty + 12, 158, 44, "fail", [(title, "title"), (sub, "sub")])
    s.node(cx, ty + 12, 176, 44, "future", [("CANCELLED", "title"), ("refund · sin caso de uso", "sub")],
           dashed=True)

    s.text(40, H - 54, "CREATED es efímero: existe solo dentro de la transacción del checkout.", 11, MUTED)
    s.legend([("line", "order", "camino feliz"), ("line", "user", "atajo digital"),
              ("line", "fail", "termina sin cobro"), ("dashed", "future", "estado sin caso de uso")])
    s.save("architecture-pedido.svg")


topologia()
objetivo()
pedido()
