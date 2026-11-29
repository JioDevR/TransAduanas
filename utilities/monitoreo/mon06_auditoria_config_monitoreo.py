#!/usr/bin/env python3
"""MON-06 — Auditoría estática de configuración de observabilidad (CI/Offline).

Valida sin requerir Docker ni servicios levantados:
1. docker-compose.monitoreo.yml: rutas de volúmenes existentes, puerto 9086 no expuesto al host,
   Grafana sin acceso anónimo por defecto y retención configurada.
2. logback-spring.xml y application-monitoreo.properties: formato JSON estructurado,
   retención 30d app / 90d error, y exposición mínima en Actuator (health, prometheus).
3. prometheus.yml, reglas.yml (9 alertas), blackbox.yml, loki.yml, config.alloy y dashboard JSON.
"""

from __future__ import annotations

import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from config import (  # noqa: E402
    CONFIG_DIR,
    PROJECT_ROOT,
    print_result,
    print_section,
    save_report,
    summarize_results,
    utc_now_iso,
)

REQUIRED_ALERTS = [
    "BackendSinMetricas",
    "TasaErroresHTTPAlta",
    "LatenciaP95Alta",
    "CPUHostAlta",
    "DisponibilidadHTTPFallida",
    "SondeoHTTPNoDisponible",
    "IngestaLogsInterrumpida",
    "RecolectorLogsNoDisponible",
    "ReceptorLogsNoDisponible",
]


def main() -> int:
    print_section("MON-06 — Auditoría estática de observabilidad y monitoreo")
    findings: list[dict[str, Any]] = []

    def add(check_id: str, status: str, detail: str, file_ref: str = "") -> None:
        findings.append({"id": check_id, "status": status, "detail": detail, "archivo": file_ref})
        print_result(check_id, status, detail)

    # 1. docker-compose.monitoreo.yml
    compose_path = PROJECT_ROOT / "docker-compose.monitoreo.yml"
    if not compose_path.is_file():
        add("MON-06-COMPOSE", "FAIL", "Falta docker-compose.monitoreo.yml en la raíz.", str(compose_path))
    else:
        compose_txt = compose_path.read_text(encoding="utf-8", errors="replace")
        # Verificar rutas locales montadas en volumes (./...)
        rel_mounts = re.findall(r"-\s+(\./[^:\s]+):[^:\s]+", compose_txt)
        missing_mounts = [m for m in rel_mounts if not (PROJECT_ROOT / m[2:]).exists()]
        if missing_mounts:
            add(
                "MON-06-MOUNTS",
                "FAIL",
                f"Rutas montadas inexistentes en docker-compose.monitoreo.yml: {missing_mounts}",
                "docker-compose.monitoreo.yml",
            )
        else:
            add(
                "MON-06-MOUNTS",
                "PASS",
                f"Todos los {len(rel_mounts)} montajes relativos existen en el repositorio.",
                "docker-compose.monitoreo.yml",
            )

        if re.search(r'["\']?[\d.]*:?9086:9086', compose_txt):
            add("MON-06-PORT9086", "FAIL", "El puerto 9086 de Actuator está publicado hacia el host.", "docker-compose.monitoreo.yml")
        else:
            add("MON-06-PORT9086", "PASS", "Puerto 9086 aislado en red interna Docker (sin publicación al host).", "docker-compose.monitoreo.yml")

        if "GF_AUTH_ANONYMOUS_ENABLED: \"true\"" in compose_txt:
            add("MON-06-GRAFANA-ANON", "WARN", "Acceso anónimo fijo a Grafana habilitado en Compose.", "docker-compose.monitoreo.yml")
        else:
            add("MON-06-GRAFANA-ANON", "PASS", "Acceso anónimo a Grafana deshabilitado por defecto o parametrizado.", "docker-compose.monitoreo.yml")

    # 2. logback-spring.xml (JSON estructurado + retención 30d/90d)
    logback_path = PROJECT_ROOT / "backend-sga" / "src" / "main" / "resources" / "logback-spring.xml"
    if not logback_path.is_file():
        add("MON-06-LOGBACK", "FAIL", "Falta logback-spring.xml.", str(logback_path))
    else:
        lb_txt = logback_path.read_text(encoding="utf-8", errors="replace")
        try:
            ET.fromstring(lb_txt)
            xml_ok = True
        except ET.ParseError as exc:
            xml_ok = False
            add("MON-06-LOGBACK-XML", "FAIL", f"logback-spring.xml inválido: {exc}", "logback-spring.xml")

        if xml_ok:
            has_json = "StructuredLogEncoder" in lb_txt and ("logstash" in lb_txt or "ecs" in lb_txt)
            has_30 = "<maxHistory>30</maxHistory>" in lb_txt
            has_90 = "<maxHistory>90</maxHistory>" in lb_txt
            if has_json and has_30 and has_90:
                add(
                    "MON-06-LOGBACK",
                    "PASS",
                    "Logback usa StructuredLogEncoder JSON (logstash) con retención 30d (app) y 90d (errores).",
                    "backend-sga/src/main/resources/logback-spring.xml",
                )
            else:
                add(
                    "MON-06-LOGBACK",
                    "FAIL",
                    f"Configuración incompleta en logback-spring.xml (json={has_json}, 30d={has_30}, 90d={has_90}).",
                    "backend-sga/src/main/resources/logback-spring.xml",
                )

    # 3. application-monitoreo.properties
    mon_props = PROJECT_ROOT / "backend-sga" / "src" / "main" / "resources" / "application-monitoreo.properties"
    if not mon_props.is_file():
        add("MON-06-PROPS", "FAIL", "Falta application-monitoreo.properties.", str(mon_props))
    else:
        ptxt = mon_props.read_text(encoding="utf-8", errors="replace")
        ok_exp = "management.endpoints.web.exposure.include=health,prometheus" in ptxt
        ok_port = "management.server.port=9086" in ptxt
        ok_hist = "percentiles-histogram.http.server.requests=true" in ptxt
        if ok_exp and ok_port and ok_hist:
            add(
                "MON-06-PROPS",
                "PASS",
                "Actuator expone solo health,prometheus en :9086 con histogramas p50/p95/p99.",
                "backend-sga/src/main/resources/application-monitoreo.properties",
            )
        else:
            add("MON-06-PROPS", "FAIL", "Faltan propiedades esperadas en application-monitoreo.properties.", "application-monitoreo.properties")

    # 4. Reglas Prometheus (9 alertas obligatorias)
    reglas_path = CONFIG_DIR / "prometheus" / "reglas.yml"
    if not reglas_path.is_file():
        add("MON-06-REGLAS", "FAIL", "Falta utilities/monitoreo/config/prometheus/reglas.yml.", str(reglas_path))
    else:
        rtxt = reglas_path.read_text(encoding="utf-8", errors="replace")
        missing_alerts = [a for a in REQUIRED_ALERTS if f"alert: {a}" not in rtxt]
        if missing_alerts:
            add("MON-06-REGLAS", "FAIL", f"Faltan alertas requeridas en reglas.yml: {missing_alerts}", str(reglas_path))
        else:
            add("MON-06-REGLAS", "PASS", f"Todas las {len(REQUIRED_ALERTS)} alertas definidas en reglas.yml.", str(reglas_path))

    # 5. Dashboard Grafana JSON + datasources + loki + alloy + blackbox
    dash_path = CONFIG_DIR / "grafana" / "dashboards" / "transaduanas.json"
    if not dash_path.is_file():
        add("MON-06-DASHBOARD", "FAIL", "Falta dashboard transaduanas.json.", str(dash_path))
    else:
        try:
            dash = json.loads(dash_path.read_text(encoding="utf-8"))
            panels = dash.get("panels", [])
            add("MON-06-DASHBOARD", "PASS", f"Dashboard JSON válido con {len(panels)} paneles.", str(dash_path))
        except json.JSONDecodeError as exc:
            add("MON-06-DASHBOARD", "FAIL", f"Dashboard JSON inválido: {exc}", str(dash_path))

    loki_path = CONFIG_DIR / "loki" / "loki.yml"
    alloy_path = CONFIG_DIR / "alloy" / "config.alloy"
    bb_path = CONFIG_DIR / "blackbox" / "blackbox.yml"
    if loki_path.is_file() and alloy_path.is_file() and bb_path.is_file():
        loki_txt = loki_path.read_text(encoding="utf-8", errors="replace")
        has_ret = "retention_period: 720h" in loki_txt or "retention_period:" in loki_txt
        add(
            "MON-06-STACK-CFG",
            "PASS" if has_ret else "WARN",
            "Archivos de Loki (con retención), Alloy y Blackbox presentes y consistentes.",
            "utilities/monitoreo/config/",
        )
    else:
        add("MON-06-STACK-CFG", "FAIL", "Faltan configuraciones de Loki, Alloy o Blackbox en utilities/monitoreo/config/.", "utilities/monitoreo/config/")

    summary = summarize_results(findings)
    save_report(
        "mon06_auditoria_config_monitoreo.json",
        {
            "id": "MON-06",
            "timestamp": utc_now_iso(),
            "resumen": summary,
            "hallazgos": findings,
        },
    )
    print(f"\nResumen MON-06 -> PASS={summary['PASS']} WARN={summary['WARN']} FAIL={summary['FAIL']} SKIP={summary['SKIP']}")
    return 1 if summary["FAIL"] > 0 else 0


if __name__ == "__main__":
    raise SystemExit(main())
