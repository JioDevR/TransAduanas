package pe.sga.system;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.sga.entity.CatalogoPuerto;
import pe.sga.entity.Usuario;
import pe.sga.entity.enums.EstadoCotizacion;
import pe.sga.entity.enums.RolUsuario;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Pruebas de Sistema — Contratos Públicos, Reglas Negativas, Aislamiento B2B y Concurrencia")
class SystemContractsAndResilienceTest extends SystemTestBase {

    @Test
    @DisplayName("PS-08: Catálogos públicos de lectura, escritura restringida a TI y Reporte Comercial PDF")
    void catalogosPublicosYReporteComercialPdf_respondenCorrectamente() throws Exception {
        String comercialToken = loginInterno(
                ensureUsuario("sys_comercial_cat", RolUsuario.AGENTE_COMERCIAL).getUsername(),
                "Password123!"
        );
        String adminToken = loginInterno("admin", "Password123!");

        // Lectura pública sin token
        for (String path : List.of(
                "/api/v1/catalogos/puertos",
                "/api/v1/catalogos/tipos-carga",
                "/api/v1/catalogos/mercancias",
                "/api/v1/catalogos/bancos",
                "/api/v1/catalogos/metodos-pago",
                "/api/v1/catalogos/ubigeo"
        )) {
            assertEquals(200, call("GET", path, null, null).statusCode(), "Fallo en " + path);
        }

        // Escritura de catálogo: 403 para Comercial, 201 para ADMIN_TI
        Map<String, Object> nuevoPuerto = Map.of(
                "codigoPuerto", "PS" + nextSeq(),
                "nombre", "Puerto Sistema Prueba",
                "pais", "Perú",
                "tipo", "MARITIMO",
                "estado", "ACTIVO"
        );
        assertEquals(403, call("POST", "/api/v1/catalogos/puertos", nuevoPuerto, comercialToken).statusCode());
        assertEquals(201, call("POST", "/api/v1/catalogos/puertos", nuevoPuerto, adminToken).statusCode());

        // Reporte comercial PDF
        HttpResponse<byte[]> repPdf = callBytes("GET", "/api/v1/cotizaciones/reporte-comercial-pdf", comercialToken);
        assertEquals(200, repPdf.statusCode());
        assertTrue(repPdf.headers().firstValue("Content-Type").orElse("").contains("application/pdf"));
        assertTrue(new String(repPdf.body(), 0, Math.min(5, repPdf.body().length), StandardCharsets.US_ASCII)
                .startsWith("%PDF-"));
    }

    @Test
    @DisplayName("PS-09: Inmutabilidad de expedientes cerrados, rechazo de duplicados y bloqueo de liquidación pagada")
    void inmutabilidadYBloqueosNegativos_rechazanOperacionesInvalidasCon400() throws Exception {
        Usuario comercial = ensureUsuario("sys_comercial_neg", RolUsuario.AGENTE_COMERCIAL);
        Usuario supervisor = ensureUsuario("sys_supervisor_neg", RolUsuario.SUPERVISOR_ADUANERO);
        Usuario agente = ensureUsuario("sys_agente_neg", RolUsuario.AGENTE_ADUANERO);
        Usuario contador = ensureUsuario("sys_contador_neg", RolUsuario.CONTADOR);

        String comercialToken = loginInterno(comercial.getUsername(), "Password123!");
        String supervisorToken = loginInterno(supervisor.getUsername(), "Password123!");
        String agenteToken = loginInterno(agente.getUsername(), "Password123!");
        String contadorToken = loginInterno(contador.getUsername(), "Password123!");
        String portalCamposol = loginPortal("20370146994", "Password123!");

        int idCliente = parseJson(call("GET", "/api/v1/portal/perfil", null, portalCamposol).body())
                .path("data").path("idCliente").asInt();
        List<CatalogoPuerto> puertos = puertosDisponibles();

        HttpResponse<String> cotRes = call("POST", "/api/v1/cotizaciones", Map.of(
                "idCliente", idCliente,
                "regimenAduanero", "IMPORTACION_DEFINITIVA",
                "idPuertoEnvio", puertos.get(0).getIdPuerto(),
                "idPuertoDestino", puertos.size() > 1 ? puertos.get(1).getIdPuerto() : puertos.get(0).getIdPuerto(),
                "totalCotizado", 900.00
        ), comercialToken);
        int idCot = parseJson(cotRes.body()).path("data").path("idCotizacion").asInt();
        assertEquals(200, call("PATCH", "/api/v1/cotizaciones/" + idCot + "/estado",
                Map.of("estado", EstadoCotizacion.APROBADA.name()), supervisorToken).statusCode());

        // Registrar y aprobar pago directo comercial
        HttpResponse<String> pagoRes = call("POST", "/api/v1/cotizaciones/" + idCot + "/pagos", Map.of(
                "idCotizacion", idCot,
                "montoAbonado", 900.00,
                "moneda", "USD",
                "tipoAbono", "PAGO_TOTAL",
                "metodoPago", "TRANSFERENCIA",
                "bancoDestino", "BCP",
                "numeroOperacion", "OP-NEG-" + nextSeq(),
                "fechaOperacion", LocalDate.now().toString()
        ), comercialToken);
        assertEquals(201, pagoRes.statusCode(), pagoRes.body());
        int idPago = parseJson(pagoRes.body()).path("data").path("idPago").asInt();
        assertEquals(200, call("PATCH", "/api/v1/finanzas/anticipos/" + idPago + "/validar",
                Map.of("accion", "APROBAR"), contadorToken).statusCode());

        // Abrir expediente y rechazar segunda apertura sobre misma cotización
        HttpResponse<String> expRes = call("POST", "/api/v1/expedientes", Map.of(
                "idCotizacion", idCot,
                "idAgenteAduanero", agente.getIdUsuario()
        ), agenteToken);
        assertEquals(201, expRes.statusCode());
        int idExp = parseJson(expRes.body()).path("data").path("idExpediente").asInt();

        assertEquals(400, call("POST", "/api/v1/expedientes", Map.of(
                "idCotizacion", idCot,
                "idAgenteAduanero", agente.getIdUsuario()
        ), agenteToken).statusCode());

        // Emitir liquidación, pagarla y verificar bloqueo de segundo pago
        HttpResponse<String> liqRes = call("POST", "/api/v1/finanzas/liquidaciones", Map.of(
                "idExpediente", idExp,
                "totalTributosSunat", 200.00,
                "honorariosAgencia", 200.00,
                "tipoCambio", 3.7500
        ), contadorToken);
        assertEquals(201, liqRes.statusCode());
        int idLiq = parseJson(liqRes.body()).path("data").path("idLiquidacion").asInt();

        assertEquals(200, call("PATCH", "/api/v1/finanzas/liquidaciones/" + idLiq + "/pago", Map.of(
                "metodoPago", "TRANSFERENCIA",
                "bancoDestino", "BCP",
                "numeroOperacion", "LIQ-NEG-" + nextSeq()
        ), contadorToken).statusCode());

        assertEquals(400, call("PATCH", "/api/v1/finanzas/liquidaciones/" + idLiq + "/pago", Map.of(
                "metodoPago", "TRANSFERENCIA",
                "bancoDestino", "BCP",
                "numeroOperacion", "LIQ-DUP-" + nextSeq()
        ), contadorToken).statusCode());

        // Intentar cerrar antes de LEVANTE_AUTORIZADO debe fallar (400)
        assertEquals(400, call("PATCH", "/api/v1/expedientes/" + idExp + "/cerrar",
                Map.of("observacionesCierre", "Intento prematuro"), agenteToken).statusCode());

        // Avanzar hasta LEVANTE_AUTORIZADO, cerrar expediente y verificar inmutabilidad ante edición
        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExp + "/confirmar-salida-origen",
                Map.of("fechaZarpeReal", LocalDate.now().minusDays(2).toString()), agenteToken).statusCode());
        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExp + "/confirmar-arribo-destino",
                Map.of("fechaArriboAduana", java.time.LocalDateTime.now().minusHours(2).toString()), agenteToken).statusCode());
        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExp + "/canal",
                Map.of("numeroDam", "118-2026-99-" + nextSeq(), "canalSunat", "VERDE"), agenteToken).statusCode());
        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExp + "/levante",
                Map.of("observaciones", "Levante listo"), agenteToken).statusCode());

        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExp + "/cerrar",
                Map.of("observacionesCierre", "Cerrado para probar inmutabilidad"), agenteToken).statusCode());
        assertEquals(400, call("PUT", "/api/v1/expedientes/" + idExp,
                Map.of("observaciones", "Intento de editar cerrado"), agenteToken).statusCode());
    }

    @Test
    @DisplayName("PS-10: Aislamiento horizontal multi-cliente en Portal B2B (cotizaciones, expedientes y facturas)")
    void aislamientoMultiClienteB2b_bloqueaAccesoHorizontal() throws Exception {
        String portalCamposol = loginPortal("20370146994", "Password123!");
        String portalLg = loginPortal("20511894520", "Password123!");

        HttpResponse<String> cotsCamposol = call("GET", "/api/v1/portal/cotizaciones", null, portalCamposol);
        HttpResponse<String> expsCamposol = call("GET", "/api/v1/portal/expedientes", null, portalCamposol);
        assertEquals(200, cotsCamposol.statusCode());
        assertEquals(200, expsCamposol.statusCode());

        JsonNode firstCot = parseJson(cotsCamposol.body()).path("data").get(0);
        JsonNode firstExp = parseJson(expsCamposol.body()).path("data").get(0);
        assertNotNull(firstCot);
        assertNotNull(firstExp);

        int idCotCamposol = firstCot.path("idCotizacion").asInt();
        int idExpCamposol = firstExp.path("idExpediente").asInt();

        // Cliente B (LG) no puede consultar ni generar PDF ni crear expediente simple sobre recursos de Camposol
        int statusCot = call("GET", "/api/v1/portal/cotizaciones/" + idCotCamposol, null, portalLg).statusCode();
        int statusPdf = callBytes("GET", "/api/v1/portal/cotizaciones/" + idCotCamposol + "/pdf", portalLg).statusCode();
        int statusExp = call("GET", "/api/v1/portal/expedientes/" + idExpCamposol, null, portalLg).statusCode();

        assertTrue(statusCot == 403 || statusCot == 404, "Status cot ajena: " + statusCot);
        assertTrue(statusPdf == 403 || statusPdf == 404, "Status pdf ajeno: " + statusPdf);
        assertTrue(statusExp == 403 || statusExp == 404, "Status exp ajeno: " + statusExp);
    }

    @Test
    @DisplayName("PS-11: Salud técnica (/api/v1/health) y métricas Actuator Prometheus bajo tráfico real")
    void saludYObservabilidadPrometheus_reflejanTraficoReal() throws Exception {
        String traceId = "1234567890abcdef1234567890abcdef";
        HttpResponse<String> healthRes = call("GET", "/api/v1/health", null, null, Map.of("X-Request-ID", traceId));
        assertEquals(200, healthRes.statusCode());
        assertEquals(traceId, healthRes.headers().firstValue("X-Request-ID").orElse(null));
        assertTrue(parseJson(healthRes.body()).path("success").asBoolean());

        HttpResponse<String> actHealth = callManagement("/actuator/health");
        assertEquals(200, actHealth.statusCode());
        assertTrue(actHealth.body().contains("UP"));

        HttpResponse<String> actProm = callManagement("/actuator/prometheus");
        assertEquals(200, actProm.statusCode());
        assertTrue(actProm.body().contains("jvm_memory_used_bytes"));
        assertTrue(actProm.body().contains("http_server_requests_seconds_count"));
    }

    @Test
    @DisplayName("PS-12: Concurrencia controlada en lecturas paralelas y asignación atómica de cotización")
    void concurrenciaControlada_mantieneCeroErrores5xxYConsistencia() throws Exception {
        Usuario comercialA = ensureUsuario("sys_conc_a", RolUsuario.AGENTE_COMERCIAL);
        Usuario comercialB = ensureUsuario("sys_conc_b", RolUsuario.AGENTE_COMERCIAL);
        String tokenA = loginInterno(comercialA.getUsername(), "Password123!");
        String tokenB = loginInterno(comercialB.getUsername(), "Password123!");
        String portalCamposol = loginPortal("20370146994", "Password123!");

        List<CatalogoPuerto> puertos = puertosDisponibles();
        HttpResponse<String> solRes = call("POST", "/api/v1/portal/cotizaciones/solicitar", Map.of(
                "regimenAduanero", "IMPORTACION_DEFINITIVA",
                "idPuertoEnvio", puertos.get(0).getIdPuerto(),
                "idPuertoDestino", puertos.size() > 1 ? puertos.get(1).getIdPuerto() : puertos.get(0).getIdPuerto(),
                "valorFob", 7500.00
        ), portalCamposol);
        assertEquals(201, solRes.statusCode());
        int idCotLibre = parseJson(solRes.body()).path("data").path("idCotizacion").asInt();

        int hilos = 10;
        CountDownLatch startGate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        try {
            List<Callable<Integer>> tareas = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                tareas.add(() -> {
                    startGate.await(5, TimeUnit.SECONDS);
                    return call("GET", "/api/v1/catalogos/puertos", null, null).statusCode();
                });
            }
            for (int i = 0; i < 4; i++) {
                final String tok = (i % 2 == 0) ? tokenA : tokenB;
                final int idAsesor = (i % 2 == 0) ? comercialA.getIdUsuario() : comercialB.getIdUsuario();
                tareas.add(() -> {
                    startGate.await(5, TimeUnit.SECONDS);
                    return call("PATCH", "/api/v1/cotizaciones/" + idCotLibre + "/asignar",
                            Map.of("idUsuarioComercial", idAsesor), tok).statusCode();
                });
            }

            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> t : tareas) {
                futures.add(pool.submit(t));
            }
            startGate.countDown();

            for (Future<Integer> f : futures) {
                int code = f.get(15, TimeUnit.SECONDS);
                assertTrue(code < 500, "Error 5xx bajo concurrencia: " + code);
            }
        } finally {
            pool.shutdownNow();
        }

        HttpResponse<String> detalle = call("GET", "/api/v1/cotizaciones/" + idCotLibre, null,
                loginInterno("admin", "Password123!"));
        assertEquals(200, detalle.statusCode());
        assertFalse(parseJson(detalle.body()).path("data").path("idUsuarioComercial").isNull());
    }
}
