"""Genera docs/assets/observabilidad.svg (diagrama de docs/observability.md).

Uso:  python3 scripts/gen-observabilidad-svg.py docs/assets/observabilidad.svg
El SVG es un artefacto generado: si cambia la instrumentación, edita este script y regenera.

Pinta el flujo de una compra (banco → order-ms → outbox → Kafka → consumidores) con las
dos trazas que separa el outbox y el Span Link que las une; todos exportan OTLP a otel-lgtm.
"""
import sys
from xml.sax.saxutils import escape

OUT = sys.argv[1]
W, H = 1400, 900

C = {"gw": "#6B7280", "user": "#7C5CD6", "order": "#E8603C", "notif": "#0F9D8F",
     "billing": "#C98A1B", "kafka": "#9CA3AF", "obs": "#2F6FD6", "ext": "#374151",
     "tempo": "#2F6FD6", "prom": "#E8603C", "loki": "#0F9D8F", "graf": "#C98A1B"}
TINT = {"gw": "#F3F4F6", "user": "#F1EDFC", "order": "#FDEDE8", "notif": "#E3F5F3",
        "billing": "#FBF3E2", "obs": "#EEF3FC", "ext": "#FFFFFF", "tempo": "#E8F0FC",
        "prom": "#FDEDE8", "loki": "#E3F5F3", "graf": "#FBF3E2", "kafka": "#F3F4F6"}
INK, MUTED, OTLP = "#1F2937", "#4B5563", "#94A3B8"

out = []
add = out.append


def text(x, y, s, size=12, color=INK, anchor="middle", bold=False, italic=False):
    st = (' font-weight="600"' if bold else "") + (' font-style="italic"' if italic else "")
    add(f'<text x="{x}" y="{y}" font-size="{size}" text-anchor="{anchor}" fill="{color}"{st}>{escape(s)}</text>')


def box(x, y, w, h, key, title=None, lines=(), dashed=False, rx=10, sw=2, title_size=14):
    dash = ' stroke-dasharray="7 5"' if dashed else ""
    add(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{rx}" fill="{TINT[key]}" '
        f'stroke="{C[key]}" stroke-width="{sw}"{dash}/>')
    cx = x + w / 2
    n = len(lines) + (1 if title else 0)
    ty = y + h / 2 - (n - 1) * 8.5 + 4
    if title:
        text(cx, ty, title, size=title_size, bold=True)
        ty += 19
    for ln in lines:
        text(cx, ty, ln, size=11.5, color=MUTED)
        ty += 16


def cyl(x, y, w, h, key, title, sub):
    e = 9
    add(f'<path d="M{x},{y+e} v{h-2*e} a{w/2},{e} 0 0 0 {w},0 v{-(h-2*e)}" fill="{TINT[key]}" stroke="{C[key]}" stroke-width="2"/>')
    add(f'<ellipse cx="{x+w/2}" cy="{y+e}" rx="{w/2}" ry="{e}" fill="{TINT[key]}" stroke="{C[key]}" stroke-width="2"/>')
    text(x + w / 2, y + h / 2 + 4, title, size=12.5, bold=True)
    text(x + w / 2, y + h / 2 + 21, sub, size=11.5, color=MUTED)


def line(d, color, width=2.2, dashed=False, arrow=True, dash="7 5"):
    da = f' stroke-dasharray="{dash}"' if dashed else ""
    mk = f' marker-end="url(#m-{color[1:]})"' if arrow else ""
    add(f'<path d="{d}" fill="none" stroke="{color}" stroke-width="{width}" '
        f'stroke-linecap="round" stroke-linejoin="round"{da}{mk}/>')


def label(x, y, lines, color=MUTED, anchor="middle", size=11.5, bg=True, bold_first=False):
    if bg:
        wmax = max(len(s) for s in lines) * size * 0.56 + 12
        hh = len(lines) * (size + 4) + 6
        bx = x - wmax / 2 if anchor == "middle" else (x - 6 if anchor == "start" else x - wmax + 6)
        add(f'<rect x="{bx:.1f}" y="{y - size - 3}" width="{wmax:.1f}" height="{hh}" rx="4" fill="#FFFFFF" opacity="0.92"/>')
    for i, s in enumerate(lines):
        text(x, y + i * (size + 4), s, size=size, color=color, anchor=anchor, bold=(bold_first and i == 0))


markers = set(C.values()) | {OTLP, INK, MUTED}
add(f'<svg viewBox="0 0 {W} {H}" xmlns="http://www.w3.org/2000/svg" '
    f'font-family="-apple-system, BlinkMacSystemFont, \'Segoe UI\', Helvetica, Arial, sans-serif">')
add('<title>Observabilidad en arqui: trazas, métricas y logs con OpenTelemetry y LGTM</title>')
add('<defs>')
for col in sorted(markers):
    add(f'<marker id="m-{col[1:]}" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" '
        f'orient="auto-start-reverse"><path d="M0,0 L10,5 L0,10 z" fill="{col}"/></marker>')
add('</defs>')
add(f'<rect width="{W}" height="{H}" fill="#FFFFFF"/>')

# ── Título ──────────────────────────────────────────────────────────────
text(40, 42, "Observabilidad en arqui — OpenTelemetry (SDK nativo vía Micrometer) + LGTM", size=21, anchor="start", bold=True)
text(40, 66, "Flujo de una compra: las 3 señales, correlacionadas por traceId. El outbox separa la traza en dos (A y B), unidas por un Span Link.",
     size=13, color=MUTED, anchor="start")

# ── Entrada: cliente, banco, gateway ────────────────────────────────────
box(40, 105, 150, 56, "ext", "Navegador", ["arqui-web"])
box(40, 190, 150, 56, "ext", "Banco (mock)", ["callback asíncrono"])
box(345, 95, 405, 160, "gw", "arqui-gateway (Spring Cloud Gateway)",
    ["Inicia o continúa la traza (W3C traceparent)",
     "Devuelve X-Trace-Id en cada respuesta",
     "Baggage al MDC de los logs:",
     "x-user-id ← sub del JWT validado",
     "x-external-request-id ← lo envía el cliente"])
line("M190,124 H341", C["ext"])
line("M345,146 H194", C["ext"])
label(267, 116, ["HTTP + JWT"], size=10.5)
label(267, 166, ["respuesta + X-Trace-Id"], size=10.5, color=INK)
label(126, 264, ["POST :8084/api/payments/bank-callback", "directo a order-ms, sin gateway (HMAC)"], anchor="start", size=10.5)

# ── order-ms ────────────────────────────────────────────────────────────
OX, OY, OW, OH = 40, 300, 710, 300
add(f'<rect x="{OX}" y="{OY}" width="{OW}" height="{OH}" rx="12" fill="{TINT["order"]}" stroke="{C["order"]}" stroke-width="2.5"/>')
text(OX + 95, OY + 26, "arqui-order-ms", size=15, anchor="start", bold=True)
text(395, OY + 36, "frontera ArchUnit", size=11, color=C["order"], italic=True)
box(70, 345, 270, 78, "ext", "Módulo Pagos", ["callback del banco → pedido PAID", "aquí empieza la traza A"], rx=8)
box(450, 345, 270, 78, "ext", "Módulo Pedidos", ["carrito · checkout · backoffice"], rx=8)
line("M395,343 V430", C["order"], width=1.6, dashed=True, arrow=False)
# tabla outbox y relay
box(70, 470, 270, 98, "ext", "Tabla outbox", ["evento OrderPaid + columna traceparent", "mismo commit que el pedido PAID"], rx=8)
box(450, 470, 270, 98, "ext", "OutboxRelay (@Scheduled)", ["lee la tabla y publica", "span «outbox publish OrderPaid»"], rx=8)
line("M205,423 V466", C["order"])
label(212, 450, ["traza A"], anchor="start", size=11, color=C["order"], bold_first=True)
line("M340,519 H446", C["order"])
label(393, 511, ["lee"], size=10.5)
# span link
line("M640,470 V446 H330 V427", INK, width=2, dashed=True, dash="3 4")
label(545, 441, ["Span Link (traza B → traza A)"], size=11, color=INK, bold_first=True)
# banco → módulo Pagos (encima del recuadro de order-ms)
line("M115,246 V341", C["ext"])
# gateway → order-ms
line("M585,255 V341", C["gw"])
label(594, 274, ["HTTP: traceparent + baggage", "(trazas de las peticiones del usuario)"], anchor="start", size=10.5)

# ── Kafka ───────────────────────────────────────────────────────────────
KY = 650
add(f'<rect x="40" y="{KY - 15}" width="860" height="30" rx="15" fill="{TINT["kafka"]}" stroke="{C["kafka"]}" stroke-width="2"/>')
text(470, KY + 5, "Kafka · topic arqui.order.events · traceparent viaja en las cabeceras del mensaje", size=12.5, bold=True)
line(f"M585,568 V{KY - 19}", C["order"])
label(594, 617, ["send · traza B (template.observation-enabled)"], anchor="start", size=10.5)

# ── Consumidores y user-ms ──────────────────────────────────────────────
box(60, 715, 210, 78, "notif", "arqui-notification-ms", ["email + push web SSE"])
box(350, 715, 210, 78, "user", "arqui-user-ms", ["GET /users/{id} (email)"])
box(640, 715, 210, 78, "billing", "arqui-billing-ms", ["factura F2026-N + PDF"])
line(f"M165,{KY + 15} V711", C["notif"])
line(f"M745,{KY + 15} V711", C["billing"])
label(455, 694, ["process · misma traza B (listener.observation-enabled)"], size=10.5)
line("M270,754 H346", C["notif"])
label(310, 738, ["HTTP"], size=10.5, bg=False)
label(310, 776, ["síncrono"], size=10.5, bg=False)

# ── Bus OTLP ────────────────────────────────────────────────────────────
BX = 960
line(f"M{BX},120 V812", OTLP, width=5, arrow=False)
line(f"M750,175 H{BX}", OTLP, width=2, arrow=False)
line(f"M750,450 H{BX}", OTLP, width=2, arrow=False)
for x in (240, 530, 820):
    line(f"M{x},793 V812", OTLP, width=2, arrow=False)
line(f"M240,812 H{BX}", OTLP, width=2, arrow=False)
line(f"M{BX},450 H1024", OTLP, width=3)
label(BX - 8, 112, ["OTLP HTTP :4318"], anchor="end", size=12, color=INK, bold_first=True)
label(BX - 8, 345, ["trazas · métricas · logs", "SDK nativo, sin agente Java", "appender Logback → logs OTLP"], anchor="end", size=10.5)
text(455, 838, "Traza B: relay → Kafka → notification-ms + billing-ms → user-ms (cruza 4 servicios)", size=11.5, color=INK)

# ── Contenedor otel-lgtm ────────────────────────────────────────────────
GX, GY, GW, GH = 1030, 150, 340, 600
add(f'<rect x="{GX}" y="{GY}" width="{GW}" height="{GH}" rx="14" fill="#FAFBFD" stroke="{C["obs"]}" stroke-width="2.5" stroke-dasharray="9 6"/>')
text(GX + GW / 2, GY + 30, "grafana/otel-lgtm:0.28.0", size=15, bold=True)
text(GX + GW / 2, GY + 50, "un solo contenedor · solo local · sin volumen", size=11.5, color=MUTED)
box(GX + 40, GY + 80, GW - 80, 76, "obs", "OTel Collector", ["recibe OTLP en :4317 / :4318", "config de la imagen (no propia)"])
cw = 90
xs = [GX + 22, GX + 22 + cw + 18, GX + 22 + 2 * (cw + 18)]
cyl(xs[0], GY + 230, cw, 96, "tempo", "Tempo", "trazas")
cyl(xs[1], GY + 230, cw, 96, "prom", "Prometheus", "métricas")
cyl(xs[2], GY + 230, cw, 96, "loki", "Loki", "logs")
for x in xs:
    line(f"M{GX + GW/2},{GY + 156} V{GY + 190} H{x + cw/2} V{GY + 226}", C["obs"], width=1.8)
box(GX + 25, GY + 400, GW - 50, 120, "graf", "Grafana :3000",
    ["busca la traza por X-Trace-Id", "«Logs for this span» → Loki", "por trace_id (MDC en cada log)", "salta de la traza B a la A por el link"])
for x in xs:
    line(f"M{x + cw/2},{GY + 330} V{GY + 365} H{GX + GW/2} V{GY + 396}", C["graf"], width=1.8)
text(GX + GW / 2, GY + 560, "En producción: backend separado (Tempo, Mimir,", size=11, color=MUTED, italic=True)
text(GX + GW / 2, GY + 576, "Loki…) sin tocar los servicios — solo hablan OTLP", size=11, color=MUTED, italic=True)

# ── Leyenda ─────────────────────────────────────────────────────────────
LY = 872
line(f"M40,{LY} H80", C["order"], arrow=True)
text(88, LY + 4, "llamada o mensaje (color del servicio que lo emite)", size=11.5, color=MUTED, anchor="start")
line(f"M420,{LY} H460", INK, width=2, dashed=True, dash="3 4")
text(468, LY + 4, "Span Link: enlace, no padre", size=11.5, color=MUTED, anchor="start")
line(f"M660,{LY} H700", OTLP, width=4, arrow=False)
text(708, LY + 4, "exportación OTLP", size=11.5, color=MUTED, anchor="start")
text(840, LY + 4, "OrderExpired (scheduler) no lleva link: nace sin traza de usuario.", size=11.5, color=MUTED, anchor="start")

add("</svg>")
open(OUT, "w").write("\n".join(out))
print("OK", OUT)
