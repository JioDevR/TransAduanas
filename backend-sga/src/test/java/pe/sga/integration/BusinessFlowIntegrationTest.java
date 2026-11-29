package pe.sga.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import pe.sga.entity.*;
import pe.sga.entity.enums.EstadoCotizacion;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.repository.*;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Pruebas de Integración — Flujos Transaccionales Multicapa y Rollback")
class BusinessFlowIntegrationTest extends IntegrationTestBase {

    @Autowired private CatalogoPuertoRepository puertoRepository;
    @Autowired private ClienteRepository clienteRepository;
    @Autowired private CotizacionRepository cotizacionRepository;
    @Autowired private CotizacionPagoRepository cotizacionPagoRepository;
    @Autowired private ComprobanteFacturaRepository comprobanteFacturaRepository;
    @Autowired private ExpedienteRepository expedienteRepository;
    @Autowired private NotificacionClienteRepository notificacionClienteRepository;
    @Autowired private UsuarioClienteRepository usuarioClienteRepository;
    @Autowired private TransactionTemplate transactionTemplate;

    private record EscenarioCotizacion(Integer idCliente, Integer idCotizacion, String portalToken, String comercialToken) {}

    private EscenarioCotizacion prepararClienteYCotizacionAprobada() throws Exception {
        Usuario comercial = ensureUsuario("comercial_flow_" + nextSeq(), RolUsuario.AGENTE_COMERCIAL);
        String comercialToken = tokenFor(comercial);
        String adminToken = loginInterno("admin", "Password123!");
        String ruc = uniqueRuc();

        // 1. Crear prospecto vía HTTP
        HttpResponse<String> cliRes = call("POST", "/api/v1/clientes", Map.of(
                "tipoDocumento", "RUC",
                "numeroDocumento", ruc,
                "razonSocial", "Exportaciones Flow " + ruc + " S.A.C.",
                "contactoRepresentante", "Ana Perez",
                "direccionFiscal", "Av. Argentina 123, Callao",
                "correoContacto", "flow" + nextSeq() + "@empresa.pe",
                "telefonoContacto", "999888777"
        ), comercialToken);
        assertEquals(201, cliRes.statusCode(), cliRes.body());
        int idCliente = parseJson(cliRes.body()).path("data").path("idCliente").asInt();
        assertEquals("PROSPECTO", parseJson(cliRes.body()).path("data").path("estadoCliente").asString());

        // 2. Formalizar prospecto a CLIENTE
        HttpResponse<String> formRes = call("PATCH", "/api/v1/clientes/" + idCliente + "/convertir-cliente", null, comercialToken);
        assertEquals(200, formRes.statusCode(), formRes.body());
        assertEquals("CLIENTE", parseJson(formRes.body()).path("data").path("estadoCliente").asString());

        // 3. Crear usuario Portal B2B para el cliente
        HttpResponse<String> usrPortalRes = call("POST", "/api/v1/admin/usuarios-portal", Map.of(
                "idCliente", idCliente,
                "username", ruc,
                "password", "Password123!",
                "debeCambiarPassword", false
        ), adminToken);
        assertEquals(201, usrPortalRes.statusCode(), usrPortalRes.body());
        String portalToken = loginPortal(ruc, "Password123!");

        // 4. Crear cotización vía HTTP y aprobarla
        List<CatalogoPuerto> puertos = puertoRepository.findAll();
        int puertoOrigen = puertos.get(0).getIdPuerto();
        int puertoDestino = puertos.size() > 1 ? puertos.get(1).getIdPuerto() : puertoOrigen;

        HttpResponse<String> cotRes = call("POST", "/api/v1/cotizaciones", Map.of(
                "idCliente", idCliente,
                "regimenAduanero", "IMPORTACION_DEFINITIVA",
                "idPuertoEnvio", puertoOrigen,
                "idPuertoDestino", puertoDestino,
                "valorFob", 10000.00,
                "montoFleteEstimado", 1200.00,
                "montoSeguroEstimado", 150.00,
                "montoHonorariosEstimado", 500.00,
                "montoTributosEstimado", 1800.00,
                "totalCotizado", 2000.00
        ), comercialToken);
        assertEquals(201, cotRes.statusCode(), cotRes.body());
        int idCotizacion = parseJson(cotRes.body()).path("data").path("idCotizacion").asInt();

        HttpResponse<String> aprobarCotRes = call("PATCH", "/api/v1/cotizaciones/" + idCotizacion + "/estado", Map.of(
                "estado", EstadoCotizacion.APROBADA.name()
        ), adminToken);
        assertEquals(200, aprobarCotRes.statusCode(), aprobarCotRes.body());

        return new EscenarioCotizacion(idCliente, idCotizacion, portalToken, comercialToken);
    }

    @Test
    @DisplayName("PI-13: Formalización de prospecto a cliente y creación de cotización persisten en BD")
    void formalizacionYCreacionCotizacion_persistenCorrectamenteEnBd() throws Exception {
        EscenarioCotizacion esc = prepararClienteYCotizacionAprobada();

        Cliente clienteBd = clienteRepository.findById(esc.idCliente()).orElseThrow();
        Cotizacion cotBd = cotizacionRepository.findById(esc.idCotizacion()).orElseThrow();

        assertEquals("CLIENTE", clienteBd.getEstadoCliente());
        assertEquals(EstadoCotizacion.APROBADA, cotBd.getEstado());
        assertNotNull(cotBd.getCodigoCotizacion());
        assertTrue(usuarioClienteRepository.findByCliente_IdCliente(esc.idCliente()).isPresent());
    }

    @Test
    @DisplayName("PI-14: Portal B2B -> Compuerta financiera -> Validación Contador -> Factura F001 -> Expediente")
    void flujoCompletoPortalPagoFacturaYCompuertaExpediente_funcionaIntegrado() throws Exception {
        EscenarioCotizacion esc = prepararClienteYCotizacionAprobada();
        Usuario agente = ensureUsuario("agente_flow_" + nextSeq(), RolUsuario.AGENTE_ADUANERO);
        Usuario contador = ensureUsuario("contador_flow_" + nextSeq(), RolUsuario.CONTADOR);
        String agenteToken = tokenFor(agente);
        String contadorToken = tokenFor(contador);

        // 1. Intentar abrir expediente ANTES de pago aprobado -> Compuerta financiera bloquea (400)
        HttpResponse<String> expBloqueado = call("POST", "/api/v1/expedientes", Map.of(
                "idCotizacion", esc.idCotizacion(),
                "idAgenteAduanero", agente.getIdUsuario()
        ), agenteToken);
        assertEquals(400, expBloqueado.statusCode(), expBloqueado.body());

        // 2. Cliente B2B acepta cotización y registra voucher > 30%
        HttpResponse<String> aceptarRes = call("PATCH", "/api/v1/portal/cotizaciones/" + esc.idCotizacion() + "/aceptar",
                null, esc.portalToken());
        assertEquals(200, aceptarRes.statusCode(), aceptarRes.body());

        HttpResponse<String> voucherRes = call("POST", "/api/v1/portal/pagos/registrar-voucher", Map.of(
                "tipoObligacion", "ANTICIPO_COTIZACION",
                "idReferencia", esc.idCotizacion(),
                "montoAbonado", 2000.00,
                "moneda", "USD",
                "metodoPago", "TRANSFERENCIA",
                "bancoOrigen", "BCP",
                "bancoDestino", "BCP Corporativo",
                "numeroOperacion", "OP-INT-" + nextSeq(),
                "fechaOperacion", LocalDate.now().toString()
        ), esc.portalToken());
        assertEquals(201, voucherRes.statusCode(), voucherRes.body());
        int idPago = parseJson(voucherRes.body()).path("data").path("idPago").asInt();

        // 3. Contador valida pago (APROBAR) -> emite Factura F001 automática
        HttpResponse<String> validarRes = call("PATCH", "/api/v1/finanzas/anticipos/" + idPago + "/validar", Map.of(
                "accion", "APROBAR",
                "observacionFinanzas", "Abono verificado en integración"
        ), contadorToken);
        assertEquals(200, validarRes.statusCode(), validarRes.body());
        assertTrue(comprobanteFacturaRepository.findFirstByPagoCotizacion_IdPagoAndEstadoOrderByIdComprobanteDesc(
                idPago, "EMITIDA").isPresent());

        // 4. Ahora sí permite abrir expediente (201) y genera notificaciones B2B
        HttpResponse<String> expCreado = call("POST", "/api/v1/expedientes", Map.of(
                "idCotizacion", esc.idCotizacion(),
                "idAgenteAduanero", agente.getIdUsuario(),
                "observaciones", "Apertura post validación"
        ), agenteToken);
        assertEquals(201, expCreado.statusCode(), expCreado.body());
        int idExpediente = parseJson(expCreado.body()).path("data").path("idExpediente").asInt();

        assertTrue(expedienteRepository.findById(idExpediente).isPresent());
        assertFalse(notificacionClienteRepository.findByCliente_IdClienteOrderByFechaCreacionDesc(esc.idCliente()).isEmpty());
    }

    @Test
    @DisplayName("PI-15: Expediente 6FN (Canal ROJO), Almacén y Liquidación Financiera (>50 bultos) persisten integrados")
    void flujoOperativo6FnAlmacenYLiquidacion_persisteEnSubtablas() throws Exception {
        EscenarioCotizacion esc = prepararClienteYCotizacionAprobada();
        Usuario agente = ensureUsuario("agente_6fn_" + nextSeq(), RolUsuario.AGENTE_ADUANERO);
        Usuario contador = ensureUsuario("contador_6fn_" + nextSeq(), RolUsuario.CONTADOR);
        String agenteToken = tokenFor(agente);
        String contadorToken = tokenFor(contador);

        // Registrar y aprobar pago para habilitar expediente
        call("PATCH", "/api/v1/portal/cotizaciones/" + esc.idCotizacion() + "/aceptar", null, esc.portalToken());
        HttpResponse<String> voucherRes = call("POST", "/api/v1/portal/pagos/registrar-voucher", Map.of(
                "tipoObligacion", "ANTICIPO_COTIZACION",
                "idReferencia", esc.idCotizacion(),
                "montoAbonado", 1000.00,
                "moneda", "USD",
                "metodoPago", "TRANSFERENCIA",
                "bancoDestino", "BBVA",
                "numeroOperacion", "OP-6FN-" + nextSeq(),
                "fechaOperacion", LocalDate.now().toString()
        ), esc.portalToken());
        int idPago = parseJson(voucherRes.body()).path("data").path("idPago").asInt();
        call("PATCH", "/api/v1/finanzas/anticipos/" + idPago + "/validar", Map.of("accion", "APROBAR"), contadorToken);

        // Crear expediente
        HttpResponse<String> expRes = call("POST", "/api/v1/expedientes", Map.of(
                "idCotizacion", esc.idCotizacion(),
                "idAgenteAduanero", agente.getIdUsuario()
        ), agenteToken);
        assertEquals(201, expRes.statusCode(), expRes.body());
        int idExp = parseJson(expRes.body()).path("data").path("idExpediente").asInt();

        // Confirmar salida origen y arribo a destino (requisito para importación)
        HttpResponse<String> salidaRes = call("PATCH", "/api/v1/expedientes/" + idExp + "/confirmar-salida-origen", Map.of(
                "fechaZarpeReal", LocalDate.now().minusDays(2).toString(),
                "naveViaje", "MSC INTEGRATION"
        ), agenteToken);
        assertEquals(200, salidaRes.statusCode(), salidaRes.body());

        HttpResponse<String> arriboRes = call("PATCH", "/api/v1/expedientes/" + idExp + "/confirmar-arribo-destino", Map.of(
                "fechaArriboAduana", LocalDateTime.now().minusHours(6).toString(),
                "terminalAlmacenDestino", "DP World Callao"
        ), agenteToken);
        assertEquals(200, arriboRes.statusCode(), arriboRes.body());

        // Asignar Canal ROJO -> persiste subtablas 6FN (canalSunat + inspeccionRojo)
        String dam = "118-2026-10-" + nextSeq();
        HttpResponse<String> canalRes = call("PATCH", "/api/v1/expedientes/" + idExp + "/canal", Map.of(
                "numeroDam", dam,
                "canalSunat", "ROJO",
                "detalleInspeccion", "Aforo físico programado"
        ), agenteToken);
        assertEquals(200, canalRes.statusCode(), canalRes.body());
        JsonNode canalJson = parseJson(canalRes.body()).path("data");
        assertEquals("ROJO", canalJson.path("canalSunat").asString());
        assertEquals(dam, canalJson.path("numeroDam").asString());

        // Registrar control de almacén con > 50 bultos (55)
        HttpResponse<String> almacenRes = call("POST", "/api/v1/almacen", Map.of(
                "idExpediente", idExp,
                "depositoTemporal", "APM Terminals",
                "cantidadBultos", 55,
                "pesoBrutoKg", 1250.50
        ), agenteToken);
        assertEquals(201, almacenRes.statusCode(), almacenRes.body());

        // Calcular estimado -> verifica recargo de almacén (+250 por > 50 bultos) y emitir liquidación
        HttpResponse<String> estRes = call("GET", "/api/v1/finanzas/liquidaciones/calcular-estimado/" + idExp,
                null, contadorToken);
        assertEquals(200, estRes.statusCode(), estRes.body());
        assertTrue(parseJson(estRes.body()).path("data").path("gastosAlmacenPuertoEstimado").decimalValue()
                .compareTo(new BigDecimal("250.00")) >= 0);

        HttpResponse<String> liqRes = call("POST", "/api/v1/finanzas/liquidaciones", Map.of(
                "idExpediente", idExp,
                "totalTributosSunat", 500.00,
                "gastosAlmacenPuerto", 300.00,
                "fleteTransporteLocal", 100.00,
                "honorariosAgencia", 400.00,
                "tipoCambio", 3.7500,
                "aplicaDetraccion", true
        ), contadorToken);
        assertEquals(201, liqRes.statusCode(), liqRes.body());
        assertEquals("PENDIENTE", parseJson(liqRes.body()).path("data").path("estadoPago").asString());
    }

    @Test
    @DisplayName("PI-16: Rollback transaccional revierte inserciones parciales cuando ocurre una excepción")
    void rollbackTransaccional_revierteInsercionParcialAnteExcepcion() {
        String rucRollback = uniqueRuc();

        assertThrows(IllegalStateException.class, () ->
                transactionTemplate.executeWithoutResult(status -> {
                    clienteRepository.saveAndFlush(Cliente.builder()
                            .tipoDocumento("RUC")
                            .numeroDocumento(rucRollback)
                            .razonSocial("Empresa Rollback S.A.C.")
                            .correoContacto("rollback@empresa.pe")
                            .estadoCliente("PROSPECTO")
                            .estadoActivo(true)
                            .build());
                    throw new IllegalStateException("Fallo simulado mitad de transacción");
                })
        );

        assertFalse(clienteRepository.existsByNumeroDocumento(rucRollback));
    }
}
