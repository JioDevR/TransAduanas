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
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Pruebas de Sistema — Flujos Macro E2E (Importación, Exportación y Canal Naranja)")
class EndToEndOperacionesSystemTest extends SystemTestBase {

    @Test
    @DisplayName("PS-01: Ciclo E2E Importación Definitiva (Prospecto -> B2B -> Canal ROJO -> Almacén -> Liquidación -> Conformidad -> Cierre)")
    void cicloCompletoImportacionCanalRojo_funcionaDePrincipioAFin() throws Exception {
        Usuario comercial = ensureUsuario("sys_comercial_1", RolUsuario.AGENTE_COMERCIAL);
        Usuario supervisor = ensureUsuario("sys_supervisor_1", RolUsuario.SUPERVISOR_ADUANERO);
        Usuario agente = ensureUsuario("sys_agente_1", RolUsuario.AGENTE_ADUANERO);
        Usuario contador = ensureUsuario("sys_contador_1", RolUsuario.CONTADOR);

        String adminToken = loginInterno("admin", "Password123!");
        String comercialToken = loginInterno(comercial.getUsername(), "Password123!");
        String supervisorToken = loginInterno(supervisor.getUsername(), "Password123!");
        String agenteToken = loginInterno(agente.getUsername(), "Password123!");
        String contadorToken = loginInterno(contador.getUsername(), "Password123!");

        String ruc = uniqueRuc();

        // 1. Alta de prospecto y formalización a CLIENTE
        HttpResponse<String> cliRes = call("POST", "/api/v1/clientes", Map.of(
                "tipoDocumento", "RUC",
                "numeroDocumento", ruc,
                "razonSocial", "Importadora Sistema " + ruc + " S.A.C.",
                "contactoRepresentante", "Carlos Vega",
                "direccionFiscal", "Av. La Marina 500, Lima",
                "correoContacto", "sys" + nextSeq() + "@empresa.pe",
                "telefonoContacto", "987654321"
        ), comercialToken);
        assertEquals(201, cliRes.statusCode(), cliRes.body());
        int idCliente = parseJson(cliRes.body()).path("data").path("idCliente").asInt();

        assertEquals(200, call("PATCH", "/api/v1/clientes/" + idCliente + "/convertir-cliente",
                null, comercialToken).statusCode());

        // 2. Cuenta Portal B2B con cambio obligatorio de contraseña
        String tempPass = "TempPass123!";
        String finalPass = "ClienteSeguro2026!";
        assertEquals(201, call("POST", "/api/v1/admin/usuarios-portal", Map.of(
                "idCliente", idCliente,
                "username", ruc,
                "password", tempPass,
                "debeCambiarPassword", true
        ), adminToken).statusCode());

        String portalTempToken = loginPortal(ruc, tempPass);
        HttpResponse<String> cambioRes = call("POST", "/api/v1/portal/auth/cambiar-password", Map.of(
                "passwordActual", tempPass,
                "nuevaPassword", finalPass
        ), portalTempToken);
        assertEquals(200, cambioRes.statusCode(), cambioRes.body());
        String portalToken = loginPortal(ruc, finalPass);

        // 3. Cotización -> enviar a aduanas -> revisión técnica aprobada
        List<CatalogoPuerto> puertos = puertosDisponibles();
        int puertoOrigen = puertos.get(0).getIdPuerto();
        int puertoDestino = puertos.size() > 1 ? puertos.get(1).getIdPuerto() : puertoOrigen;

        HttpResponse<String> cotRes = call("POST", "/api/v1/cotizaciones", Map.of(
                "idCliente", idCliente,
                "regimenAduanero", "IMPORTACION_DEFINITIVA",
                "idPuertoEnvio", puertoOrigen,
                "idPuertoDestino", puertoDestino,
                "valorFob", 15000.00,
                "montoFleteEstimado", 1800.00,
                "montoSeguroEstimado", 200.00,
                "montoHonorariosEstimado", 600.00,
                "montoTributosEstimado", 2500.00,
                "totalCotizado", 2600.00
        ), comercialToken);
        assertEquals(201, cotRes.statusCode(), cotRes.body());
        int idCotizacion = parseJson(cotRes.body()).path("data").path("idCotizacion").asInt();

        assertEquals(200, call("PATCH", "/api/v1/cotizaciones/" + idCotizacion + "/enviar-aduanas",
                null, comercialToken).statusCode());

        HttpResponse<String> revRes = call("PATCH", "/api/v1/cotizaciones/" + idCotizacion + "/revision", Map.of(
                "idAgenteRevisor", supervisor.getIdUsuario(),
                "estado", EstadoCotizacion.APROBADA.name(),
                "observaciones", "Partida arancelaria validada"
        ), supervisorToken);
        assertEquals(200, revRes.statusCode(), revRes.body());

        // 4. Aceptación B2B + Voucher > 30% + Validación Contador
        assertEquals(200, call("PATCH", "/api/v1/portal/cotizaciones/" + idCotizacion + "/aceptar",
                null, portalToken).statusCode());

        HttpResponse<String> voucherRes = call("POST", "/api/v1/portal/pagos/registrar-voucher", Map.of(
                "tipoObligacion", "ANTICIPO_COTIZACION",
                "idReferencia", idCotizacion,
                "montoAbonado", 1300.00,
                "moneda", "USD",
                "metodoPago", "TRANSFERENCIA",
                "bancoOrigen", "BCP",
                "bancoDestino", "BCP Corporativo",
                "numeroOperacion", "OP-SYS-" + nextSeq(),
                "fechaOperacion", LocalDate.now().toString()
        ), portalToken);
        assertEquals(201, voucherRes.statusCode(), voucherRes.body());
        int idPago = parseJson(voucherRes.body()).path("data").path("idPago").asInt();

        assertEquals(200, call("PATCH", "/api/v1/finanzas/anticipos/" + idPago + "/validar", Map.of(
                "accion", "APROBAR",
                "observacionFinanzas", "Anticipo conforme"
        ), contadorToken).statusCode());

        // 5. Apertura de expediente + Zarpe + Arribo + Canal ROJO + Cuadrilla/Cita + Fin Revisión + Levante
        HttpResponse<String> expRes = call("POST", "/api/v1/expedientes", Map.of(
                "idCotizacion", idCotizacion,
                "idAgenteAduanero", agente.getIdUsuario()
        ), agenteToken);
        assertEquals(201, expRes.statusCode(), expRes.body());
        int idExpediente = parseJson(expRes.body()).path("data").path("idExpediente").asInt();

        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExpediente + "/confirmar-salida-origen", Map.of(
                "fechaZarpeReal", LocalDate.now().minusDays(4).toString(),
                "naveViaje", "MAERSK SYSTEM"
        ), agenteToken).statusCode());

        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExpediente + "/confirmar-arribo-destino", Map.of(
                "fechaArriboAduana", LocalDateTime.now().minusDays(1).toString(),
                "terminalAlmacenDestino", "DP World Muelle Sur"
        ), agenteToken).statusCode());

        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExpediente + "/canal", Map.of(
                "numeroDam", "118-2026-10-" + nextSeq(),
                "canalSunat", "ROJO",
                "detalleInspeccion", "Aforo físico asignado"
        ), agenteToken).statusCode());

        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExpediente + "/canal-rojo/cuadrilla-cita", Map.of(
                "cuadrillaDetalle", "Cuadrilla Aforo Callao #2",
                "fechaCitaInspeccion", LocalDateTime.now().plusHours(4).toString(),
                "codigoCitaInspeccion", "CITA-" + nextSeq()
        ), agenteToken).statusCode());

        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExpediente + "/canal-rojo/finalizar-revision", Map.of(
                "detalleInspeccion", "Aforo físico sin observaciones",
                "fechaLevanteAutorizacion", LocalDateTime.now().toString()
        ), agenteToken).statusCode());

        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExpediente + "/levante", Map.of(
                "fechaLevanteAutorizacion", LocalDateTime.now().toString(),
                "observaciones", "Levante autorizado"
        ), agenteToken).statusCode());

        // 6. Almacén (ingreso + salida) y Liquidación (emisión + pago)
        HttpResponse<String> almRes = call("POST", "/api/v1/almacen", Map.of(
                "idExpediente", idExpediente,
                "depositoTemporal", "DP World",
                "cantidadBultos", 20,
                "pesoBrutoKg", 850.00
        ), agenteToken);
        assertEquals(201, almRes.statusCode(), almRes.body());
        int idAlmacen = parseJson(almRes.body()).path("data").path("idControlAlmacen").asInt();

        assertEquals(200, call("PATCH", "/api/v1/almacen/" + idAlmacen + "/autorizar-salida", Map.of(
                "fechaSalida", LocalDateTime.now().toString(),
                "observaciones", "Retiro autorizado"
        ), agenteToken).statusCode());

        HttpResponse<String> liqRes = call("POST", "/api/v1/finanzas/liquidaciones", Map.of(
                "idExpediente", idExpediente,
                "totalTributosSunat", 1200.00,
                "gastosAlmacenPuerto", 300.00,
                "fleteTransporteLocal", 150.00,
                "honorariosAgencia", 500.00,
                "tipoCambio", 3.7500,
                "aplicaDetraccion", true
        ), contadorToken);
        assertEquals(201, liqRes.statusCode(), liqRes.body());
        int idLiquidacion = parseJson(liqRes.body()).path("data").path("idLiquidacion").asInt();

        assertEquals(200, call("PATCH", "/api/v1/finanzas/liquidaciones/" + idLiquidacion + "/pago", Map.of(
                "metodoPago", "TRANSFERENCIA",
                "bancoDestino", "BCP",
                "numeroOperacion", "LIQ-SYS-" + nextSeq()
        ), contadorToken).statusCode());

        // 7. Informe de conformidad + PDF + Cierre + Tracking B2B
        assertEquals(200, call("POST", "/api/v1/expedientes/" + idExpediente + "/informe-conformidad", Map.of(
                "receptorNombre", "Carlos Vega",
                "receptorDni", "44556677",
                "detalleConformidad", "Carga entregada completa y conforme."
        ), agenteToken).statusCode());

        HttpResponse<byte[]> confPdf = callBytes("GET",
                "/api/v1/expedientes/" + idExpediente + "/informe-conformidad/pdf", agenteToken);
        assertEquals(200, confPdf.statusCode());
        assertTrue(new String(confPdf.body(), 0, Math.min(5, confPdf.body().length), StandardCharsets.US_ASCII)
                .startsWith("%PDF-"));

        HttpResponse<String> cerrarRes = call("PATCH", "/api/v1/expedientes/" + idExpediente + "/cerrar",
                Map.of("observaciones", "Cierre operativo completo"), agenteToken);
        assertEquals(200, cerrarRes.statusCode(), cerrarRes.body());
        assertEquals("CERRADO", parseJson(cerrarRes.body()).path("data").path("estadoExpediente").asString());

        HttpResponse<String> trackingPortal = call("GET",
                "/api/v1/portal/expedientes/" + idExpediente, null, portalToken);
        assertEquals(200, trackingPortal.statusCode(), trackingPortal.body());
        assertEquals("CERRADO", parseJson(trackingPortal.body()).path("data").path("estadoExpediente").asString());
    }

    @Test
    @DisplayName("PS-02: Ciclo E2E Exportación desde Solicitud en Portal B2B hasta Recepción Exterior y Cierre")
    void cicloCompletoExportacionDesdeSolicitudPortal_funcionaDePrincipioAFin() throws Exception {
        Usuario comercial = ensureUsuario("sys_comercial_2", RolUsuario.AGENTE_COMERCIAL);
        Usuario supervisor = ensureUsuario("sys_supervisor_2", RolUsuario.SUPERVISOR_ADUANERO);
        Usuario agente = ensureUsuario("sys_agente_2", RolUsuario.AGENTE_ADUANERO);
        Usuario contador = ensureUsuario("sys_contador_2", RolUsuario.CONTADOR);

        String comercialToken = loginInterno(comercial.getUsername(), "Password123!");
        String supervisorToken = loginInterno(supervisor.getUsername(), "Password123!");
        String agenteToken = loginInterno(agente.getUsername(), "Password123!");
        String contadorToken = loginInterno(contador.getUsername(), "Password123!");
        String portalCamposol = loginPortal("20370146994", "Password123!");

        List<CatalogoPuerto> puertos = puertosDisponibles();
        int puertoOrigen = puertos.get(0).getIdPuerto();
        int puertoDestino = puertos.size() > 1 ? puertos.get(1).getIdPuerto() : puertoOrigen;

        // 1. Cliente solicita cotización de EXPORTACION_DEFINITIVA desde Portal B2B
        HttpResponse<String> solRes = call("POST", "/api/v1/portal/cotizaciones/solicitar", Map.of(
                "regimenAduanero", "EXPORTACION_DEFINITIVA",
                "idPuertoEnvio", puertoOrigen,
                "idPuertoDestino", puertoDestino,
                "servicioTransporte", true,
                "valorFob", 22000.00,
                "montoFleteEstimado", 1900.00,
                "validezDias", 20,
                "observaciones", "Exportación agroindustrial"
        ), portalCamposol);
        assertEquals(201, solRes.statusCode(), solRes.body());
        int idCotizacion = parseJson(solRes.body()).path("data").path("idCotizacion").asInt();

        // 2. Comercial asigna y cotiza; Supervisor aprueba
        assertEquals(200, call("PATCH", "/api/v1/cotizaciones/" + idCotizacion + "/asignar",
                Map.of("idUsuarioComercial", comercial.getIdUsuario()), comercialToken).statusCode());

        assertEquals(200, call("PUT", "/api/v1/cotizaciones/" + idCotizacion, Map.of(
                "idCliente", parseJson(solRes.body()).path("data").path("idCliente").asInt(),
                "regimenAduanero", "EXPORTACION_DEFINITIVA",
                "idPuertoEnvio", puertoOrigen,
                "idPuertoDestino", puertoDestino,
                "servicioTransporte", true,
                "valorFob", 22000.00,
                "montoFleteEstimado", 1900.00,
                "montoHonorariosEstimado", 500.00,
                "totalCotizado", 2400.00
        ), comercialToken).statusCode());

        assertEquals(200, call("PATCH", "/api/v1/cotizaciones/" + idCotizacion + "/estado",
                Map.of("estado", EstadoCotizacion.APROBADA.name()), supervisorToken).statusCode());

        // 3. Portal acepta y registra pago; Contador aprueba
        assertEquals(200, call("PATCH", "/api/v1/portal/cotizaciones/" + idCotizacion + "/aceptar",
                null, portalCamposol).statusCode());
        HttpResponse<String> voucherRes = call("POST", "/api/v1/portal/pagos/registrar-voucher", Map.of(
                "tipoObligacion", "ANTICIPO_COTIZACION",
                "idReferencia", idCotizacion,
                "montoAbonado", 2400.00,
                "moneda", "USD",
                "metodoPago", "TRANSFERENCIA",
                "bancoDestino", "BCP",
                "numeroOperacion", "OP-EXP-" + nextSeq(),
                "fechaOperacion", LocalDate.now().toString()
        ), portalCamposol);
        assertEquals(201, voucherRes.statusCode(), voucherRes.body());
        int idPago = parseJson(voucherRes.body()).path("data").path("idPago").asInt();

        assertEquals(200, call("PATCH", "/api/v1/finanzas/anticipos/" + idPago + "/validar",
                Map.of("accion", "APROBAR"), contadorToken).statusCode());

        // 4. Expediente exportación: Recojo -> Ingreso Origen -> Canal VERDE -> Embarque -> Recepción Exterior -> Cierre
        HttpResponse<String> expRes = call("POST", "/api/v1/expedientes", Map.of(
                "idCotizacion", idCotizacion,
                "idAgenteAduanero", agente.getIdUsuario()
        ), agenteToken);
        assertEquals(201, expRes.statusCode(), expRes.body());
        int idExpediente = parseJson(expRes.body()).path("data").path("idExpediente").asInt();

        assertEquals(200, call("POST", "/api/v1/expedientes/" + idExpediente + "/solicitar-recojo-exportacion", Map.of(
                "direccionRecojoPlanta", "Fundo Santa Elena Km 490",
                "distritoRecojo", "Chao",
                "almacenDestinoTerminal", "DP World Callao",
                "fechaProgramadaRecojo", LocalDateTime.now().plusDays(1).toString()
        ), agenteToken).statusCode());

        assertEquals(200, call("POST", "/api/v1/expedientes/" + idExpediente + "/confirmar-ingreso-origen", Map.of(
                "terminalAlmacenOrigen", "DP World Callao",
                "numeroTicketIngreso", "TK-" + nextSeq()
        ), agenteToken).statusCode());

        // Exportación permite asignar Canal VERDE sin arribo en destino previo
        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExpediente + "/canal", Map.of(
                "numeroDam", "118-2026-40-" + nextSeq(),
                "canalSunat", "VERDE"
        ), agenteToken).statusCode());

        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExpediente + "/confirmar-embarque", Map.of(
                "naveViaje", "COSCO EXPORT 10",
                "puertoDestinoExterior", "Shanghái",
                "fechaZarpeEtd", LocalDate.now().toString()
        ), agenteToken).statusCode());

        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExpediente + "/confirmar-recepcion-exterior", Map.of(
                "consignatarioExterior", "Shanghai Fresh Imports Ltd.",
                "documentoRecepcion", "BL-EXP-" + nextSeq()
        ), agenteToken).statusCode());

        HttpResponse<String> cerrarRes = call("PATCH", "/api/v1/expedientes/" + idExpediente + "/cerrar",
                Map.of("observaciones", "Exportación completada"), agenteToken);
        assertEquals(200, cerrarRes.statusCode(), cerrarRes.body());
        assertEquals("CERRADO", parseJson(cerrarRes.body()).path("data").path("estadoExpediente").asString());
    }

    @Test
    @DisplayName("PS-03: Flujo de Voucher Observado/Corregido en Portal B2B y Canal NARANJA en Expediente")
    void voucherObservadoCorregidoYCanalNaranja_funcionaDePrincipioAFin() throws Exception {
        Usuario comercial = ensureUsuario("sys_comercial_3", RolUsuario.AGENTE_COMERCIAL);
        Usuario supervisor = ensureUsuario("sys_supervisor_3", RolUsuario.SUPERVISOR_ADUANERO);
        Usuario agente = ensureUsuario("sys_agente_3", RolUsuario.AGENTE_ADUANERO);
        Usuario contador = ensureUsuario("sys_contador_3", RolUsuario.CONTADOR);

        String comercialToken = loginInterno(comercial.getUsername(), "Password123!");
        String supervisorToken = loginInterno(supervisor.getUsername(), "Password123!");
        String agenteToken = loginInterno(agente.getUsername(), "Password123!");
        String contadorToken = loginInterno(contador.getUsername(), "Password123!");
        String portalLg = loginPortal("20511894520", "Password123!");

        JsonNode perfilLg = parseJson(call("GET", "/api/v1/portal/perfil", null, portalLg).body()).path("data");
        int idClienteLg = perfilLg.path("idCliente").asInt();

        List<CatalogoPuerto> puertos = puertosDisponibles();
        HttpResponse<String> cotRes = call("POST", "/api/v1/cotizaciones", Map.of(
                "idCliente", idClienteLg,
                "regimenAduanero", "IMPORTACION_DEFINITIVA",
                "idPuertoEnvio", puertos.get(0).getIdPuerto(),
                "idPuertoDestino", puertos.size() > 1 ? puertos.get(1).getIdPuerto() : puertos.get(0).getIdPuerto(),
                "totalCotizado", 1000.00
        ), comercialToken);
        assertEquals(201, cotRes.statusCode());
        int idCotizacion = parseJson(cotRes.body()).path("data").path("idCotizacion").asInt();

        assertEquals(200, call("PATCH", "/api/v1/cotizaciones/" + idCotizacion + "/estado",
                Map.of("estado", EstadoCotizacion.APROBADA.name()), supervisorToken).statusCode());
        assertEquals(200, call("PATCH", "/api/v1/portal/cotizaciones/" + idCotizacion + "/aceptar",
                null, portalLg).statusCode());

        // 1. Voucher observado por contador y subsanado por portal B2B
        HttpResponse<String> voucherRes = call("POST", "/api/v1/portal/pagos/registrar-voucher", Map.of(
                "tipoObligacion", "ANTICIPO_COTIZACION",
                "idReferencia", idCotizacion,
                "montoAbonado", 500.00,
                "moneda", "USD",
                "metodoPago", "TRANSFERENCIA",
                "bancoDestino", "BBVA",
                "numeroOperacion", "OP-OBS-" + nextSeq(),
                "fechaOperacion", LocalDate.now().toString()
        ), portalLg);
        assertEquals(201, voucherRes.statusCode());
        int idPago = parseJson(voucherRes.body()).path("data").path("idPago").asInt();

        HttpResponse<String> obsRes = call("PATCH", "/api/v1/finanzas/anticipos/" + idPago + "/validar", Map.of(
                "accion", "OBSERVADO",
                "observacionFinanzas", "Número de operación ilegible"
        ), contadorToken);
        assertEquals(200, obsRes.statusCode(), obsRes.body());
        assertEquals("OBSERVADO", parseJson(obsRes.body()).path("data").path("estadoPago").asString());

        HttpResponse<String> corregirRes = call("PUT", "/api/v1/portal/pagos/anticipos/" + idPago + "/corregir", Map.of(
                "montoAbonado", 500.00,
                "moneda", "USD",
                "metodoPago", "TRANSFERENCIA",
                "bancoDestino", "BBVA",
                "numeroOperacion", "OP-CORR-" + nextSeq(),
                "fechaOperacion", LocalDate.now().toString(),
                "observaciones", "Número de operación corregido"
        ), portalLg);
        assertEquals(200, corregirRes.statusCode(), corregirRes.body());
        assertEquals("PENDIENTE_REVISION", parseJson(corregirRes.body()).path("data").path("estadoPago").asString());

        assertEquals(200, call("PATCH", "/api/v1/finanzas/anticipos/" + idPago + "/validar",
                Map.of("accion", "APROBAR"), contadorToken).statusCode());

        // 2. Expediente con Canal NARANJA y transmisión documental a SUNAT
        HttpResponse<String> expRes = call("POST", "/api/v1/expedientes", Map.of(
                "idCotizacion", idCotizacion,
                "idAgenteAduanero", agente.getIdUsuario()
        ), agenteToken);
        assertEquals(201, expRes.statusCode());
        int idExp = parseJson(expRes.body()).path("data").path("idExpediente").asInt();

        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExp + "/confirmar-salida-origen", Map.of(
                "fechaZarpeReal", LocalDate.now().minusDays(2).toString()
        ), agenteToken).statusCode());
        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExp + "/confirmar-arribo-destino", Map.of(
                "fechaArriboAduana", LocalDateTime.now().minusHours(2).toString()
        ), agenteToken).statusCode());
        assertEquals(200, call("PATCH", "/api/v1/expedientes/" + idExp + "/canal", Map.of(
                "numeroDam", "118-2026-20-" + nextSeq(),
                "canalSunat", "NARANJA"
        ), agenteToken).statusCode());

        HttpResponse<String> sunatRes = call("POST", "/api/v1/expedientes/" + idExp + "/canal-naranja/enviar-sunat",
                Map.of("observaciones", "Transmisión electrónica de factura y B/L"), agenteToken);
        assertEquals(200, sunatRes.statusCode(), sunatRes.body());
        assertEquals("NARANJA", parseJson(sunatRes.body()).path("data").path("canalSunat").asString());
    }
}
