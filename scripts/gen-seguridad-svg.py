"""Genera docs/assets/seguridad.svg (diagrama de docs/security-oauth2.md).

Uso:  python3 scripts/gen-seguridad-svg.py docs/assets/seguridad.svg
El SVG es un artefacto generado: si cambia la seguridad, edita este script y regenera.

Fuentes (verificado 2026-12-05): SecurityConfig del gateway y de cada micro,
JwtTokenAdapter/JwksController/RsaKeyProvider de user-ms, arqui-security-starter,
RestUserDirectory (notification-ms) y MockBankPaymentGateway/PaymentsController (order-ms).
"""
import sys
from xml.sax.saxutils import escape

OUT = sys.argv[1]
W, H = 1400, 960

C = {"gw": "#6B7280", "user": "#7C5CD6", "product": "#2F6FD6", "order": "#E8603C",
     "notif": "#0F9D8F", "billing": "#C98A1B", "ext": "#374151", "note": "#9CA3AF"}
TINT = {"gw": "#F3F4F6", "user": "#F1EDFC", "product": "#E8F0FC", "order": "#FDEDE8",
        "notif": "#E3F5F3", "billing": "#FBF3E2", "ext": "#FFFFFF", "note": "#FAFAF9"}
INK, MUTED = "#1F2937", "#4B5563"

out = []
add = out.append


def text(x, y, s, size=12, color=INK, anchor="middle", bold=False, italic=False):
    st = (' font-weight="600"' if bold else "") + (' font-style="italic"' if italic else "")
    add(f'<text x="{x}" y="{y}" font-size="{size}" text-anchor="{anchor}" fill="{color}"{st}>{escape(s)}</text>')


def rect(x, y, w, h, key, dashed=False, rx=10, sw=2):
    dash = ' stroke-dasharray="7 5"' if dashed else ""
    add(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{rx}" fill="{TINT[key]}" '
        f'stroke="{C[key]}" stroke-width="{sw}"{dash}/>')


def box(x, y, w, h, key, title=None, lines=(), dashed=False, title_size=14, size=11.5):
    rect(x, y, w, h, key, dashed)
    cx = x + w / 2
    n = len(lines) + (1 if title else 0)
    ty = y + h / 2 - (n - 1) * 8.5 + 4
    if title:
        text(cx, ty, title, size=title_size, bold=True)
        ty += 19
    for ln in lines:
        text(cx, ty, ln, size=size, color=MUTED)
        ty += 16


def line(d, color, width=2.2, dashed=False, arrow=True, dash="7 5"):
    da = f' stroke-dasharray="{dash}"' if dashed else ""
    mk = f' marker-end="url(#m-{color[1:]})"' if arrow else ""
    add(f'<path d="{d}" fill="none" stroke="{color}" stroke-width="{width}" '
        f'stroke-linecap="round" stroke-linejoin="round"{da}{mk}/>')


def label(x, y, lines, color=MUTED, anchor="middle", size=11, bg=True, bold_first=False):
    if bg:
        wmax = max(len(s) for s in lines) * size * 0.56 + 12
        hh = len(lines) * (size + 4) + 6
        bx = x - wmax / 2 if anchor == "middle" else (x - 6 if anchor == "start" else x - wmax + 6)
        add(f'<rect x="{bx:.1f}" y="{y - size - 3}" width="{wmax:.1f}" height="{hh}" rx="4" fill="#FFFFFF" opacity="0.94"/>')
    for i, s in enumerate(lines):
        text(x, y + i * (size + 4), s, size=size, color=color, anchor=anchor, bold=(bold_first and i == 0))


def micro(x, y, w, h, key, title, lines):
    rect(x, y, w, h, key)
    text(x + w / 2, y + 28, title, size=14.5, bold=True)
    for i, ln in enumerate(lines):
        text(x + w / 2, y + 52 + i * 17, ln, size=11, color=MUTED)
    # Pastilla del starter: misma pieza en los 4 micros.
    add(f'<rect x="{x + 14}" y="{y + h - 40}" width="{w - 28}" height="28" rx="14" fill="#FFFFFF" '
        f'stroke="{C[key]}" stroke-width="1.5"/>')
    text(x + w / 2, y + h - 21.5, "arqui-security-starter · identidad = sub", size=11, color=C[key], bold=True)


markers = set(C.values()) | {INK, MUTED}
add(f'<svg viewBox="0 0 {W} {H}" xmlns="http://www.w3.org/2000/svg" '
    f'font-family="-apple-system, BlinkMacSystemFont, \'Segoe UI\', Helvetica, Arial, sans-serif">')
add('<title>Seguridad en arqui: JWT RS256 emitido por user-ms, validado en el gateway y en cada micro contra el JWKS, y callback del banco firmado con HMAC-SHA256</title>')
add('<defs>')
for col in sorted(markers):
    add(f'<marker id="m-{col[1:]}" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" '
        f'orient="auto-start-reverse"><path d="M0,0 L10,5 L0,10 z" fill="{col}"/></marker>')
add('</defs>')
add(f'<rect width="{W}" height="{H}" fill="#FFFFFF"/>')

# ── Título ──────────────────────────────────────────────────────────────
text(40, 42, "Seguridad en arqui — JWT RS256 + JWKS + HMAC-SHA256", size=21, anchor="start", bold=True)
text(40, 66, "Defensa en profundidad: el gateway valida en el edge y cada micro vuelve a validar el mismo token. "
             "La identidad sale siempre del claim sub.", size=13, color=MUTED, anchor="start")

# ── Fila 1: navegador, gateway, user-ms ────────────────────────────────
box(40, 110, 180, 150, "ext", "Navegador",
    ["arqui-web (React)", "guarda access + refresh", "SSE con fetchEventSource", "(EventSource no manda", "cabeceras)"])

GX, GY, GW, GH = 360, 100, 470, 215
box(GX, GY, GW, GH, "gw", "arqui-gateway (Spring Cloud Gateway)", [
    "Valida firma RS256 + exp contra el JWKS de user-ms",
    "Roles del claim roles (ya traen el prefijo ROLE_)",
    "Públicas: POST /api/auth/** · GET /api/products/published/**",
    "POST /api/payments/bank-callback · /actuator/**",
    "Añade x-user-id = sub: solo traza, nunca identidad",
    "CORS solo aquí: los micros lo desactivan",
])

UX, UY, UW, UH = 940, 100, 420, 235
box(UX, UY, UW, UH, "user", "arqui-user-ms (Boot 3.5) · único emisor", [
    "Firma RS256 con su clave privada (kid en el token)",
    "POST /auth/login → access 15 min + refresh 1 día",
    "POST /auth/refresh · POST /auth/register",
    "GET /.well-known/jwks.json: clave pública, sin auth",
    "Sus endpoints los valida con su clave local",
    "(JwtAuthenticationFilter, sin el starter)",
])

# Navegador ↔ gateway
line("M220,140 H354", C["ext"])
label(287, 131, ["login sin token"])
line(f"M356,185 H226", C["gw"])
label(290, 205, ["access + refresh"])
line("M220,240 H354", C["ext"])
label(287, 231, ["Bearer <access>"])
label(287, 262, ["en cada petición"], bg=False)

# Gateway → user-ms (enrutado) y JWKS
line(f"M{GX + GW},150 H{UX - 6}", C["gw"])
label(885, 172, ["/api/auth/**", "/api/users/**", "/api/roles/**"])
line(f"M{GX + GW},290 H{UX - 6}", C["user"], width=1.8, dashed=True, dash="3 4")
label(885, 280, ["JWKS (caché)"], color=C["user"])

# ── Fila 2: micros con el starter ──────────────────────────────────────
MY, MW, MH = 480, 280, 170
xs = [40, 346, 652, 958]
micro(xs[0], MY, MW, MH, "product", "arqui-product-ms", [
    "/api/products/** → ROLE_ADMIN (CMS)",
    "GET /published/** público también aquí",
    "actorId de auditoría = sub",
])
micro(xs[1], MY, MW, MH, "order", "arqui-order-ms", [
    "cart, orders → ROLE_USER",
    "admin, stock, cupones → ROLE_ADMIN",
    "bank-callback: sin JWT, exige HMAC",
])
micro(xs[2], MY, MW, MH, "billing", "arqui-billing-ms", [
    "GET /api/invoices (listado) → ROLE_ADMIN",
    "factura ajena → 404, no 403",
    "(no revela que existe)",
])
micro(xs[3], MY, MW, MH, "notif", "arqui-notification-ms", [
    "endpoints admin → @PreAuthorize ADMIN",
    "stream SSE con Bearer, como todo",
    "llama a user-ms con cuenta de servicio",
])

# Gateway → micros: el Bearer se reenvía tal cual
DY = 385
line(f"M{GX + GW / 2},{GY + GH} V{DY}", C["gw"], arrow=False)
line(f"M{xs[0] + MW / 2},{DY} H{xs[3] + MW / 2}", C["gw"], arrow=False)
for x in xs:
    line(f"M{x + MW / 2},{DY} V{MY - 6}", C["gw"])
label(GX + GW / 2 + 12, 352, ["Bearer reenviado tal cual + x-user-id"], anchor="start")

# JWKS: cada micro lo descarga DIRECTO de user-ms (:8081), no del gateway
JY, JX = 445, 1300
for x in xs:
    line(f"M{x + MW - 40},{MY} V{JY}", C["user"], width=1.8, dashed=True, dash="3 4", arrow=False)
line(f"M{xs[0] + MW - 40},{JY} H{JX} V{UY + UH + 6}", C["user"], width=1.8, dashed=True, dash="3 4")
label(JX - 12, 412, ["JWKS directo a :8081,", "no vía gateway (caché)"], color=C["user"], anchor="end")

# notification-ms → user-ms: servicio a servicio
SX = 1010
line(f"M{SX},{MY} V{UY + UH + 6}", C["notif"])
label(SX + 10, 354, ["svc-notification:", "login + GET /users/{id}"], color=C["notif"], anchor="start")

# ── Fila 3: banco mock, por qué RS256, límites ─────────────────────────
BX, BY, BW, BH = 346, 760, 280, 120
box(BX, BY, BW, BH, "order", "Banco (mock)", [
    "MockBankPaymentGateway (ACL)",
    "vive DENTRO de order-ms",
    "simula un PSP: callback asíncrono",
], dashed=True)
line(f"M{BX + BW / 2},{BY} V{MY + MH + 6}", C["order"])
label(BX + BW / 2 + 14, 700, [
    "POST :8084/api/payments/bank-callback, directo (sin gateway)",
    "X-Signature = HMAC-SHA256(body crudo, secreto) en hex",
    "se verifica ANTES de procesar · firma mala → 401",
], color=C["order"], anchor="start")

box(40, 760, 280, 120, "note", "¿Por qué RS256 y no HS256?", [
    "Los micros solo tienen la clave",
    "pública: validan, pero ninguno",
    "puede emitir un token.",
])

box(700, 760, 660, 120, "note", "Límites conocidos (decisiones, no olvidos)", [
    "Una sola clave en el JWKS: sin rotación · en dev se autogenera al arrancar",
    "Refresh sin estado: no hay revocación antes de que caduque",
    "Servicio a servicio con cuenta de usuario, no OAuth2 client-credentials (fase Keycloak)",
])

# ── Leyenda ─────────────────────────────────────────────────────────────
LY = 925
line(f"M40,{LY} H80", C["gw"])
text(88, LY + 4, "petición con JWT (color de quien la emite)", size=11.5, color=MUTED, anchor="start")
line(f"M380,{LY} H420", C["user"], width=1.8, dashed=True, dash="3 4")
text(428, LY + 4, "descarga del JWKS (clave pública)", size=11.5, color=MUTED, anchor="start")
line(f"M680,{LY} H720", C["order"])
text(728, LY + 4, "callback firmado con HMAC (sin JWT)", size=11.5, color=MUTED, anchor="start")

add("</svg>")
open(OUT, "w").write("\n".join(out))
print("OK", OUT)
