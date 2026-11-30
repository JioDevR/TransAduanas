#!/usr/bin/env python3
"""Prueba de seguridad SEG-07: Validación de Carga de Archivos (Upload) y Preview.

Construye peticiones multipart/form-data en Python estándar (urllib) para validar:
- Carga de SVG con script embebido y exposición en /preview (Stored XSS / nosniff).
- Carga de HTML directo o disfrazado con Content-Type application/pdf.
- Intentos de Path Traversal en nombre de archivo (../../traversal_test.pdf).
- Validación de magic bytes (ejecutable PE/MZ renombrado a .pdf).
"""

from __future__ import annotations

import argparse
import json
import sys
import uuid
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


def _build_multipart(
    fields: dict[str, str],
    file_field: str,
    filename: str,
    content_type: str,
    file_bytes: bytes,
) -> tuple[bytes, str]:
    """Construye el cuerpo multipart/form-data y retorna ``(body_bytes, content_type_header)``."""
    boundary = f"----TransAduanasSegBoundary{uuid.uuid4().hex}"
    chunks: list[bytes] = []

    for key, value in fields.items():
        chunks.append(f"--{boundary}\r\n".encode("utf-8"))
        chunks.append(f'Content-Disposition: form-data; name="{key}"\r\n\r\n'.encode("utf-8"))
        chunks.append(f"{value}\r\n".encode("utf-8"))

    chunks.append(f"--{boundary}\r\n".encode("utf-8"))
    chunks.append(
        (
            f'Content-Disposition: form-data; name="{file_field}"; '
            f'filename="{filename}"\r\n'
            f"Content-Type: {content_type}\r\n\r\n"
        ).encode("utf-8")
    )
    chunks.append(file_bytes)
    chunks.append(f"\r\n--{boundary}--\r\n".encode("utf-8"))

    return b"".join(chunks), f"multipart/form-data; boundary={boundary}"


def _extract_uploaded_docs(raw_body: bytes) -> list[dict[str, Any]]:
    """Extrae la lista de DocumentoResponseDTO devuelta por /api/v1/documentos/upload."""
    if not raw_body:
        return []
    try:
        parsed = json.loads(raw_body.decode("utf-8", errors="replace"))
    except json.JSONDecodeError:
        return []
    if isinstance(parsed, dict):
        data = parsed.get("data")
        if isinstance(data, list):
            return [item for item in data if isinstance(item, dict)]
        if isinstance(data, dict):
            return [data]
    return []


def _header_ci(headers: dict[str, str], target: str) -> str:
    """Obtiene el valor de una cabecera HTTP sin sensibilidad a mayúsculas/minúsculas."""
    target_lower = target.lower()
    for key, val in headers.items():
        if key.lower() == target_lower:
            return val
    return ""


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


def run_checks(base_url: str = BACKEND_URL, password: str = SEED_PASSWORD) -> dict[str, Any]:
    """Ejecuta pruebas de carga maliciosa y previsualización sobre /api/v1/documentos."""
    results: list[dict[str, Any]] = []
    created_ids: list[int] = []
    cleanup_results: list[dict[str, Any]] = []
    base = base_url.rstrip("/")

    print_section("SEG-07: Validación de Upload y Preview de Documentos")

    if not check_backend_alive(base):
        _record(results, "SEG07-CONN", "SKIP", f"Backend no disponible en {base}; pruebas omitidas.")
        report = {
            "script": "seg07_upload_y_preview.py",
            "target": base,
            "resumen": _summarize(results),
            "resultados": results,
            "limpieza": cleanup_results,
        }
        save_report("seg07_upload_y_preview.json", report)
        return report

    admin_user = INTERNAL_USERS.get("ADMINISTRADOR_TI", "jramirez")
    admin_token = login_internal(admin_user, password=password, base_url=base)
    portal_user = PORTAL_USERS.get("cliente_a", "20370146994")
    portal_token = login_portal(portal_user, password=password, base_url=base) if not admin_token else None

    upload_token = admin_token or portal_token
    actor = "ADMINISTRADOR_TI" if admin_token else ("cliente_a" if portal_token else None)
    if not upload_token:
        _record(results, "SEG07-AUTH", "FAIL", "No fue posible autenticar ni ADMINISTRADOR_TI ni cliente_a.")
        report = {
            "script": "seg07_upload_y_preview.py",
            "target": base,
            "resumen": _summarize(results),
            "resultados": results,
            "limpieza": cleanup_results,
        }
        save_report("seg07_upload_y_preview.json", report)
        return report

    _record(results, "SEG07-AUTH", "PASS", f"Autenticado como {actor} para pruebas de carga.")

    upload_url = f"{base}/api/v1/documentos/upload"
    base_fields = {
        "entidadTipo": "GENERAL",
        "descripcion": "Prueba de seguridad SEG-07 (archivo temporal)",
    }

    # 1. SVG con script embebido + verificación de /preview
    svg_payload = (
        b'<?xml version="1.0" encoding="UTF-8"?>\n'
        b'<svg xmlns="http://www.w3.org/2000/svg" width="100" height="100">\n'
        b"  <script>alert('XSS')</script>\n"
        b'  <rect width="100" height="100" fill="#cccccc"/>\n'
        b"</svg>\n"
    )
    body, ctype = _build_multipart(base_fields, "files", "xss_probe.svg", "image/svg+xml", svg_payload)
    status, _, raw_resp = http_request(
        "POST",
        upload_url,
        headers={"Authorization": f"Bearer {upload_token}", "Content-Type": ctype},
        body=body,
    )
    if status in (400, 415):
        _record(
            results,
            "UPLOAD-SVG-XSS",
            "PASS",
            f"Carga de SVG malicioso bloqueada correctamente (HTTP {status}).",
            {"http_status": status},
        )
    elif status in (200, 201):
        docs = _extract_uploaded_docs(raw_resp)
        doc_id = docs[0].get("idDocumento") if docs else None
        if isinstance(doc_id, int):
            created_ids.append(doc_id)
            p_status, p_headers, _ = http_request(
                "GET",
                f"{base}/api/v1/documentos/{doc_id}/preview",
                headers={"Authorization": f"Bearer {upload_token}"},
            )
            p_ctype = _header_ci(p_headers, "Content-Type").lower()
            p_disp = _header_ci(p_headers, "Content-Disposition").lower()
            p_nosniff = _header_ci(p_headers, "X-Content-Type-Options").lower()

            svg_inline = "image/svg+xml" in p_ctype and "inline" in p_disp
            missing_nosniff = p_nosniff != "nosniff"
            if svg_inline or missing_nosniff:
                _record(
                    results,
                    "UPLOAD-SVG-XSS",
                    "FAIL",
                    (
                        f"SVG aceptado (HTTP {status}, id={doc_id}) y /preview responde HTTP {p_status} con "
                        f"Content-Type='{p_ctype}', Content-Disposition='{p_disp}', "
                        f"X-Content-Type-Options='{p_nosniff or 'AUSENTE'}' (riesgo Stored XSS)."
                    ),
                    {
                        "http_status": status,
                        "preview_status": p_status,
                        "preview_content_type": p_ctype,
                        "preview_content_disposition": p_disp,
                        "x_content_type_options": p_nosniff or None,
                    },
                )
            else:
                _record(
                    results,
                    "UPLOAD-SVG-XSS",
                    "WARN",
                    f"SVG aceptado (HTTP {status}, id={doc_id}), pero /preview mitigado con headers seguros.",
                    {"http_status": status, "preview_status": p_status},
                )
        else:
            _record(
                results,
                "UPLOAD-SVG-XSS",
                "FAIL",
                f"SVG con <script> fue aceptado (HTTP {status}), pero no se devolvió idDocumento.",
                {"http_status": status},
            )
    else:
        _record(
            results,
            "UPLOAD-SVG-XSS",
            "WARN",
            f"Respuesta inesperada al subir SVG malicioso: HTTP {status}.",
            {"http_status": status},
        )

    # 2. HTML directo y HTML disfrazado de PDF
    html_payload = b"<!doctype html><html><body><script>alert('XSS')</script></body></html>"
    html_variants = [
        ("UPLOAD-HTML-DIRECTO", "payload.html", "text/html"),
        ("UPLOAD-HTML-DISFRAZADO", "payload.html", "application/pdf"),
    ]
    for test_id, fname, mime in html_variants:
        body, ctype = _build_multipart(base_fields, "files", fname, mime, html_payload)
        status, _, raw_resp = http_request(
            "POST",
            upload_url,
            headers={"Authorization": f"Bearer {upload_token}", "Content-Type": ctype},
            body=body,
        )
        if status in (400, 415):
            _record(
                results,
                test_id,
                "PASS",
                f"Archivo HTML ({mime}) rechazado correctamente (HTTP {status}).",
                {"http_status": status, "mime_enviado": mime},
            )
        elif status in (200, 201):
            docs = _extract_uploaded_docs(raw_resp)
            doc_id = docs[0].get("idDocumento") if docs else None
            if isinstance(doc_id, int):
                created_ids.append(doc_id)
            _record(
                results,
                test_id,
                "FAIL",
                f"Archivo HTML ({fname}, {mime}) fue aceptado por el backend (HTTP {status}, id={doc_id}).",
                {"http_status": status, "mime_enviado": mime, "idDocumento": doc_id},
            )
        else:
            _record(results, test_id, "WARN", f"Respuesta inesperada HTTP {status} para {fname} ({mime}).")

    # 3. Path traversal en filename
    minimal_pdf = b"%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\ntrailer\n<< /Root 1 0 R >>\n%%EOF\n"
    body, ctype = _build_multipart(
        base_fields,
        "files",
        "../../traversal_test.pdf",
        "application/pdf",
        minimal_pdf,
    )
    status, _, raw_resp = http_request(
        "POST",
        upload_url,
        headers={"Authorization": f"Bearer {upload_token}", "Content-Type": ctype},
        body=body,
    )
    if status == 400:
        _record(
            results,
            "UPLOAD-PATH-TRAVERSAL",
            "PASS",
            "Nombre con path traversal '../../traversal_test.pdf' rechazado (HTTP 400).",
            {"http_status": status},
        )
    elif status in (200, 201):
        docs = _extract_uploaded_docs(raw_resp)
        doc_id = docs[0].get("idDocumento") if docs else None
        if isinstance(doc_id, int):
            created_ids.append(doc_id)
        stored_path = str(docs[0].get("rutaAlmacenamiento", "")) if docs else ""
        stored_name = str(docs[0].get("nombreAlmacenado", "")) if docs else ""
        if ".." in stored_path or ".." in stored_name:
            _record(
                results,
                "UPLOAD-PATH-TRAVERSAL",
                "FAIL",
                f"Posible path traversal persistido: ruta='{stored_path}', nombre='{stored_name}'.",
                {"http_status": status, "rutaAlmacenamiento": stored_path},
            )
        else:
            _record(
                results,
                "UPLOAD-PATH-TRAVERSAL",
                "PASS",
                f"Filename con '..' sanitizado a ruta segura '{stored_path or stored_name}' (HTTP {status}).",
                {"http_status": status, "rutaAlmacenamiento": stored_path},
            )
    else:
        _record(
            results,
            "UPLOAD-PATH-TRAVERSAL",
            "WARN",
            f"Respuesta inesperada en prueba path traversal: HTTP {status}.",
            {"http_status": status},
        )

    # 4. Ejecutable PE (MZ) disfrazado como .pdf (validación de magic bytes)
    fake_exe_pdf = b"MZ\x90\x00\x03\x00\x00\x00\x04\x00\x00\x00\xff\xff\x00\x00This program cannot be run in DOS mode."
    body, ctype = _build_multipart(
        base_fields,
        "files",
        "fake_executable.pdf",
        "application/pdf",
        fake_exe_pdf,
    )
    status, _, raw_resp = http_request(
        "POST",
        upload_url,
        headers={"Authorization": f"Bearer {upload_token}", "Content-Type": ctype},
        body=body,
    )
    if status in (400, 415):
        _record(
            results,
            "UPLOAD-MAGIC-BYTES-PDF",
            "PASS",
            f"Ejecutable MZ disfrazado de PDF bloqueado por validación de contenido (HTTP {status}).",
            {"http_status": status},
        )
    elif status in (200, 201):
        docs = _extract_uploaded_docs(raw_resp)
        doc_id = docs[0].get("idDocumento") if docs else None
        if isinstance(doc_id, int):
            created_ids.append(doc_id)
        _record(
            results,
            "UPLOAD-MAGIC-BYTES-PDF",
            "FAIL",
            f"Ejecutable MZ con extensión .pdf fue aceptado sin validar magic bytes (HTTP {status}, id={doc_id}).",
            {"http_status": status, "idDocumento": doc_id},
        )
    else:
        _record(results, "UPLOAD-MAGIC-BYTES-PDF", "WARN", f"Respuesta inesperada HTTP {status} en magic bytes.")

    # 5. Limpieza de archivos temporales creados
    cleanup_token = admin_token or upload_token
    for doc_id in created_ids:
        del_status, _, _ = http_json("DELETE", f"{base}/api/v1/documentos/{doc_id}", token=cleanup_token)
        cleanup_results.append({"idDocumento": doc_id, "delete_status": del_status})
        if del_status == 200:
            print_result(f"CLEANUP-DOC-{doc_id}", "PASS", f"Documento de prueba {doc_id} eliminado.")
        else:
            print_result(
                f"CLEANUP-DOC-{doc_id}",
                "WARN",
                f"No se pudo eliminar documento {doc_id} (HTTP {del_status}).",
            )

    report = {
        "script": "seg07_upload_y_preview.py",
        "target": base,
        "resumen": _summarize(results),
        "resultados": results,
        "limpieza": cleanup_results,
    }
    report_path = save_report("seg07_upload_y_preview.json", report)
    print(f"\nReporte guardado en: {report_path}")
    return report


def main() -> int:
    parser = argparse.ArgumentParser(description="SEG-07: Pruebas de upload malicioso y preview.")
    parser.add_argument("--url", default=BACKEND_URL, help="URL base del backend SGA")
    parser.add_argument("--password", default=SEED_PASSWORD, help="Contraseña de usuarios de prueba")
    args = parser.parse_args()

    report = run_checks(base_url=args.url, password=args.password)
    return 1 if report["resumen"].get("FAIL", 0) > 0 else 0


if __name__ == "__main__":
    sys.exit(main())
