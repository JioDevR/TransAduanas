package pe.sga.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionTemplate;
import pe.sga.dto.response.ComprobanteFacturaResponseDTO;
import pe.sga.entity.*;
import pe.sga.entity.enums.EstadoCotizacion;
import pe.sga.entity.enums.EstadoExpediente;
import pe.sga.entity.enums.EstadoPagoCotizacion;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.repository.*;
import pe.sga.service.IComprobanteFacturaService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Pruebas de Integración — Capa Repository y Persistencia JPA")
class RepositoryIntegrationTest extends IntegrationTestBase {

    @Autowired private ClienteRepository clienteRepository;
    @Autowired private CotizacionRepository cotizacionRepository;
    @Autowired private CotizacionPagoRepository cotizacionPagoRepository;
    @Autowired private AuditoriaEventoRepository auditoriaEventoRepository;
    @Autowired private NotificacionClienteRepository notificacionClienteRepository;
    @Autowired private ComprobanteFacturaRepository comprobanteFacturaRepository;
    @Autowired private ExpedienteRepository expedienteRepository;
    @Autowired private UsuarioClienteRepository usuarioClienteRepository;
    @Autowired private CatalogoPuertoRepository puertoRepository;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private IComprobanteFacturaService comprobanteFacturaService;

    @Test
    @DisplayName("PI-01: Restricción UNIQUE en cliente.numero_documento rechaza duplicados en BD")
    void clienteNumeroDocumentoDuplicado_lanzaDataIntegrityViolationException() {
        String ruc = uniqueRuc();
        clienteRepository.saveAndFlush(Cliente.builder()
                .tipoDocumento("RUC")
                .numeroDocumento(ruc)
                .razonSocial("Importadora Uno S.A.C.")
                .correoContacto("uno@empresa.pe")
                .estadoCliente("PROSPECTO")
                .estadoActivo(true)
                .build());

        Cliente duplicado = Cliente.builder()
                .tipoDocumento("RUC")
                .numeroDocumento(ruc)
                .razonSocial("Importadora Dos S.A.C.")
                .correoContacto("dos@empresa.pe")
                .estadoCliente("PROSPECTO")
                .estadoActivo(true)
                .build();

        assertThrows(DataIntegrityViolationException.class, () -> clienteRepository.saveAndFlush(duplicado));
    }

    @Test
    @DisplayName("PI-02: asignarSiSinAsignar (@Modifying) asigna atómicamente solo si no tiene comercial y no está anulada")
    void asignarSiSinAsignar_ejecutaUpdateAtomicoCorrectamente() {
        Usuario comercialA = ensureUsuario("comercial_int_a_" + nextSeq(), RolUsuario.AGENTE_COMERCIAL);
        Usuario comercialB = ensureUsuario("comercial_int_b_" + nextSeq(), RolUsuario.AGENTE_COMERCIAL);
        Cliente cliente = clienteRepository.findByNumeroDocumento("20370146994").orElseThrow();
        List<CatalogoPuerto> puertos = puertoRepository.findAll();

        Cotizacion libre = cotizacionRepository.saveAndFlush(Cotizacion.builder()
                .codigoCotizacion("COT-INT-" + nextSeq())
                .cliente(cliente)
                .puertoEnvio(puertos.get(0))
                .puertoDestino(puertos.size() > 1 ? puertos.get(1) : puertos.get(0))
                .fechaEmision(LocalDate.now())
                .totalCotizado(new BigDecimal("1500.00"))
                .estado(EstadoCotizacion.PENDIENTE)
                .build());

        Cotizacion anulada = cotizacionRepository.saveAndFlush(Cotizacion.builder()
                .codigoCotizacion("COT-INT-" + nextSeq())
                .cliente(cliente)
                .puertoEnvio(puertos.get(0))
                .puertoDestino(puertos.size() > 1 ? puertos.get(1) : puertos.get(0))
                .fechaEmision(LocalDate.now())
                .totalCotizado(new BigDecimal("1500.00"))
                .estado(EstadoCotizacion.ANULADA)
                .build());

        Integer primero = transactionTemplate.execute(s ->
                cotizacionRepository.asignarSiSinAsignar(libre.getIdCotizacion(), comercialA));
        Integer segundo = transactionTemplate.execute(s ->
                cotizacionRepository.asignarSiSinAsignar(libre.getIdCotizacion(), comercialB));
        Integer sobreAnulada = transactionTemplate.execute(s ->
                cotizacionRepository.asignarSiSinAsignar(anulada.getIdCotizacion(), comercialB));

        assertEquals(1, primero);
        assertEquals(0, segundo);
        assertEquals(0, sobreAnulada);

        Cotizacion recargada = cotizacionRepository.findById(libre.getIdCotizacion()).orElseThrow();
        assertEquals(comercialA.getIdUsuario(), recargada.getUsuarioComercial().getIdUsuario());
    }

    @Test
    @DisplayName("PI-03: AuditoriaEventoRepository.buscarConFiltros aplica filtros dinámicos y paginación")
    void auditoriaBuscarConFiltros_filtraYOrdenaCorrectamente() {
        String tag = "TAGINT" + nextSeq();
        LocalDateTime base = LocalDateTime.now();

        auditoriaEventoRepository.saveAllAndFlush(List.of(
                AuditoriaEvento.builder()
                        .fecha(base.minusMinutes(10))
                        .usuarioActor("actor_" + tag)
                        .modulo("COTIZACION")
                        .accion("CREAR")
                        .entidad("Cotizacion")
                        .detalle("Detalle alpha " + tag)
                        .resultado("EXITO")
                        .build(),
                AuditoriaEvento.builder()
                        .fecha(base.minusMinutes(5))
                        .usuarioActor("actor_" + tag)
                        .modulo("COTIZACION")
                        .accion("ANULAR")
                        .entidad("Cotizacion")
                        .detalle("Detalle beta " + tag)
                        .resultado("ERROR")
                        .build(),
                AuditoriaEvento.builder()
                        .fecha(base.minusMinutes(1))
                        .usuarioActor("otro_user")
                        .modulo("EXPEDIENTE")
                        .accion("CREAR")
                        .entidad("Expediente")
                        .detalle("Otro modulo " + tag)
                        .resultado("EXITO")
                        .build()
        ));

        Page<AuditoriaEvento> pagina = auditoriaEventoRepository.buscarConFiltros(
                tag.toLowerCase(),
                "cotizacion",
                "exito",
                base.minusHours(1),
                base.plusMinutes(5),
                PageRequest.of(0, 10)
        );

        assertEquals(1, pagina.getTotalElements());
        assertEquals("CREAR", pagina.getContent().getFirst().getAccion());
    }

    @Test
    @DisplayName("PI-04: Queries de pagos (LIMIT 1 / IN), facturas (MAX correlativo) y notificaciones (@Modifying)")
    void pagosFacturasYNotificacionesQueriesPersonalizadas_funcionanContraBdReal() {
        Cliente cliente = clienteRepository.findByNumeroDocumento("20370146994").orElseThrow();

        notificacionClienteRepository.saveAllAndFlush(List.of(
                NotificacionCliente.builder().cliente(cliente).titulo("N1").mensaje("M1").leido(false).build(),
                NotificacionCliente.builder().cliente(cliente).titulo("N2").mensaje("M2").leido(false).build()
        ));

        assertTrue(notificacionClienteRepository.countByCliente_IdClienteAndLeidoFalse(cliente.getIdCliente()) >= 2);
        Integer actualizadas = transactionTemplate.execute(s ->
                notificacionClienteRepository.marcarTodasLeidasPorCliente(cliente.getIdCliente()));
        assertNotNull(actualizadas);
        assertTrue(actualizadas >= 2);
        assertEquals(0, notificacionClienteRepository.countByCliente_IdClienteAndLeidoFalse(cliente.getIdCliente()));

        String serieTest = "F999";
        assertEquals(0, comprobanteFacturaRepository.findMaxCorrelativoBySerie(serieTest));
        comprobanteFacturaRepository.saveAndFlush(ComprobanteFactura.builder()
                .tipoComprobante("FACTURA")
                .serie(serieTest)
                .correlativo(7)
                .numeroCompleto(serieTest + "-00000007")
                .origenTipo("ABONO_COTIZACION")
                .cliente(cliente)
                .clienteRazonSocial(cliente.getRazonSocial())
                .clienteNumeroDocumento(cliente.getNumeroDocumento())
                .codigoReferencia("REF-" + nextSeq())
                .concepto("Prueba correlativo")
                .totalComprobante(new BigDecimal("118.00"))
                .totalEquivalentePen(new BigDecimal("118.00"))
                .build());
        assertEquals(7, comprobanteFacturaRepository.findMaxCorrelativoBySerie(serieTest));

        var ultimo = cotizacionPagoRepository.findUltimoPagoPorPrefijo("PAG-COT-");
        assertTrue(ultimo.isPresent());

        List<Cotizacion> cotizaciones = cotizacionRepository.findAll();
        Set<Integer> idsConAprobado = cotizacionPagoRepository.findCotizacionIdsWithEstadoPago(
                cotizaciones.stream().map(Cotizacion::getIdCotizacion).toList(),
                EstadoPagoCotizacion.APROBADO
        );
        assertFalse(idsConAprobado.isEmpty());
    }

    @Test
    @DisplayName("PI-05: @EntityGraph y JOIN FETCH cargan relaciones sin LazyInitializationException fuera de sesión")
    void entityGraphYJoinFetch_carganRelacionesFueraDeSesion() {
        List<Expediente> expedientes = expedienteRepository.findByEstadoExpedienteNot(EstadoExpediente.ANULADO);
        assertFalse(expedientes.isEmpty());

        Expediente primero = expedientes.getFirst();
        assertNotNull(primero.getCliente().getRazonSocial());
        assertNotNull(primero.getCotizacion().getCodigoCotizacion());
        assertNotNull(primero.getCotizacion().getPuertoEnvio().getNombre());

        List<UsuarioCliente> usuariosPortal = usuarioClienteRepository.findByEstadoActivoTrueWithCliente();
        assertFalse(usuariosPortal.isEmpty());
        assertNotNull(usuariosPortal.getFirst().getCliente().getNumeroDocumento());
    }

    @Test
    @DisplayName("PI-05b: Emisión concurrente de comprobantes sobre serie B001 vacía no falla ni colisiona")
    void emitirPorAbono_concurrenciaSerieVaciaJpaH2_generaCorrelativosUnicos() throws Exception {
        Usuario emisor = ensureUsuario("contador_conc_" + nextSeq(), RolUsuario.CONTADOR);
        Cliente clienteDni = clienteRepository.saveAndFlush(Cliente.builder()
                .tipoDocumento("DNI")
                .numeroDocumento(String.format("4%07d", nextSeq()))
                .razonSocial("Cliente Boleta Concurrente")
                .correoContacto("boleta_" + nextSeq() + "@empresa.pe")
                .estadoCliente("CLIENTE")
                .estadoActivo(true)
                .build());

        List<CatalogoPuerto> puertos = puertoRepository.findAll();
        Cotizacion cotizacion = cotizacionRepository.saveAndFlush(Cotizacion.builder()
                .codigoCotizacion("COT-CONC-" + nextSeq())
                .cliente(clienteDni)
                .puertoEnvio(puertos.get(0))
                .puertoDestino(puertos.size() > 1 ? puertos.get(1) : puertos.get(0))
                .fechaEmision(LocalDate.now())
                .totalCotizado(new BigDecimal("1000.00"))
                .estado(EstadoCotizacion.APROBADA)
                .build());

        CotizacionPago pago1 = cotizacionPagoRepository.saveAndFlush(CotizacionPago.builder()
                .cotizacion(cotizacion)
                .codigoPago("PAG-CONC-" + nextSeq())
                .montoAbonado(new BigDecimal("400.00"))
                .moneda("PEN")
                .montoEquivalentePen(new BigDecimal("400.00"))
                .metodoPago("TRANSFERENCIA")
                .bancoDestino("BCP")
                .numeroOperacion("OP-C1-" + nextSeq())
                .fechaOperacion(LocalDate.now())
                .estadoPago(EstadoPagoCotizacion.APROBADO)
                .build());

        CotizacionPago pago2 = cotizacionPagoRepository.saveAndFlush(CotizacionPago.builder()
                .cotizacion(cotizacion)
                .codigoPago("PAG-CONC-" + nextSeq())
                .montoAbonado(new BigDecimal("600.00"))
                .moneda("PEN")
                .montoEquivalentePen(new BigDecimal("600.00"))
                .metodoPago("TRANSFERENCIA")
                .bancoDestino("BCP")
                .numeroOperacion("OP-C2-" + nextSeq())
                .fechaOperacion(LocalDate.now())
                .estadoPago(EstadoPagoCotizacion.APROBADO)
                .build());

        CountDownLatch gate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<ComprobanteFacturaResponseDTO> t1 = () -> {
                gate.await(5, TimeUnit.SECONDS);
                return comprobanteFacturaService.emitirPorAbono(pago1.getIdPago(), emisor.getIdUsuario());
            };
            Callable<ComprobanteFacturaResponseDTO> t2 = () -> {
                gate.await(5, TimeUnit.SECONDS);
                return comprobanteFacturaService.emitirPorAbono(pago2.getIdPago(), emisor.getIdUsuario());
            };
            Future<ComprobanteFacturaResponseDTO> f1 = pool.submit(t1);
            Future<ComprobanteFacturaResponseDTO> f2 = pool.submit(t2);
            gate.countDown();

            ComprobanteFacturaResponseDTO r1 = f1.get(10, TimeUnit.SECONDS);
            ComprobanteFacturaResponseDTO r2 = f2.get(10, TimeUnit.SECONDS);

            assertNotNull(r1.getNumeroCompleto());
            assertNotNull(r2.getNumeroCompleto());
            assertNotEquals(r1.getNumeroCompleto(), r2.getNumeroCompleto());
            assertEquals("B001", r1.getSerie());
            assertEquals("B001", r2.getSerie());
            assertEquals(1, Math.abs(r1.getCorrelativo() - r2.getCorrelativo()));
        } finally {
            pool.shutdownNow();
        }
    }
}
