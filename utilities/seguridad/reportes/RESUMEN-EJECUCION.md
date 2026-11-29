# Resumen de Ejecución — Suite de Seguridad TransAduanas

- **Fecha UTC**: `2026-11-28T21:56:59.955786+00:00`
- **Modo de ejecución**: `estatico`
- **Backend objetivo**: `http://localhost:8085` (disponible: `No`)

## Totales Globales

- **PASS**: 5
- **FAIL**: 25
- **WARN**: 32
- **SKIP**: 0

## Resultados por Script

| ID | Script | Estado | Duración (s) | PASS | FAIL | WARN | SKIP | Reporte JSON |
|---|---|---|---:|---:|---:|---:|---:|---|
| SEG-02 | `seg02_secretos_y_config.py` | **FAIL** | 0.76 | 0 | 22 | 7 | 0 | `seg02_secretos_y_config.json` |
| SEG-12 | `seg12_auditoria_ci_estatica.py` | **FAIL** | 0.06 | 5 | 3 | 25 | 0 | `seg12_auditoria_ci_estatica.json` |
