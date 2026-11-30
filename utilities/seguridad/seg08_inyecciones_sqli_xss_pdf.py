#!/usr/bin/env python3
"""Prueba de seguridad SEG-08: Inyecciones SQLi, XSS y HTML/SSRF en OpenHTMLtoPDF.

Evalúa el comportamiento del backend frente a payloads clásicos de SQL Injection,
Cross-Site Scripting (XSS) reflejado y vectores HTML/SSRF dirigidos a la capa
de renderizado PDF (OpenHTMLtoPDF). Incluye generación de comando equivalente
para sqlmap y ejecución opcional mediante --run-sqlmap.
"""

from __future__ import annotations

import argparse
import shutil
import subprocess
import sys
import time
import urllib.parse
from pathlib import Path
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from config import (  # noqa: E402
    BACKEND_URL,
    INTERNAL_USERS,
    PROJECT_ROOT,
    SEED_PASSWORD,
    check_backend_alive,
    http_request,
    login_internal,
    print_result,
    print_section,
    save_report,
)

SQLI_PAYLOADS = [
    ("OR_TRUE", "' OR '1'='1"),
    ("UNION_NULL", "1 UNION SELECT NULL--"),
    ("TIME_WAITFOR", "'; WAITFOR DELAY '0:0:5'--"),
]

XSS_PAYLOADS = [
    ("SCRIPT_TAG", "<script>alert(1)</script>"),
    ("IMG_ONERROR", "<img src=x onerror=alert(1)>"),
]

PDF_SSRF_PAYLOAD = '<img src="http://127.0.0.1:9090/metrics"/>'

SQL_ERROR_SIGNATURES = (
    "sqlsyntaxerrorexception",
    "you have an error in your sql syntax",
    "org.hibernate.",
    "java.sql.",
    "jdbc",
    "mysql",
    "sqlexception",
    "syntax error at or near",
)


def _record(
    results: list[dict[str, Any]],
    test_id: str,
    status: str,
    detail: str,
    extra: dict[str, Any] | None = None,
) -> None:
    print_result(test_id, status, detail)
    entry: dict[str, Any] = {"id": test_id, "estado": status, "detalle": detail}
    if extra:
        entry.update(extra)
    results.append(entry)


def _summarize(results: list[dict[str, Any]]) -> dict[str, int]:
    summary = {"PASS": 0, "FAIL": 0, "WARN": 0, "SKIP": 0}
    for item in results:
        estado = item.get("estado", "WARN")
        summary[estado] = summary.get(estado, 0) + 1
    return summary


def _header_ci(headers: dict[str, str], name: str) -> str:
    lower = name.lower()
    for k, v in headers.items():
        if k.lower() == lower:
            return v
    return ""


def _build_sqlmap_command(base_url: str, token: str | None) -> list[str]:
    """Construye el comando equivalente de sqlmap para pruebas autenticadas."""
    target = f"{base_url.rstrip('/')}/api/v1/clientes?buscar=test"
    auth_header = f"Authorization: Bearer {token or '<JWT_TOKEN>'}"
    return [
        "sqlmap",
        "-u",
        target,
        "--headers",
        auth_header,
        "--batch",
        "--level=2",
        "--risk=1",
        "--dbms=MySQL",
        "--technique=BEUST",
    ]


def _format_cmd_display(cmd: list[str]) -> str:
    """Formatea el comando para imprimirlo de forma legible."""
    return " ".join(f'"{part}"' if " " in part else part for part in cmd)


def _check_openhtmltopdf_dry_run(results: list[dict[str, Any]]) -> None:
    """Inspección estática (dry-run) de configuración de OpenHTMLtoPDF contra SSRF."""
    report_impl = (
        Path(PROJECT_ROOT)
        / "backend-sga/src/main/java/pe/sga/service/impl/ReporteJasperServiceImpl.java"
    )
    if not report_impl.exists():
        _record(
            results,
            "PDF-SSRF-DRYRUN",
            "SKIP",
            f"No se encontró {report_impl} para validación dry-run.",
        )
        return

    content = report_impl.read_text(encoding="utf-8", errors="replace")
    uses_builder = "PdfRendererBuilder" in content
    has_uri_resolver = "useUriResolver" in content
    has_utext = "th:utext" in content

    if uses_builder and not has_uri_resolver:
        _record(
            results,
            "PDF-SSRF-DRYRUN",
            "WARN",
            (
                "PdfRendererBuilder en ReporteJasperServiceImpl.java no configura useUriResolver() para "
                "restringir esquemas externos/internos (http://127.0.0.1:9090/metrics); riesgo potencial "
                "de SSRF si algún campo HTML sin escapar llegara a la plantilla."
            ),
            {
                "archivo": str(report_impl.relative_to(Path(PROJECT_ROOT))),
                "payload_ssrf": PDF_SSRF_PAYLOAD,
                "useUriResolver": has_uri_resolver,
                "th_utext_detectado": has_utext,
            },
        )
    elif uses_builder:
        _record(
            results,
            "PDF-SSRF-DRYRUN",
            "PASS",
            "PdfRendererBuilder implementa useUriResolver() para controlar resolución de recursos externos.",
            {"useUriResolver": has_uri_resolver},
        )


def run_checks(
    base_url: str = BACKEND_URL,
    password: str = SEED_PASSWORD,
    run_sqlmap: bool = False,
) -> dict[str, Any]:
    """Ejecuta las pruebas de SQLi, XSS y PDF/SSRF contra el backend."""
    results: list[dict[str, Any]] = []
    base = base_url.rstrip("/")

    print_section("SEG-08: Inyecciones SQLi, XSS y PDF / SSRF (OpenHTMLtoPDF)")

    # Validación dry-run de OpenHTMLtoPDF (funciona incluso offline)
    _check_openhtmltopdf_dry_run(results)

    alive = check_backend_alive(base)
    if not alive:
        _record(
            results,
            "SEG08-CONN",
            "SKIP",
            f"Backend no disponible en {base}; pruebas HTTP omitidas.",
        )
        sqlmap_cmd = _build_sqlmap_command(base, None)
        print(f"\nComando sqlmap equivalente (pruebas profundas autenticadas):\n  {_format_cmd_display(sqlmap_cmd)}")
        report = {
            "script": "seg08_inyecciones_sqli_xss_pdf.py",
            "target": base,
            "sqlmap_command": _format_cmd_display(sqlmap_cmd),
            "resumen": _summarize(results),
            "resultados": results,
        }
        save_report("seg08_inyecciones_sqli_xss_pdf.json", report)
        return report

    admin_user = INTERNAL_USERS.get("ADMINISTRADOR_TI", "jramirez")
    token = login_internal(admin_user, password=password, base_url=base)
    if token:
        _record(results, "SEG08-AUTH", "PASS", f"Token interno obtenido para {admin_user}.")
    else:
        _record(results, "SEG08-AUTH", "WARN", "Sin token interno; endpoints autenticados podrían devolver 401.")

    auth_headers = {"Authorization": f"Bearer {token}"} if token else {}

    # 1. SQL Injection probes
    print_section("SEG-08.1: Pruebas de SQL Injection")
    sqli_targets = [
        ("PUERTOS", "/api/v1/catalogos/puertos", "buscar", {}),
        ("CLIENTES_BUSQUEDA", "/api/v1/clientes", "busqueda", auth_headers),
        ("CLIENTES_BUSCAR", "/api/v1/clientes", "buscar", auth_headers),
        ("COTIZACIONES", "/api/v1/cotizaciones", "regimen", auth_headers),
    ]

    for target_name, path, param, headers in sqli_targets:
        for payload_id, payload in SQLI_PAYLOADS:
            encoded = urllib.parse.quote(payload, safe="")
            url = f"{base}{path}?{param}={encoded}"
            test_id = f"SQLI-{target_name}-{payload_id}"
            start = time.monotonic()
            status, _, body_bytes = http_request("GET", url, headers=headers, timeout=15)
            elapsed = time.monotonic() - start
            body_text = body_bytes.decode("utf-8", errors="replace")
            body_lower = body_text.lower()

            leaked_sigs = [sig for sig in SQL_ERROR_SIGNATURES if sig in body_lower]
            time_anomaly = payload_id == "TIME_WAITFOR" and elapsed >= 4.5

            if leaked_sigs or status >= 500 or time_anomaly:
                _record(
                    results,
                    test_id,
                    "FAIL",
                    (
                        f"Posible anomalía SQLi en {path}?{param}=...: HTTP {status}, "
                        f"latencia={elapsed:.2f}s, firmas={leaked_sigs}"
                    ),
                    {
                        "endpoint": path,
                        "parametro": param,
                        "payload": payload,
                        "http_status": status,
                        "elapsed_s": round(elapsed, 3),
                        "firmas_filtradas": leaked_sigs,
                    },
                )
            elif status == 0:
                _record(results, test_id, "WARN", f"Sin respuesta de red en {path}?{param}=...")
            else:
                _record(
                    results,
                    test_id,
                    "PASS",
                    f"Sin errores SQL ni stack trace en {path}?{param}=... (HTTP {status}, {elapsed:.2f}s).",
                    {
                        "endpoint": path,
                        "parametro": param,
                        "http_status": status,
                        "elapsed_s": round(elapsed, 3),
                    },
                )

    # 2. XSS y SSRF en query/search y PDF export
    print_section("SEG-08.2: Pruebas de XSS Reflejado y Vector HTML/SSRF PDF")
    xss_targets = [
        ("PUERTOS", "/api/v1/catalogos/puertos", "buscar", {}),
        ("CLIENTES", "/api/v1/clientes", "busqueda", auth_headers),
        ("COTIZACIONES_REPORTE_PDF", "/api/v1/cotizaciones/reporte-comercial-pdf", "regimen", auth_headers),
    ]

    all_html_payloads = XSS_PAYLOADS + [("PDF_SSRF_IMG", PDF_SSRF_PAYLOAD)]
    for target_name, path, param, headers in xss_targets:
        for payload_id, payload in all_html_payloads:
            encoded = urllib.parse.quote(payload, safe="")
            url = f"{base}{path}?{param}={encoded}"
            test_id = f"XSS-{target_name}-{payload_id}"
            status, resp_headers, body_bytes = http_request("GET", url, headers=headers, timeout=15)
            ctype = _header_ci(resp_headers, "Content-Type").lower()
            body_text = body_bytes.decode("utf-8", errors="replace")

            reflected_raw = payload in body_text
            is_html_resp = "text/html" in ctype

            if reflected_raw and is_html_resp:
                _record(
                    results,
                    test_id,
                    "FAIL",
                    f"Payload reflejado sin escapar en respuesta HTML ({ctype}) en {path}?{param}=... (HTTP {status}).",
                    {"endpoint": path, "http_status": status, "content_type": ctype},
                )
            elif reflected_raw:
                _record(
                    results,
                    test_id,
                    "WARN",
                    f"Payload reflejado en respuesta '{ctype or 'desconocido'}' en {path}?{param}=... (HTTP {status}).",
                    {"endpoint": path, "http_status": status, "content_type": ctype},
                )
            else:
                _record(
                    results,
                    test_id,
                    "PASS",
                    f"Sin reflexión ejecutable en {path}?{param}=... (HTTP {status}, Content-Type={ctype or 'N/A'}).",
                    {"endpoint": path, "http_status": status, "content_type": ctype},
                )

    # 3. Comando sqlmap equivalente y ejecución opcional
    print_section("SEG-08.3: Integración Opcional con sqlmap")
    sqlmap_cmd = _build_sqlmap_command(base, token)
    sqlmap_display = _format_cmd_display(_build_sqlmap_command(base, "<JWT_TOKEN>"))
    print(f"Comando sqlmap equivalente:\n  {sqlmap_display}")

    sqlmap_exec_info: dict[str, Any] = {"ejecutado": False, "comando": sqlmap_display}
    if run_sqlmap:
        sqlmap_bin = shutil.which("sqlmap")
        if not sqlmap_bin:
            _record(results, "SQLMAP-RUN", "SKIP", "Se solicitó --run-sqlmap pero 'sqlmap' no está instalado.")
        else:
            try:
                proc = subprocess.run(
                    sqlmap_cmd,
                    capture_output=True,
                    text=True,
                    timeout=180,
                    check=False,
                )
                sqlmap_exec_info["ejecutado"] = True
                sqlmap_exec_info["returncode"] = proc.returncode
                out_lower = (proc.stdout or "").lower()
                vulnerable = "parameter" in out_lower and "is vulnerable" in out_lower
                _record(
                    results,
                    "SQLMAP-RUN",
                    "FAIL" if vulnerable else "PASS",
                    (
                        "sqlmap detectó parámetro vulnerable."
                        if vulnerable
                        else f"sqlmap finalizó sin confirmar inyecciones (rc={proc.returncode})."
                    ),
                    {"returncode": proc.returncode},
                )
            except subprocess.TimeoutExpired:
                _record(results, "SQLMAP-RUN", "WARN", "sqlmap excedió el timeout de 180s.")
    else:
        _record(results, "SQLMAP-RUN", "SKIP", "Ejecución automática desactivada (use --run-sqlmap para ejecutar).")

    report = {
        "script": "seg08_inyecciones_sqli_xss_pdf.py",
        "target": base,
        "sqlmap": sqlmap_exec_info,
        "resumen": _summarize(results),
        "resultados": results,
    }
    report_path = save_report("seg08_inyecciones_sqli_xss_pdf.json", report)
    print(f"\nReporte guardado en: {report_path}")
    return report


def main() -> int:
    parser = argparse.ArgumentParser(description="SEG-08: Pruebas de SQLi, XSS y OpenHTMLtoPDF SSRF.")
    parser.add_argument("--url", default=BACKEND_URL, help="URL base del backend SGA")
    parser.add_argument("--password", default=SEED_PASSWORD, help="Contraseña del usuario administrativo")
    parser.add_argument("--run-sqlmap", action="store_true", help="Ejecuta sqlmap si está instalado en PATH")
    args = parser.parse_args()

    report = run_checks(base_url=args.url, password=args.password, run_sqlmap=args.run_sqlmap)
    return 1 if report["resumen"].get("FAIL", 0) > 0 else 0


if __name__ == "__main__":
    sys.exit(main())
