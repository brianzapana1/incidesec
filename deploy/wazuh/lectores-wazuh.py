#!/usr/bin/env python3
"""IncideSec: crea las dos identidades de SOLO LECTURA que usa la integracion Wazuh (Indexer y API del Manager). Se ejecuta EN el Ubuntu con Wazuh.

Uso:   python3 deploy/wazuh/lectores-wazuh.py [diagnostico|crear] [--ca-indexer RUTA] [--ca-api RUTA] [--huella-indexer SHA256] [--huella-api SHA256]
       (por defecto: diagnostico, no escribe nada). No requiere root: las CA son certificados PUBLICOS; use copias legibles (p. ej. ~/wazuh-certs/) en lugar de
       abrir permisos de /etc/wazuh-indexer o /var/ossec. Orden de busqueda de cada CA: argumento > variable INCIDESEC_WAZUH_CA_INDEXER / INCIDESEC_WAZUH_CA_API >
       ~/wazuh-certs/{root-ca.pem,api-server.crt} > ruta original de Wazuh (solo si es legible). --huella-*: SHA-256 (hex, con o sin ":") que DEBE tener el
       certificado de ese archivo (el primero del PEM); si no coincide, el script se detiene antes de conectar.

Solo libreria estandar (urllib, ssl, getpass, json). Sin curl. Los secretos se piden sin eco, viajan en el cuerpo/cabecera de la peticion TLS (nunca en argumentos de proceso,
archivos ni logs). TLS SIEMPRE verificado contra la CA del propio Wazuh (rutas por defecto abajo). No sobrescribe usuarios ni roles existentes: si existen, se detiene y lo dice.
Privilegios minimos, derivados de las operaciones REALES que permite el backend (OperacionesWazuh.java):
  Indexer: GET / (identidad de la instalacion -> cluster:monitor/main) y POST wazuh-alerts-*/_search (-> indices:data/read, solo ese patron). Sin escritura, borrado ni administracion.
  Manager: POST /security/user/authenticate, GET / (sin RBAC) y GET /agents (-> agent:read sobre agent:id:*). Sin reinicio, borrado, respuesta activa ni configuracion.
"""
import argparse
import base64
import getpass
import hashlib
import json
import os
import pathlib
import re
import ssl
import subprocess
import sys
import urllib.error
import urllib.request

INDEXER = "https://127.0.0.1:9200"
MANAGER = "https://localhost:55000"
ORIGINAL_INDEXER = "/etc/wazuh-indexer/certs/root-ca.pem"
ORIGINAL_API = "/var/ossec/api/configuration/ssl/server.crt"   # autofirmado: se confia en el mismo certificado
CA_INDEXER = CA_MANAGER = None   # se resuelven en main()


class ErrorTls(Exception):
    pass
USUARIO = "incidesec_lector"
ROL_INDEXER = "incidesec_lectura"
ROL_MANAGER = "incidesec_agentes_lectura"
POLITICA_MANAGER = "incidesec_agentes_lectura_pol"


def resolver_ca(argumento, variable, copia, original, huella, nombre):
    """Ruta de la CA elegida, legible y (si se pidio) con la huella esperada. Diferencia 'no existe', 'sin permiso' y 'huella distinta'."""
    candidatas = [c for c in (argumento, os.environ.get(variable), str(pathlib.Path.home() / "wazuh-certs" / copia), original) if c]
    for ruta in candidatas:
        if not os.path.exists(ruta):
            continue
        if not os.access(ruta, os.R_OK):
            print(f"  [AVISO] {nombre}: {ruta} existe pero este usuario no puede leerlo (permisos de archivo); se prueba la siguiente ruta.")
            continue
        if huella:
            esperado = re.sub(r"[^0-9A-Fa-f]", "", huella).lower()
            try:
                pem = open(ruta, encoding="ascii").read()
                ini = pem.index("-----BEGIN CERTIFICATE-----")
                fin = pem.index("-----END CERTIFICATE-----") + len("-----END CERTIFICATE-----")
                real = hashlib.sha256(ssl.PEM_cert_to_DER_cert(pem[ini:fin])).hexdigest()
            except (OSError, ValueError) as e:
                sys.exit(f"{nombre}: no se pudo leer el certificado para comprobar la huella ({e}).")
            if real != esperado:
                sys.exit(f"{nombre}: la huella SHA-256 de {ruta} NO coincide con la esperada (real {real[:12]}...). Se aborta: no se confia en ese archivo.")
            print(f"  {nombre}: {ruta} (huella verificada)")
        else:
            print(f"  {nombre}: {ruta} (sin huella indicada: confie solo en copias que usted verifico)")
        return ruta
    sys.exit(f"{nombre}: no hay un certificado legible. Copie el publico a ~/wazuh-certs/ (sin tocar permisos de Wazuh) o pase --ca-indexer/--ca-api.")


def contexto(ca):
    c = ssl.create_default_context(cafile=ca)       # CERT_REQUIRED + comprobacion de nombre
    c.verify_flags &= ~ssl.VERIFY_X509_STRICT        # OpenSSL estricto rechaza certs autofirmados sin AKI; NO desactiva la verificacion
    return c


class Cliente:
    def __init__(self, base, ca):
        self.base, self.ctx = base, contexto(ca)

    def llamar(self, metodo, ruta, cuerpo=None, usuario=None, clave=None, token=None):
        h = {"Accept": "application/json"}
        if usuario is not None:
            h["Authorization"] = "Basic " + base64.b64encode(f"{usuario}:{clave}".encode()).decode()
        elif token:
            h["Authorization"] = "Bearer " + token
        datos = None
        if cuerpo is not None:
            datos = json.dumps(cuerpo).encode()
            h["Content-Type"] = "application/json"
        peticion = urllib.request.Request(self.base + ruta, data=datos, headers=h, method=metodo)
        try:
            with urllib.request.urlopen(peticion, context=self.ctx, timeout=20) as r:
                return r.status, _json(r.read())
        except urllib.error.HTTPError as e:
            return e.code, _json(e.read())
        except urllib.error.URLError as e:
            if isinstance(e.reason, ssl.SSLError):
                raise ErrorTls(str(e.reason)) from e
            raise


def _json(b):
    try:
        return json.loads(b.decode() or "null")
    except ValueError:
        return None


def pedir(texto):
    return getpass.getpass(texto)


def clave_nueva(texto, patron_ayuda, valida):
    for _ in range(3):
        a, b = pedir(texto), pedir("Repita la clave: ")
        if a != b:
            print("  No coinciden.")
        elif not valida(a):
            print("  No cumple: " + patron_ayuda)
        else:
            return a
    sys.exit("Abortado: clave no valida.")


def ok_indexer(c):
    return bool(re.fullmatch(r"(?=.*[A-Z])(?=.*[a-z])(?=.*\d)[A-Za-z0-9_.\-]{16,64}", c))


def ok_manager(c):
    return bool(re.fullmatch(r"(?=.*[A-Z])(?=.*[a-z])(?=.*\d)(?=.*[^A-Za-z0-9\"\\])[^\"\\\s]{8,64}", c))


def version_local():
    """Version por wazuh-control si el usuario puede ejecutarlo (suele requerir root); si no, None (se usa la de la API)."""
    try:
        s = subprocess.run(["/var/ossec/bin/wazuh-control", "info"], capture_output=True, text=True, timeout=15).stdout
        return re.search(r"WAZUH_VERSION=\"?([^\"\s]+)", s).group(1)
    except (OSError, AttributeError, subprocess.SubprocessError):
        return None


def paso(txt, bien):
    print(("  [OK]   " if bien else "  [FALLO] ") + txt)
    return bien


def indexer(modo):
    print("\n== Indexer", INDEXER)
    ix = Cliente(INDEXER, CA_INDEXER)
    admin = input("Usuario administrador del Indexer (solo para crear; no se guarda) [admin]: ").strip() or "admin"
    ca = pedir("Clave de ese administrador: ")
    st, info = ix.llamar("GET", "/", usuario=admin, clave=ca)
    if st in (401, 403):
        print(f"  [FALLO] ERROR DE AUTENTICACION/AUTORIZACION del administrador del Indexer (HTTP {st}); el TLS fue correcto.")
        return False
    if not paso(f"TLS verificado y administrador aceptado (HTTP {st}, version del Indexer {(info or {}).get('version', {}).get('number')})", st == 200):
        return False
    api = "/_plugins/_security/api"
    s_rol, _ = ix.llamar("GET", f"{api}/roles/{ROL_INDEXER}", usuario=admin, clave=ca)
    s_usr, _ = ix.llamar("GET", f"{api}/internalusers/{USUARIO}", usuario=admin, clave=ca)
    print(f"  Rol {ROL_INDEXER}: {'YA EXISTE' if s_rol == 200 else 'no existe'} | usuario {USUARIO}: {'YA EXISTE' if s_usr == 200 else 'no existe'}")
    if s_rol == 200 or s_usr == 200:
        print("  No se sobrescribe nada existente. Elimine/renombre manualmente o use otro nombre si quiere recrearlos.")
        return False
    if modo != "crear":
        print("  Diagnostico: se crearian el rol y el usuario de solo lectura (modo 'crear').")
        return True
    nueva = clave_nueva(f"Clave NUEVA para {USUARIO} en el Indexer (16-64, mayus/minus/digito, _ . -): ", "16-64 de [A-Za-z0-9_.-] con mayuscula, minuscula y digito", ok_indexer)
    rol = {"cluster_permissions": ["cluster:monitor/main"],
           "index_permissions": [{"index_patterns": ["wazuh-alerts-*"], "allowed_actions": ["read"]}]}
    s1, _ = ix.llamar("PUT", f"{api}/roles/{ROL_INDEXER}", rol, usuario=admin, clave=ca)
    s2, _ = ix.llamar("PUT", f"{api}/internalusers/{USUARIO}", {"password": nueva, "description": "IncideSec solo lectura"}, usuario=admin, clave=ca)
    s3, _ = ix.llamar("PUT", f"{api}/rolesmapping/{ROL_INDEXER}", {"users": [USUARIO]}, usuario=admin, clave=ca)
    if not paso(f"Rol/usuario/mapeo creados (HTTP {s1}/{s2}/{s3})", s1 in (200, 201) and s2 in (200, 201) and s3 in (200, 201)):
        return False
    s, i = ix.llamar("GET", "/", usuario=USUARIO, clave=nueva)
    r = paso(f"GET / con la identidad nueva (HTTP {s})", s == 200)
    s, b = ix.llamar("POST", "/wazuh-alerts-*/_search", {"size": 0, "query": {"match_all": {}}}, usuario=USUARIO, clave=nueva)
    total = ((b or {}).get("hits", {}).get("total", {}) or {}).get("value")
    r &= paso(f"_search wazuh-alerts-* con la identidad nueva (HTTP {s}, alertas indexadas: {total})", s == 200)
    s, _ = ix.llamar("GET", "/_cluster/health", usuario=USUARIO, clave=nueva)
    r &= paso(f"Comprobacion negativa: /_cluster/health DENEGADO (HTTP {s}, se espera 403)", s == 403)
    s, _ = ix.llamar("GET", "/_cat/indices", usuario=USUARIO, clave=nueva)
    r &= paso(f"Comprobacion negativa: /_cat/indices DENEGADO (HTTP {s}, se espera 403)", s == 403)
    return r


def manager(modo):
    print("\n== Manager API", MANAGER)
    mg = Cliente(MANAGER, CA_MANAGER)
    admin = input("Usuario administrador de la API (solo para crear; no se guarda) [wazuh]: ").strip() or "wazuh"
    ca = pedir("Clave de ese usuario: ")
    st, t = mg.llamar("POST", "/security/user/authenticate", usuario=admin, clave=ca)
    tok = ((t or {}).get("data") or {}).get("token")
    if st in (401, 403):
        print(f"  [FALLO] ERROR DE AUTENTICACION/AUTORIZACION del administrador de la API (HTTP {st}); el TLS fue correcto.")
        return False
    if not paso(f"TLS verificado y administrador aceptado (HTTP {st})", st == 200 and bool(tok)):
        return False
    st, info = mg.llamar("GET", "/", token=tok)
    print(f"  Version reportada por la API: {((info or {}).get('data') or {}).get('api_version')} | wazuh-control: {version_local() or 'sin acceso (no es necesario)'}")
    st_u, u = mg.llamar("GET", f"/security/users?search={USUARIO}", token=tok)
    st_r, r = mg.llamar("GET", f"/security/roles?search={ROL_MANAGER}", token=tok)
    st_p, p = mg.llamar("GET", f"/security/policies?search={POLITICA_MANAGER}", token=tok)
    ex_u = any(x.get("username") == USUARIO for x in ((u or {}).get("data") or {}).get("affected_items", []))
    ex_r = any(x.get("name") == ROL_MANAGER for x in ((r or {}).get("data") or {}).get("affected_items", []))
    ex_p = any(x.get("name") == POLITICA_MANAGER for x in ((p or {}).get("data") or {}).get("affected_items", []))
    print(f"  Usuario {USUARIO}: {'YA EXISTE' if ex_u else 'no existe'} | rol {ROL_MANAGER}: {'YA EXISTE' if ex_r else 'no existe'} | politica: {'YA EXISTE' if ex_p else 'no existe'}")
    if ex_u or ex_r or ex_p:
        print("  No se sobrescribe nada existente.")
        return False
    if modo != "crear":
        print("  Diagnostico: se crearian politica (agent:read sobre agent:id:*), rol y usuario de solo lectura (modo 'crear').")
        return True
    nueva = clave_nueva(f"Clave NUEVA para {USUARIO} en la API (8-64, mayus/minus/digito/simbolo; sin comillas ni barra invertida): ", "8-64, mayuscula, minuscula, digito y simbolo; sin \" ni \\", ok_manager)
    s1, pol = mg.llamar("POST", "/security/policies", {"name": POLITICA_MANAGER, "policy": {"actions": ["agent:read"], "resources": ["agent:id:*"], "effect": "allow"}}, token=tok)
    s2, rol = mg.llamar("POST", "/security/roles", {"name": ROL_MANAGER}, token=tok)
    s3, usr = mg.llamar("POST", "/security/users", {"username": USUARIO, "password": nueva}, token=tok)
    def uid(x):
        it = ((x or {}).get("data") or {}).get("affected_items") or [{}]
        return it[0].get("id")
    ids = (uid(pol), uid(rol), uid(usr))
    if not paso(f"Politica/rol/usuario creados (HTTP {s1}/{s2}/{s3})", all(ids)):
        return False
    s4, _ = mg.llamar("POST", f"/security/roles/{ids[1]}/policies?policy_ids={ids[0]}", token=tok)
    s5, _ = mg.llamar("POST", f"/security/users/{ids[2]}/roles?role_ids={ids[1]}", token=tok)
    ok = paso(f"Politica asignada al rol y rol al usuario (HTTP {s4}/{s5})", s4 == 200 and s5 == 200)
    s, t2 = mg.llamar("POST", "/security/user/authenticate", usuario=USUARIO, clave=nueva)
    tk = ((t2 or {}).get("data") or {}).get("token")
    ok &= paso(f"Autenticacion con la identidad nueva (HTTP {s})", s == 200 and bool(tk))
    if tk:
        s, a = mg.llamar("GET", "/agents?select=id,name,os.name,os.version,status&limit=500", token=tk)
        n = [x.get("id") for x in ((a or {}).get("data") or {}).get("affected_items", [])]
        ok &= paso(f"GET /agents con la identidad nueva (HTTP {s}, agentes visibles: {n})", s == 200)
        s, u = mg.llamar("GET", "/security/users", token=tk)
        # con RBAC un listado sin permiso puede ser 403 o 200 con CERO elementos accesibles: ambos significan que no ve usuarios
        vistos = len((((u or {}).get("data") or {}).get("affected_items")) or [])
        ok &= paso(f"Comprobacion negativa: /security/users sin acceso (HTTP {s}, usuarios visibles: {vistos}; se espera 403 o 200 con 0)", s == 403 or (s == 200 and vistos == 0))
        s, _ = mg.llamar("GET", "/manager/configuration", token=tk)
        ok &= paso(f"Comprobacion negativa: /manager/configuration DENEGADO (HTTP {s}, se espera 403)", s == 403)
    return ok


def main():
    global CA_INDEXER, CA_MANAGER
    ap = argparse.ArgumentParser(description="Identidades de solo lectura de IncideSec para Wazuh.")
    ap.add_argument("modo", nargs="?", default="diagnostico", choices=("diagnostico", "crear"))
    for o in ("--ca-indexer", "--ca-api", "--huella-indexer", "--huella-api"):
        ap.add_argument(o)
    a = ap.parse_args()
    modo = a.modo
    print(f"IncideSec - identidades de lectura Wazuh (modo {modo}).")
    CA_INDEXER = resolver_ca(a.ca_indexer, "INCIDESEC_WAZUH_CA_INDEXER", "root-ca.pem", ORIGINAL_INDEXER, a.huella_indexer, "CA del Indexer")
    CA_MANAGER = resolver_ca(a.ca_api, "INCIDESEC_WAZUH_CA_API", "api-server.crt", ORIGINAL_API, a.huella_api, "Certificado de la API")
    try:
        ok_i = indexer(modo)
        ok_m = manager(modo)
    except ErrorTls as e:
        sys.exit(f"ERROR TLS (el certificado no valida; NO se desactiva la verificacion): {e}")
    except PermissionError as e:
        sys.exit(f"ERROR DE PERMISOS DE ARCHIVO: {e}")
    except (urllib.error.URLError, OSError) as e:
        sys.exit(f"ERROR DE RED (conexion/tunel/servicio; no es TLS ni credenciales): {e}")
    print("\nResultado: Indexer " + ("OK" if ok_i else "PENDIENTE/FALLO") + " | Manager " + ("OK" if ok_m else "PENDIENTE/FALLO"))
    if modo == "crear" and ok_i and ok_m:
        print("Siguiente paso: en IncideSec > Conexiones cree la fuente Wazuh con estas dos identidades (las claves se escriben alli; este script no las guarda).")


if __name__ == "__main__":
    main()
