package pe.sga.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import pe.sga.dto.response.ComprobanteFacturaResponseDTO;
import pe.sga.entity.Cliente;
import pe.sga.entity.ComprobanteFactura;
import pe.sga.entity.Cotizacion;
import pe.sga.entity.CotizacionPago;
import pe.sga.entity.Expediente;
import pe.sga.entity.LiquidacionFinanciera;
import pe.sga.entity.Usuario;
import pe.sga.entity.enums.EstadoPagoCotizacion;
import pe.sga.entity.enums.TipoAbonoCotizacion;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.ComprobanteFacturaRepository;
import pe.sga.repository.CotizacionPagoRepository;
import pe.sga.repository.LiquidacionFinancieraRepository;
import pe.sga.repository.UsuarioRepository;
import pe.sga.service.impl.ComprobanteFacturaServiceImpl;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de ComprobanteFacturaServiceImpl")
class ComprobanteFacturaServiceImplTest {

    @Mock
    private ComprobanteFacturaRepository facturaRepository;
    @Mock
    private CotizacionPagoRepository cotizacionPagoRepository;
    @Mock
    private LiquidacionFinancieraRepository liquidacionRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private IAuditoriaService auditoriaService;

    private ComprobanteFacturaServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ComprobanteFacturaServiceImpl(
                facturaRepository,
                cotizacionPagoRepository,
                liquidacionRepository,
                usuarioRepository
        );
        service.setAuditoriaService(auditoriaService);
    }

    private Cliente crearCliente(Integer id, String tipoDoc, String numDoc) {
        return Cliente.builder()
                .idCliente(id)
                .tipoDocumento(tipoDoc)
                .numeroDocumento(numDoc)
                .razonSocial("Empresa Cliente S.A.C.")
                .direccionFiscal("Av. Pardo 123")
                .build();
    }

    private CotizacionPago crearPago(Integer idPago, Cliente cliente, EstadoPagoCotizacion estado) {
        Cotizacion cot = Cotizacion.builder()
                .idCotizacion(10)
                .codigoCotizacion("COT-2026-0010")
                .cliente(cliente)
                .build();
        return CotizacionPago.builder()
                .idPago(idPago)
                .codigoPago("PAG-001")
                .cotizacion(cot)
                .tipoAbono(TipoAbonoCotizacion.ADELANTO)
                .montoAbonado(new BigDecimal("1180.00"))
                .moneda("USD")
                .tipoCambio(BigDecimal.ZERO)
                .bancoDestino("BCP")
                .numeroOperacion("OP-1122")
                .estadoPago(estado)
                .build();
    }

    private LiquidacionFinanciera crearLiquidacion(Integer idLiq, Cliente cliente, String estadoPago) {
        Expediente exp = Expediente.builder()
                .idExpediente(30)
                .codigoExpediente("EXP-2026-0030")
                .numeroDam("118-2026-10-001234")
                .cliente(cliente)
                .build();
        return LiquidacionFinanciera.builder()
                .idLiquidacion(idLiq)
                .codigoLiquidacion("LIQ-2026-0030")
                .expediente(exp)
                .totalTributosSunat(new BigDecimal("500.00"))
                .subtotalImponible(new BigDecimal("1000.00"))
                .igvMonto(new BigDecimal("180.00"))
                .totalGeneralPen(new BigDecimal("1680.00"))
                .tipoCambio(new BigDecimal("3.8000"))
                .estadoPago(estadoPago)
                .build();
    }

    @Test
    @DisplayName("listarPorCliente filtra solo comprobantes con estado EMITIDA")
    void listarPorCliente_mezclaEstados_filtraSoloEmitidas() {
        Cliente cl = crearCliente(1, "RUC", "20555666777");
        ComprobanteFactura emitida = ComprobanteFactura.builder()
                .idComprobante(1).numeroCompleto("F001-000001").estado("EMITIDA").cliente(cl).build();
        ComprobanteFactura anulada = ComprobanteFactura.builder()
                .idComprobante(2).numeroCompleto("F001-000002").estado("ANULADA").cliente(cl).build();

        when(facturaRepository.findByCliente_IdClienteOrderByFechaEmisionDesc(1)).thenReturn(List.of(emitida, anulada));

        List<ComprobanteFacturaResponseDTO> res = service.listarPorCliente(1);

        assertThat(res).hasSize(1);
        assertThat(res.get(0).getNumeroCompleto()).isEqualTo("F001-000001");
    }

    @Test
    @DisplayName("buscarPorIdParaCliente lanza AccessDeniedException si pertenece a otra empresa")
    void buscarPorIdParaCliente_otroCliente_lanzaAccessDenied() {
        Cliente dueno = crearCliente(1, "RUC", "20555666777");
        ComprobanteFactura cf = ComprobanteFactura.builder()
                .idComprobante(5).cliente(dueno).estado("EMITIDA").build();
        when(facturaRepository.findById(5)).thenReturn(Optional.of(cf));

        assertThatThrownBy(() -> service.buscarPorIdParaCliente(99, 5))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("buscarPorId inexistente lanza ResourceNotFoundException")
    void buscarPorId_inexistente_lanzaResourceNotFound() {
        when(facturaRepository.findById(404)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.buscarPorId(404))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("emitirPorAbono con estado no aprobado lanza BadRequestException")
    void emitirPorAbono_estadoNoAprobado_lanzaBadRequest() {
        CotizacionPago pago = crearPago(10, crearCliente(1, "RUC", "20555666777"), EstadoPagoCotizacion.PENDIENTE_REVISION);
        when(cotizacionPagoRepository.findById(10)).thenReturn(Optional.of(pago));

        assertThatThrownBy(() -> service.emitirPorAbono(10, 1))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("APROBADO");
    }

    @Test
    @DisplayName("emitirAutomaticoPorAbono con pago nulo o sin cliente lanza BadRequestException")
    void emitirAutomaticoPorAbono_nuloOSinCliente_lanzaBadRequest() {
        assertThatThrownBy(() -> service.emitirAutomaticoPorAbono(null, null))
                .isInstanceOf(BadRequestException.class);

        CotizacionPago sinCliente = crearPago(10, null, EstadoPagoCotizacion.APROBADO);
        when(facturaRepository.findFirstByPagoCotizacion_IdPagoAndEstadoOrderByIdComprobanteDesc(10, "EMITIDA"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.emitirAutomaticoPorAbono(sinCliente, null))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("emitirAutomaticoPorAbono es idempotente si ya existe comprobante emitido")
    void emitirAutomaticoPorAbono_existenteEmitida_retornaExistenteSinGuardar() {
        Cliente cl = crearCliente(1, "RUC", "20555666777");
        CotizacionPago pago = crearPago(10, cl, EstadoPagoCotizacion.APROBADO);
        ComprobanteFactura existente = ComprobanteFactura.builder()
                .idComprobante(7).numeroCompleto("F001-000009").estado("EMITIDA").cliente(cl).build();

        when(facturaRepository.findFirstByPagoCotizacion_IdPagoAndEstadoOrderByIdComprobanteDesc(10, "EMITIDA"))
                .thenReturn(Optional.of(existente));

        ComprobanteFacturaResponseDTO res = service.emitirAutomaticoPorAbono(pago, null);

        assertThat(res.getNumeroCompleto()).isEqualTo("F001-000009");
        verify(facturaRepository, never()).save(any());
    }

    @Test
    @DisplayName("emitirAutomaticoPorAbono cliente RUC emite FACTURA F001 con fallback TC 3.7500 y desglose IGV")
    void emitirAutomaticoPorAbono_clienteRucYTipoCambioCero_emiteFacturaConFallback() {
        Cliente cl = crearCliente(1, "RUC", "20555666777");
        CotizacionPago pago = crearPago(10, cl, EstadoPagoCotizacion.APROBADO);
        Usuario emisor = Usuario.builder().idUsuario(2).nombres("Luis").apellidos("Vega").build();

        when(facturaRepository.findFirstByPagoCotizacion_IdPagoAndEstadoOrderByIdComprobanteDesc(10, "EMITIDA"))
                .thenReturn(Optional.empty());
        when(facturaRepository.findMaxCorrelativoBySerie("F001")).thenReturn(4);
        when(facturaRepository.existsByNumeroCompleto("F001-000005")).thenReturn(false);
        when(facturaRepository.save(any(ComprobanteFactura.class))).thenAnswer(inv -> {
            ComprobanteFactura cf = inv.getArgument(0);
            cf.setIdComprobante(88);
            return cf;
        });

        ComprobanteFacturaResponseDTO res = service.emitirAutomaticoPorAbono(pago, emisor);

        // total = 1180.00 -> subtotal = 1000.00, igv = 180.00, tc fallback = 3.7500, pen = 4425.00
        assertThat(res.getTipoComprobante()).isEqualTo("FACTURA");
        assertThat(res.getSerie()).isEqualTo("F001");
        assertThat(res.getNumeroCompleto()).isEqualTo("F001-000005");
        assertThat(res.getSubtotalGravado()).isEqualByComparingTo("1000.00");
        assertThat(res.getIgvMonto()).isEqualByComparingTo("180.00");
        assertThat(res.getTipoCambio()).isEqualByComparingTo("3.7500");
        assertThat(res.getTotalEquivalentePen()).isEqualByComparingTo("4425.00");
        assertThat(res.getUsuarioEmisorNombre()).isEqualTo("Luis Vega");
    }

    @Test
    @DisplayName("emitirAutomaticoPorAbono cliente DNI emite BOLETA B001 y salta correlativo ocupado")
    void emitirAutomaticoPorAbono_clienteDni_emiteBoletaYSaltaColision() {
        Cliente cl = crearCliente(2, "DNI", "41234567");
        CotizacionPago pago = crearPago(11, cl, EstadoPagoCotizacion.APROBADO);
        pago.setTipoAbono(TipoAbonoCotizacion.PAGO_TOTAL);
        pago.setMoneda("PEN");

        when(facturaRepository.findFirstByPagoCotizacion_IdPagoAndEstadoOrderByIdComprobanteDesc(11, "EMITIDA"))
                .thenReturn(Optional.empty());
        when(facturaRepository.findMaxCorrelativoBySerie("B001")).thenReturn(0);
        when(facturaRepository.existsByNumeroCompleto("B001-000001")).thenReturn(true);
        when(facturaRepository.existsByNumeroCompleto("B001-000002")).thenReturn(false);
        when(facturaRepository.save(any(ComprobanteFactura.class))).thenAnswer(inv -> inv.getArgument(0));

        ComprobanteFacturaResponseDTO res = service.emitirAutomaticoPorAbono(pago, null);

        assertThat(res.getTipoComprobante()).isEqualTo("BOLETA");
        assertThat(res.getNumeroCompleto()).isEqualTo("B001-000002");
        assertThat(res.getTotalEquivalentePen()).isEqualByComparingTo("1180.00");
        assertThat(res.getConcepto()).contains("Cancelación total (100%)");
    }

    @Test
    @DisplayName("emitirPorLiquidacion no pagada lanza BadRequestException")
    void emitirPorLiquidacion_noPagada_lanzaBadRequest() {
        LiquidacionFinanciera lf = crearLiquidacion(1, crearCliente(1, "RUC", "20555666777"), "PENDIENTE");
        when(liquidacionRepository.findById(1)).thenReturn(Optional.of(lf));

        assertThatThrownBy(() -> service.emitirPorLiquidacion(1, 2))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("PAGADO");
    }

    @Test
    @DisplayName("emitirAutomaticoPorLiquidacion actualiza numeroFactura de la liquidación cuando está vacío")
    void emitirAutomaticoPorLiquidacion_numeroFacturaVacio_actualizaLiquidacion() {
        Cliente cl = crearCliente(1, "RUC", "20555666777");
        LiquidacionFinanciera lf = crearLiquidacion(5, cl, "PAGADO");

        when(facturaRepository.findFirstByLiquidacion_IdLiquidacionAndEstadoOrderByIdComprobanteDesc(5, "EMITIDA"))
                .thenReturn(Optional.empty());
        when(facturaRepository.findMaxCorrelativoBySerie("F001")).thenReturn(10);
        when(facturaRepository.existsByNumeroCompleto("F001-000011")).thenReturn(false);
        when(facturaRepository.save(any(ComprobanteFactura.class))).thenAnswer(inv -> {
            ComprobanteFactura cf = inv.getArgument(0);
            cf.setIdComprobante(99);
            return cf;
        });

        ComprobanteFacturaResponseDTO res = service.emitirAutomaticoPorLiquidacion(lf, null);

        assertThat(res.getNumeroCompleto()).isEqualTo("F001-000011");
        assertThat(res.getInafecto()).isEqualByComparingTo("500.00");
        assertThat(res.getOrigenTipo()).isEqualTo("LIQUIDACION_ADUANERA");
        assertThat(lf.getNumeroFactura()).isEqualTo("F001-000011");
        verify(liquidacionRepository).save(lf);
    }

    @Test
    @DisplayName("anular comprobante emitido cambia a ANULADA y rechaza doble anulación")
    void anular_emitidoYAnulado_cambiaEstadoYValidaDuplicado() {
        ComprobanteFactura cf = ComprobanteFactura.builder()
                .idComprobante(10)
                .numeroCompleto("F001-000001")
                .estado("EMITIDA")
                .fechaEmision(LocalDateTime.now())
                .build();
        when(facturaRepository.findById(10)).thenReturn(Optional.of(cf));
        when(facturaRepository.save(any(ComprobanteFactura.class))).thenAnswer(inv -> inv.getArgument(0));

        ComprobanteFacturaResponseDTO anulado = service.anular(10, 1);
        assertThat(anulado.getEstado()).isEqualTo("ANULADA");

        assertThatThrownBy(() -> service.anular(10, 1))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("anulado");
    }

    @Test
    @DisplayName("emitirAutomaticoPorAbono y Liquidacion en serie vacía concurrente asignan correlativos secuenciales sin colisión")
    void emitirAutomatico_concurrenciaSerieVacia_asignaCorrelativosSecuencialesSinColision() throws Exception {
        Cliente cl = crearCliente(1, "RUC", "20555666777");
        CotizacionPago pago1 = crearPago(12, cl, EstadoPagoCotizacion.APROBADO);
        CotizacionPago pago2 = crearPago(13, cl, EstadoPagoCotizacion.APROBADO);
        LiquidacionFinanciera liq1 = crearLiquidacion(21, cl, "PAGADO");
        LiquidacionFinanciera liq2 = crearLiquidacion(22, cl, "PAGADO");

        when(facturaRepository.findFirstByPagoCotizacion_IdPagoAndEstadoOrderByIdComprobanteDesc(any(), org.mockito.ArgumentMatchers.eq("EMITIDA")))
                .thenReturn(Optional.empty());
        when(facturaRepository.findFirstByLiquidacion_IdLiquidacionAndEstadoOrderByIdComprobanteDesc(any(), org.mockito.ArgumentMatchers.eq("EMITIDA")))
                .thenReturn(Optional.empty());
        // Simula arranque en frío (serie vacía) y transacciones concurrentes aún sin commit
        when(facturaRepository.findTopBySerieOrderByCorrelativoDesc("F001")).thenReturn(Optional.empty());
        when(facturaRepository.findMaxCorrelativoBySerie("F001")).thenReturn(0);
        when(facturaRepository.existsByNumeroCompleto(org.mockito.ArgumentMatchers.anyString())).thenReturn(false);

        AtomicInteger idGen = new AtomicInteger(100);
        when(facturaRepository.save(any(ComprobanteFactura.class))).thenAnswer(inv -> {
            ComprobanteFactura cf = inv.getArgument(0);
            cf.setIdComprobante(idGen.incrementAndGet());
            return cf;
        });

        CountDownLatch gate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Callable<ComprobanteFacturaResponseDTO>> tareas = List.of(
                    () -> {
                        gate.await(5, TimeUnit.SECONDS);
                        return service.emitirAutomaticoPorAbono(pago1, null);
                    },
                    () -> {
                        gate.await(5, TimeUnit.SECONDS);
                        return service.emitirAutomaticoPorAbono(pago2, null);
                    },
                    () -> {
                        gate.await(5, TimeUnit.SECONDS);
                        return service.emitirAutomaticoPorLiquidacion(liq1, null);
                    },
                    () -> {
                        gate.await(5, TimeUnit.SECONDS);
                        return service.emitirAutomaticoPorLiquidacion(liq2, null);
                    }
            );
            List<Future<ComprobanteFacturaResponseDTO>> futures = new ArrayList<>();
            for (Callable<ComprobanteFacturaResponseDTO> tarea : tareas) {
                futures.add(pool.submit(tarea));
            }
            gate.countDown();

            List<String> numeros = new ArrayList<>();
            for (Future<ComprobanteFacturaResponseDTO> future : futures) {
                numeros.add(future.get(10, TimeUnit.SECONDS).getNumeroCompleto());
            }

            assertThat(numeros)
                    .hasSize(4)
                    .containsExactlyInAnyOrder("F001-000001", "F001-000002", "F001-000003", "F001-000004");
        } finally {
            pool.shutdownNow();
        }
    }
}
