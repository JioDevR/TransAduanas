#!/usr/bin/env python3
"""Prueba de seguridad SEG-06: Control de Acceso (RBAC Vertical e IDOR/BOLA Horizontal).

Verifica que el backend de TransAduanas aplique correctamente la separación de
privilegios entre roles internos, portal B2B y recursos entre clientes distintos.
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from config import (  # noqa: E402
    BACKEND_URL,
    INTERNAL_USERS,
    PORTAL_USERS,
    SEED_PASSWORD,
    check_backend_alive,
    http_json,
    http_request,
    login_internal,
    login_portal,
    print_result,
    print_section,
    save_report,
)


def _extract_list(payload: Any) -> list[dict[str, Any]]:
    """Extrae una lista de objetos desde el wrapper ApiResponseDTO."""
    if isinstance(payload, dict):
        data = payload.get("data")
        if isinstance(data, list):
            return [item for item in data if isinstance(item, dict)]
        if isinstance(data, dict) and isinstance(data.get("content"), list):
            return [item for item in data["content"] if isinstance(item, dict)]
    elif isinstance(payload, list):
        return [item for item in payload if isinstance(item, dict)]
    return []


def _extract_id(item: dict[str, Any], keys: tuple[str, ...]) -> int | None:
    """Obtiene el primer identificador entero disponible según las claves dadas."""
    for key in keys:
        val = item.get(key)
        if isinstance(val, int):
            return val
    return None


def _record_result(
    results: list[dict[str, Any]],
    test_id: str,
    status: str,
    detail: str,
    extra: dict[str, Any] | None = None,
) -> None:
    """Imprime y registra un resultado en la lista del reporte."""
    print_result(test_id, status, detail)
    entry: dict[str, Any] = {
        "id": test_id,
        "estado": status,
        "detalle": detail,
    }
    if extra:
        entry.update(extra)
    results.append(entry)


def _build_summary(results: list[dict[str, Any]]) -> dict[str, int]:
    """Construye el conteo consolidado de estados."""
    summary = {"PASS": 0, "FAIL": 0, "WARN": 0, "SKIP": 0}
    for item in results:
        estado = item.get("estado", "WARN")
        summary[estado] = summary.get(estado, 0) + 1
    return summary


def run_checks(base_url: str = BACKEND_URL, password: str = SEED_PASSWORD) -> dict[str, Any]:
    """Ejecuta la batería de pruebas RBAC vertical e IDOR horizontal."""
    results: list[dict[str, Any]] = []
    base = base_url.rstrip("/")

    print_section("SEG-06: RBAC Vertical e IDOR / BOLA Horizontal")

    if not check_backend_alive(base):
        _record_result(
            results,
            "SEG06-CONN",
            "SKIP",
            f"Backend no disponible en {base}; pruebas omitidas.",
        )
        report = {
            "script": "seg06_rbac_y_idor.py",
            "target": base,
            "resumen": _build_summary(results),
            "resultados": results,
        }
        save_report("seg06_rbac_y_idor.json", report)
        return report

    # 1. Autenticación de actores internos y del portal B2B
    tokens: dict[str, str | None] = {}
    internal_roles = ("ADMINISTRADOR_TI", "AGENTE_COMERCIAL", "CONTADOR")
    for role in internal_roles:
        username = INTERNAL_USERS.get(role, role.lower())
        token = login_internal(username, password=password, base_url=base)
        tokens[role] = token
        if token:
            _record_result(results, f"AUTH-{role}", "PASS", f"Token obtenido para {username}")
        else:
            _record_result(results, f"AUTH-{role}", "FAIL", f"No se pudo autenticar usuario interno {username}")

    for alias in ("cliente_a", "cliente_b"):
        ruc = PORTAL_USERS.get(alias)
        if not ruc:
            tokens[alias] = None
            _record_result(results, f"AUTH-{alias.upper()}", "SKIP", f"Usuario portal {alias} no configurado")
            continue
        token = login_portal(ruc, password=password, base_url=base)
        tokens[alias] = token
        if token:
            _record_result(results, f"AUTH-{alias.upper()}", "PASS", f"Token B2B obtenido para {ruc}")
        else:
            _record_result(results, f"AUTH-{alias.upper()}", "FAIL", f"No se pudo autenticar cliente B2B {ruc}")

    # 2. RBAC Vertical
    print_section("SEG-06.1: Pruebas de RBAC Vertical (Escalamiento de Privilegios)")

    admin_endpoints = [
        "/api/v1/admin/auditoria",
        "/api/v1/admin/sistema/dashboard",
        "/api/v1/usuarios",
    ]
    restricted_actors = [
        ("AGENTE_COMERCIAL", tokens.get("AGENTE_COMERCIAL")),
        ("CONTADOR", tokens.get("CONTADOR")),
        ("CLIENTE_PORTAL", tokens.get("cliente_a")),
    ]

    for endpoint in admin_endpoints:
        for actor_name, token in restricted_actors:
            test_id = f"RBAC-{actor_name}-{endpoint.split('/')[-1].upper()}"
            if not token:
                _record_result(results, test_id, "SKIP", f"Sin token para {actor_name}")
                continue
            status, _, _ = http_json("GET", f"{base}{endpoint}", token=token)
            if status == 403:
                _record_result(
                    results,
                    test_id,
                    "PASS",
                    f"{actor_name} bloqueado correctamente en GET {endpoint} (HTTP 403)",
                    {"endpoint": endpoint, "actor": actor_name, "http_status": status},
                )
            else:
                _record_result(
                    results,
                    test_id,
                    "FAIL",
                    f"Se esperaba HTTP 403 para {actor_name} en GET {endpoint}, se obtuvo HTTP {status}",
                    {"endpoint": endpoint, "actor": actor_name, "http_status": status},
                )

    # Control positivo para ADMINISTRADOR_TI
    admin_token = tokens.get("ADMINISTRADOR_TI")
    if admin_token:
        for endpoint in admin_endpoints:
            status, _, _ = http_json("GET", f"{base}{endpoint}", token=admin_token)
            estado = "PASS" if status == 200 else "WARN"
            _record_result(
                results,
                f"RBAC-ADMIN-CTRL-{endpoint.split('/')[-1].upper()}",
                estado,
                f"ADMINISTRADOR_TI en GET {endpoint} respondió HTTP {status}",
                {"endpoint": endpoint, "actor": "ADMINISTRADOR_TI", "http_status": status},
            )

    # CLIENTE_PORTAL intentando /api/v1/auth/me (exclusivo staff interno)
    cliente_a_token = tokens.get("cliente_a")
    if cliente_a_token:
        status, _, _ = http_json("GET", f"{base}/api/v1/auth/me", token=cliente_a_token)
        estado = "PASS" if status == 403 else "FAIL"
        _record_result(
            results,
            "RBAC-PORTAL-TO-INTERNAL-ME",
            estado,
            f"CLIENTE_PORTAL en GET /api/v1/auth/me respondió HTTP {status} (esperado 403)",
            {"endpoint": "/api/v1/auth/me", "actor": "CLIENTE_PORTAL", "http_status": status},
        )
    else:
        _record_result(results, "RBAC-PORTAL-TO-INTERNAL-ME", "SKIP", "Sin token de cliente_a")

    # Staff interno intentando /api/v1/portal/perfil (exclusivo CLIENTE_PORTAL)
    for role in internal_roles:
        token = tokens.get(role)
        test_id = f"RBAC-{role}-TO-PORTAL-PERFIL"
        if not token:
            _record_result(results, test_id, "SKIP", f"Sin token para {role}")
            continue
        status, _, _ = http_json("GET", f"{base}/api/v1/portal/perfil", token=token)
        estado = "PASS" if status == 403 else "FAIL"
        _record_result(
            results,
            test_id,
            estado,
            f"{role} en GET /api/v1/portal/perfil respondió HTTP {status} (esperado 403)",
            {"endpoint": "/api/v1/portal/perfil", "actor": role, "http_status": status},
        )

    # AGENTE_COMERCIAL intentando crear un puerto (POST /api/v1/catalogos/puertos)
    comercial_token = tokens.get("AGENTE_COMERCIAL")
    if comercial_token:
        puerto_payload = {
            "codigoPuerto": "SEG06",
            "nombrePuerto": "Puerto Prueba RBAC",
            "pais": "PE",
            "tipoTransporte": "MARITIMO",
        }
        status, _, _ = http_json(
            "POST",
            f"{base}/api/v1/catalogos/puertos",
            token=comercial_token,
            payload=puerto_payload,
        )
        estado = "PASS" if status == 403 else "FAIL"
        _record_result(
            results,
            "RBAC-COMERCIAL-POST-PUERTOS",
            estado,
            f"AGENTE_COMERCIAL en POST /api/v1/catalogos/puertos respondió HTTP {status} (esperado 403)",
            {"endpoint": "/api/v1/catalogos/puertos", "actor": "AGENTE_COMERCIAL", "http_status": status},
        )
    else:
        _record_result(results, "RBAC-COMERCIAL-POST-PUERTOS", "SKIP", "Sin token para AGENTE_COMERCIAL")

    # 3. IDOR / BOLA Horizontal entre clientes B2B
    print_section("SEG-06.2: Pruebas de IDOR / BOLA Horizontal (Aislamiento B2B)")

    cliente_b_token = tokens.get("cliente_b")
    if not cliente_a_token or not cliente_b_token:
        _record_result(
            results,
            "IDOR-AUTH",
            "SKIP",
            "Se requieren tokens de cliente_a y cliente_b para pruebas IDOR.",
        )
    else:
        # Buscar recursos pertenecientes a cliente_a; si no tiene, probar dirección inversa
        owner_label, owner_token = "cliente_a", cliente_a_token
        attacker_label, attacker_token = "cliente_b", cliente_b_token

        _, _, cot_resp = http_json("GET", f"{base}/api/v1/portal/cotizaciones", token=owner_token)
        cotizaciones = _extract_list(cot_resp)
        if not cotizaciones:
            _, _, cot_resp_b = http_json("GET", f"{base}/api/v1/portal/cotizaciones", token=cliente_b_token)
            cotizaciones_b = _extract_list(cot_resp_b)
            if cotizaciones_b:
                cotizaciones = cotizaciones_b
                owner_label, attacker_label = "cliente_b", "cliente_a"
                owner_token, attacker_token = cliente_b_token, cliente_a_token

        if cotizaciones:
            cot_id = _extract_id(cotizaciones[0], ("idCotizacion", "id"))
            if cot_id is not None:
                for suffix, test_id in (("", "IDOR-COTIZACION-DETALLE"), ("/pdf", "IDOR-COTIZACION-PDF")):
                    endpoint = f"/api/v1/portal/cotizaciones/{cot_id}{suffix}"
                    status, _, _ = http_request(
                        "GET",
                        f"{base}{endpoint}",
                        headers={"Authorization": f"Bearer {attacker_token}"},
                    )
                    estado = "PASS" if status in (403, 404) else "FAIL"
                    _record_result(
                        results,
                        test_id,
                        estado,
                        f"{attacker_label} accediendo a {endpoint} (de {owner_label}) -> HTTP {status} (esperado 403/404)",
                        {"endpoint": endpoint, "http_status": status, "owner": owner_label, "attacker": attacker_label},
                    )
            else:
                _record_result(results, "IDOR-COTIZACION", "SKIP", "No se encontró campo ID en cotizaciones.")
        else:
            _record_result(results, "IDOR-COTIZACION", "SKIP", "Sin cotizaciones disponibles para prueba IDOR.")

        # Expedientes y documentos
        exp_owner_label, exp_owner_token = "cliente_a", cliente_a_token
        exp_attacker_label, exp_attacker_token = "cliente_b", cliente_b_token
        _, _, exp_resp = http_json("GET", f"{base}/api/v1/portal/expedientes", token=exp_owner_token)
        expedientes = _extract_list(exp_resp)
        if not expedientes:
            _, _, exp_resp_b = http_json("GET", f"{base}/api/v1/portal/expedientes", token=cliente_b_token)
            expedientes_b = _extract_list(exp_resp_b)
            if expedientes_b:
                expedientes = expedientes_b
                exp_owner_label, exp_attacker_label = "cliente_b", "cliente_a"
                exp_owner_token, exp_attacker_token = cliente_b_token, cliente_a_token

        if expedientes:
            exp_id = _extract_id(expedientes[0], ("idExpediente", "id"))
            if exp_id is not None:
                for suffix, test_id in (
                    ("", "IDOR-EXPEDIENTE-DETALLE"),
                    ("/documentos", "IDOR-EXPEDIENTE-DOCUMENTOS"),
                ):
                    endpoint = f"/api/v1/portal/expedientes/{exp_id}{suffix}"
                    status, _, _ = http_json("GET", f"{base}{endpoint}", token=exp_attacker_token)
                    estado = "PASS" if status in (403, 404) else "FAIL"
                    _record_result(
                        results,
                        test_id,
                        estado,
                        f"{exp_attacker_label} accediendo a {endpoint} (de {exp_owner_label}) -> HTTP {status} (esperado 403/404)",
                        {"endpoint": endpoint, "http_status": status, "owner": exp_owner_label, "attacker": exp_attacker_label},
                    )

                # Obtener un documento del expediente del propietario y probar descarga cruzada
                doc_status, _, doc_resp = http_json(
                    "GET",
                    f"{base}/api/v1/portal/expedientes/{exp_id}/documentos",
                    token=exp_owner_token,
                )
                docs = _extract_list(doc_resp) if doc_status == 200 else []
                if not docs:
                    doc_status2, _, doc_resp2 = http_json(
                        "GET",
                        f"{base}/api/v1/documentos?idExpediente={exp_id}",
                        token=exp_owner_token,
                    )
                    docs = _extract_list(doc_resp2) if doc_status2 == 200 else []

                if docs:
                    doc_id = _extract_id(docs[0], ("idDocumento", "id"))
                    if doc_id is not None:
                        dl_endpoint = f"/api/v1/documentos/{doc_id}/descargar"
                        dl_status, _, _ = http_request(
                            "GET",
                            f"{base}{dl_endpoint}",
                            headers={"Authorization": f"Bearer {exp_attacker_token}"},
                        )
                        estado = "PASS" if dl_status in (403, 404) else "FAIL"
                        _record_result(
                            results,
                            "IDOR-DOCUMENTO-DESCARGAR",
                            estado,
                            f"{exp_attacker_label} accediendo a {dl_endpoint} -> HTTP {dl_status} (esperado 403/404)",
                            {"endpoint": dl_endpoint, "http_status": dl_status},
                        )
                    else:
                        _record_result(results, "IDOR-DOCUMENTO-DESCARGAR", "SKIP", "Documento sin campo ID identificable.")
                else:
                    _record_result(results, "IDOR-DOCUMENTO-DESCARGAR", "SKIP", f"El expediente {exp_id} no tiene documentos adjuntos.")
            else:
                _record_result(results, "IDOR-EXPEDIENTE", "SKIP", "No se encontró campo ID en expedientes.")
        else:
            _record_result(results, "IDOR-EXPEDIENTE", "SKIP", "Sin expedientes disponibles para prueba IDOR.")

    report = {
        "script": "seg06_rbac_y_idor.py",
        "target": base,
        "resumen": _build_summary(results),
        "resultados": results,
    }
    report_path = save_report("seg06_rbac_y_idor.json", report)
    print(f"\nReporte guardado en: {report_path}")
    return report


def main() -> int:
    parser = argparse.ArgumentParser(description="SEG-06: Pruebas de RBAC vertical e IDOR/BOLA horizontal.")
    parser.add_argument("--url", default=BACKEND_URL, help="URL base del backend SGA")
    parser.add_argument("--password", default=SEED_PASSWORD, help="Contraseña de usuarios de prueba")
    args = parser.parse_args()

    report = run_checks(base_url=args.url, password=args.password)
    return 1 if report["resumen"].get("FAIL", 0) > 0 else 0


if __name__ == "__main__":
    sys.exit(main())
