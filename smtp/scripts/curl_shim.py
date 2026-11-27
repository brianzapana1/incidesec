"""Sustituto MINIMO de curl para validar-f8-real.sh cuando curl no esta instalado (solo biblioteca estandar de Python 3).
Solo implementa lo que el guion usa:  curl --version  y  curl -sS --max-time N --proto X --max-redirs 0 -o ARCHIVO -w '%{http_code}' -H @ARCHIVO|-H 'Cab: valor' URL
No sigue redirecciones, verifica TLS (https) y NUNCA imprime las cabeceras (la clave de API viaja en un archivo). Cualquier otra opcion se rechaza.
Uso en Ubuntu (fuera del repositorio, sin instalar nada):  ver docs/estado/PUNTO_CONTROL_F8_WAZUH_2026-11-26.md §14."""
import ssl
import sys
import urllib.error
import urllib.parse
import urllib.request


class _SinRedireccion(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):  # --max-redirs 0: la respuesta 3xx se devuelve tal cual
        return None


def main(argv):
    if argv == ["--version"]:
        print("curl-shim 1.0 (python3 urllib; solo lo que usa validar-f8-real.sh)")
        return 0
    espera, salida, formato, url, cabeceras, permitidos = 20.0, None, "", None, {}, {"http", "https"}
    i = 0
    while i < len(argv):
        a = argv[i]
        if a in ("-s", "-S", "-sS", "-Ss"):
            pass
        elif a in ("--max-time", "--proto", "--max-redirs", "-o", "-w", "-H"):
            i += 1
            if i >= len(argv):
                print("curl-shim: falta el valor de " + a, file=sys.stderr)
                return 2
            v = argv[i]
            if a == "--max-time":
                espera = float(v)
            elif a == "--proto":
                permitidos = set(v[1:].split(",")) if v.startswith("=") else set()
                if not permitidos or not permitidos <= {"http", "https"}:
                    print("curl-shim: --proto no admitido", file=sys.stderr)
                    return 2
            elif a == "--max-redirs":
                if v != "0":
                    print("curl-shim: solo --max-redirs 0", file=sys.stderr)
                    return 2
            elif a == "-o":
                salida = v
            elif a == "-w":
                formato = v
            else:  # -H
                lineas = open(v[1:], encoding="utf-8").read().splitlines() if v.startswith("@") else [v]
                for linea in lineas:
                    if ":" in linea:
                        k, val = linea.split(":", 1)
                        cabeceras[k.strip()] = val.strip()
        elif a.startswith("-"):
            print("curl-shim: opcion no admitida: " + a, file=sys.stderr)
            return 2
        else:
            url = a
        i += 1
    partes = urllib.parse.urlsplit(url) if url else None
    if not partes or partes.scheme not in permitidos or not partes.hostname or partes.username or partes.password:
        print("curl-shim: URL no valida o protocolo no permitido por --proto", file=sys.stderr)
        return 3
    # HTTP en claro solo hacia el loopback (el tunel SSH ya cifra el tramo); cualquier otro destino debe ser HTTPS.
    if partes.scheme == "http" and partes.hostname not in ("127.0.0.1", "::1", "localhost"):
        print("curl-shim: HTTP solo se admite hacia el loopback; use https", file=sys.stderr)
        return 3
    # Sin proxies heredados del entorno (HTTP_PROXY, ALL_PROXY...), TLS verificado (contexto por defecto) y sin redirecciones.
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), urllib.request.HTTPSHandler(context=ssl.create_default_context()), _SinRedireccion)
    codigo, cuerpo, rc = 0, b"", 0
    try:
        with opener.open(urllib.request.Request(url, headers=cabeceras, method="GET"), timeout=espera) as r:
            codigo, cuerpo = r.status, r.read()
    except urllib.error.HTTPError as e:  # 4xx/5xx/3xx: hay respuesta
        codigo, cuerpo = e.code, e.read()
    except (urllib.error.URLError, OSError, ValueError) as e:
        print("curl-shim: sin conexion (" + e.__class__.__name__ + ")", file=sys.stderr)
        rc = 7
    if salida:
        with open(salida, "wb") as f:
            f.write(cuerpo)
    if formato:
        sys.stdout.write(formato.replace("%{http_code}", "%03d" % codigo))
    return rc


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
