package pe.sga.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.sga.dto.request.LiquidacionFinancieraRequestDTO;
import pe.sga.dto.request.LiquidacionPagoDTO;
import pe.sga.dto.response.FinanzasMetricasResponseDTO;
import pe.sga.dto.response.LiquidacionEstimadoResponseDTO;
import pe.sga.dto.response.LiquidacionFinancieraResponseDTO;
import pe.sga.entity.Cliente;
import pe.sga.entity.ControlAlmacen;
import pe.sga.entity.Cotizacion;
import pe.sga.entity.DocumentoAdjunto;
import pe.sga.entity.Expediente;
import pe.sga.entity.LiquidacionFinanciera;
import pe.sga.entity.Usuario;
import pe.sga.entity.enums.CanalSunat;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.ControlAlmacenRepository;
import pe.sga.repository.ExpedienteRepository;
import pe.sga.repository.IDocumentoAdjuntoRepository;
import pe.sga.repository.LiquidacionFinancieraRepository;
import pe.sga.repository.UsuarioRepository;
import pe.sga.service.impl.CatalogoResolucionService;
import pe.sga.service.impl.LiquidacionFinancieraServiceImpl;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de LiquidacionFinancieraServiceImpl")
class LiquidacionFinancieraServiceImplTest {

    @Mock
    private LiquidacionFinancieraRepository liquidacionRepository;
    @Mock
    private ExpedienteRepository expedienteRepository;
    @Mock
    private ControlAlmacenRepository controlAlmacenRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private IDocumentoAdjuntoRepository documentoRepository;
    @Mock
    private IAuditoriaService auditoriaService;
    @Mock
    private IComprobanteFacturaService comprobanteFacturaService;
    @Mock
    private CatalogoResolucionService catalogoResolucionService;

    private LiquidacionFinancieraServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new LiquidacionFinancieraServiceImpl(
                liquidacionRepository,
                expedienteRepository,
                controlAlmacenRepository,
                usuarioRepository,
                documentoRepository
        );
        service.setAuditoriaService(auditoriaService);
        service.setComprobanteFacturaService(comprobanteFacturaService);
        service.setCatalogoResolucionService(catalogoResolucionService);
    }

    private Expediente crearExpediente(Integer id, BigDecimal tributosUsd, BigDecimal honorariosUsd, BigDecimal fleteUsd) {
        Cliente cliente = Cliente.builder()
                .idCliente(1)
                .razonSocial("Comercial Andina S.A.C.")
                .numeroDocumento("20600112233")
                .build();
        Cotizacion cot = Cotizacion.builder()
                .idCotizacion(10)
                .montoTributosEstimado(tributosUsd)
                .montoHonorariosEstimado(honorariosUsd)
                .costoTransporteInterno(fleteUsd)
                .build();
        return Expediente.builder()
                .idExpediente(id)
                .codigoExpediente("EXP-2026-0010")
                .numeroDam("118-2026-10-004512")
                .canalSunat(CanalSunat.VERDE)
                .cliente(cliente)
                .cotizacion(cot)
                .build();
    }

    private LiquidacionFinanciera crearLiquidacion(Integer id, String estadoPago) {
        return LiquidacionFinanciera.builder()
                .idLiquidacion(id)
                .codigoLiquidacion("LIQ-2026-0001")
                .expediente(crearExpediente(20, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
                .totalTributosSunat(new BigDecimal("500.00"))
                .gastosAlmacenPuerto(new BigDecimal("200.00"))
                .fleteTransporteLocal(new BigDecimal("100.00"))
                .honorariosAgencia(new BigDecimal("300.00"))
                .subtotalImponible(new BigDecimal("600.00"))
                .igvMonto(new BigDecimal("108.00"))
                .aplicaDetraccion(true)
                .porcentajeDetraccion(new BigDecimal("12.00"))
                .montoDetraccion(new BigDecimal("84.96"))
                .totalGeneralPen(new BigDecimal("1208.00"))
                .totalGeneralUsd(new BigDecimal("322.13"))
                .tipoCambio(new BigDecimal("3.7500"))
                .estadoPago(estadoPago)
                .fechaEmision(LocalDate.now())
                .build();
    }

    @Test
    @DisplayName("listarTodas con soloPendientes true consulta PENDIENTE y EN_CONCILIACION")
    void listarTodas_soloPendientesTrue_consultaPendientesYConciliacion() {
        LiquidacionFinanciera lf = crearLiquidacion(1, "PENDIENTE");
        when(liquidacionRepository.findByEstadoPagoIn(List.of("PENDIENTE", "EN_CONCILIACION"))).thenReturn(List.of(lf));

        List<LiquidacionFinancieraResponseDTO> result = service.listarTodas(true);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getCodigoLiquidacion()).isEqualTo("LIQ-2026-0001");
        verify(liquidacionRepository, never()).findAll();
    }

    @Test
    @DisplayName("buscarPorId, buscarPorCodigo y buscarPorExpediente inexistentes lanzan ResourceNotFoundException")
    void buscar_inexistentes_lanzanResourceNotFound() {
        when(liquidacionRepository.findById(99)).thenReturn(Optional.empty());
        when(liquidacionRepository.findByCodigoLiquidacion("LIQ-NO")).thenReturn(Optional.empty());
        when(liquidacionRepository.findByExpediente_IdExpediente(77)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.buscarPorId(99)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.buscarPorCodigo("LIQ-NO")).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.buscarPorExpediente(77)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("calcularEstimado con más de 50 bultos suma recargo de almacén y calcula detracción SPOT")
    void calcularEstimado_masDe50Bultos_sumaRecargoYCalculaDetraccion() {
        Expediente exp = crearExpediente(20, new BigDecimal("100.00"), new BigDecimal("200.00"), new BigDecimal("50.00"));
        ControlAlmacen ca = ControlAlmacen.builder().idControlAlmacen(1).cantidadBultos(51).build();

        when(expedienteRepository.findById(20)).thenReturn(Optional.of(exp));
        when(controlAlmacenRepository.findByExpediente_IdExpediente(20)).thenReturn(Optional.of(ca));

        LiquidacionEstimadoResponseDTO est = service.calcularEstimado(20);

        // tributos = 375.00, honorarios = 750.00, flete = 187.50, almacen = 450 + 250 = 700.00
        // subtotal = 1637.50, igv = 294.75, totalPen = 2307.25 (>= 700)
        // detraccion = (1637.50 + 294.75) * 0.12 = 231.87
        assertThat(est.getGastosAlmacenPuertoEstimado()).isEqualByComparingTo("700.00");
        assertThat(est.getSubtotalImponible()).isEqualByComparingTo("1637.50");
        assertThat(est.getIgvMonto()).isEqualByComparingTo("294.75");
        assertThat(est.getTotalGeneralPen()).isEqualByComparingTo("2307.25");
        assertThat(est.getMontoDetraccion()).isEqualByComparingTo("231.87");
    }

    @Test
    @DisplayName("calcularEstimado con exactamente 50 bultos no aplica recargo adicional")
    void calcularEstimado_exactamente50Bultos_sinRecargoAdicional() {
        Expediente exp = crearExpediente(20, BigDecimal.ZERO, new BigDecimal("100.00"), BigDecimal.ZERO);
        ControlAlmacen ca = ControlAlmacen.builder().idControlAlmacen(1).cantidadBultos(50).build();

        when(expedienteRepository.findById(20)).thenReturn(Optional.of(exp));
        when(controlAlmacenRepository.findByExpediente_IdExpediente(20)).thenReturn(Optional.of(ca));

        LiquidacionEstimadoResponseDTO est = service.calcularEstimado(20);

        assertThat(est.getGastosAlmacenPuertoEstimado()).isEqualByComparingTo("450.00");
    }

    @Test
    @DisplayName("calcularEstimado sin almacén y total menor al umbral SPOT de 700 PEN deja detracción en cero")
    void calcularEstimado_totalMenorA700Pen_detraccionCero() {
        Expediente exp = crearExpediente(20, BigDecimal.ZERO, new BigDecimal("100.00"), BigDecimal.ZERO);
        when(expedienteRepository.findById(20)).thenReturn(Optional.of(exp));
        when(controlAlmacenRepository.findByExpediente_IdExpediente(20)).thenReturn(Optional.empty());

        LiquidacionEstimadoResponseDTO est = service.calcularEstimado(20);

        // honorarios = 375.00, igv = 67.50, total = 442.50 < 700.00
        assertThat(est.getGastosAlmacenPuertoEstimado()).isEqualByComparingTo("0.00");
        assertThat(est.getTotalGeneralPen()).isEqualByComparingTo("442.50");
        assertThat(est.getMontoDetraccion()).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("emitir con tipo de cambio <= 0 usa fallback 3.7500 y aplica umbral SPOT >= 700")
    void emitir_tipoCambioCero_usaFallback375YCalculaSpot() {
        Expediente exp = crearExpediente(20, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        Usuario liquidador = Usuario.builder().idUsuario(3).nombres("Ana").apellidos("Gómez").build();
        DocumentoAdjunto facturaDoc = DocumentoAdjunto.builder().idDocumento(77).nombreOriginal("F001.pdf").build();

        when(expedienteRepository.findById(20)).thenReturn(Optional.of(exp));
        when(liquidacionRepository.existsByExpediente_IdExpediente(20)).thenReturn(false);
        when(usuarioRepository.findById(3)).thenReturn(Optional.of(liquidador));
        when(documentoRepository.findById(77)).thenReturn(Optional.of(facturaDoc));
        when(liquidacionRepository.count()).thenReturn(0L);
        when(liquidacionRepository.existsByCodigoLiquidacion(any())).thenReturn(false);
        when(liquidacionRepository.save(any(LiquidacionFinanciera.class))).thenAnswer(inv -> {
            LiquidacionFinanciera lf = inv.getArgument(0);
            lf.setIdLiquidacion(15);
            return lf;
        });

        LiquidacionFinancieraRequestDTO dto = LiquidacionFinancieraRequestDTO.builder()
                .idExpediente(20)
                .totalTributosSunat(new BigDecimal("100.00"))
                .gastosAlmacenPuerto(new BigDecimal("200.00"))
                .fleteTransporteLocal(new BigDecimal("100.00"))
                .honorariosAgencia(new BigDecimal("300.00"))
                .tipoCambio(BigDecimal.ZERO)
                .aplicaDetraccion(true)
                .porcentajeDetraccion(new BigDecimal("12.00"))
                .idDocumentoFactura(77)
                .numeroFactura(" F001-000123 ")
                .build();

        LiquidacionFinancieraResponseDTO res = service.emitir(dto, 3);

        // subtotal = 600, igv = 108, totalPen = 808.00, tc = 3.7500 -> usd = 215.47
        // detraccion = 708 * 12% = 84.96
        assertThat(res.getTipoCambio()).isEqualByComparingTo("3.7500");
        assertThat(res.getSubtotalImponible()).isEqualByComparingTo("600.00");
        assertThat(res.getIgvMonto()).isEqualByComparingTo("108.00");
        assertThat(res.getTotalGeneralPen()).isEqualByComparingTo("808.00");
        assertThat(res.getTotalGeneralUsd()).isEqualByComparingTo("215.47");
        assertThat(res.getMontoDetraccion()).isEqualByComparingTo("84.96");
        assertThat(res.getNumeroFactura()).isEqualTo("F001-000123");
        assertThat(res.getNombreLiquidador()).isEqualTo("Ana Gómez");
    }

    @Test
    @DisplayName("emitir debajo de 700 PEN o con aplicaDetraccion false asigna detracción cero")
    void emitir_debajoUmbralOSinDetraccion_montoDetraccionCero() {
        Expediente exp = crearExpediente(20, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        when(expedienteRepository.findById(20)).thenReturn(Optional.of(exp));
        when(liquidacionRepository.existsByExpediente_IdExpediente(20)).thenReturn(false);
        when(liquidacionRepository.count()).thenReturn(1L);
        when(liquidacionRepository.existsByCodigoLiquidacion(any())).thenReturn(false);
        when(liquidacionRepository.save(any(LiquidacionFinanciera.class))).thenAnswer(inv -> inv.getArgument(0));

        LiquidacionFinancieraRequestDTO dto = LiquidacionFinancieraRequestDTO.builder()
                .idExpediente(20)
                .honorariosAgencia(new BigDecimal("500.00"))
                .aplicaDetraccion(true)
                .build();

        // 500 + 90 = 590 < 700
        LiquidacionFinancieraResponseDTO res = service.emitir(dto);

        assertThat(res.getTotalGeneralPen()).isEqualByComparingTo("590.00");
        assertThat(res.getMontoDetraccion()).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("emitir duplicada para el mismo expediente lanza BadRequestException")
    void emitir_duplicadaParaExpediente_lanzaBadRequest() {
        Expediente exp = crearExpediente(20, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        when(expedienteRepository.findById(20)).thenReturn(Optional.of(exp));
        when(liquidacionRepository.existsByExpediente_IdExpediente(20)).thenReturn(true);

        LiquidacionFinancieraRequestDTO dto = LiquidacionFinancieraRequestDTO.builder().idExpediente(20).build();

        assertThatThrownBy(() -> service.emitir(dto))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Ya existe una liquidación");
    }

    @Test
    @DisplayName("actualizar en estado PAGADO o ANULADO lanza BadRequestException")
    void actualizar_estadoPagadoOAnulado_lanzaBadRequest() {
        when(liquidacionRepository.findById(1)).thenReturn(Optional.of(crearLiquidacion(1, "PAGADO")));
        when(liquidacionRepository.findById(2)).thenReturn(Optional.of(crearLiquidacion(2, "ANULADO")));

        assertThatThrownBy(() -> service.actualizar(1, new LiquidacionFinancieraRequestDTO()))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.actualizar(2, new LiquidacionFinancieraRequestDTO()))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("actualizar en estado PENDIENTE recalcula importes y usa fallback si TC <= 0")
    void actualizar_pendienteConTcNegativo_recalculaConFallback() {
        LiquidacionFinanciera lf = crearLiquidacion(1, "PENDIENTE");
        when(liquidacionRepository.findById(1)).thenReturn(Optional.of(lf));
        when(liquidacionRepository.save(any(LiquidacionFinanciera.class))).thenAnswer(inv -> inv.getArgument(0));

        LiquidacionFinancieraRequestDTO dto = LiquidacionFinancieraRequestDTO.builder()
                .honorariosAgencia(new BigDecimal("100.00"))
                .gastosAlmacenPuerto(BigDecimal.ZERO)
                .fleteTransporteLocal(BigDecimal.ZERO)
                .totalTributosSunat(BigDecimal.ZERO)
                .tipoCambio(new BigDecimal("-1.00"))
                .build();

        LiquidacionFinancieraResponseDTO res = service.actualizar(1, dto);

        assertThat(res.getSubtotalImponible()).isEqualByComparingTo("100.00");
        assertThat(res.getIgvMonto()).isEqualByComparingTo("18.00");
        assertThat(res.getTotalGeneralPen()).isEqualByComparingTo("118.00");
        assertThat(res.getTotalGeneralUsd()).isEqualByComparingTo("31.47");
        assertThat(res.getMontoDetraccion()).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("registrarPago en estado PENDIENTE normaliza campos, enriquece catálogo y emite factura automática")
    void registrarPago_pendiente_pagaYEmiteFactura() {
        LiquidacionFinanciera lf = crearLiquidacion(1, "PENDIENTE");
        when(liquidacionRepository.findById(1)).thenReturn(Optional.of(lf));
        when(liquidacionRepository.save(any(LiquidacionFinanciera.class))).thenAnswer(inv -> inv.getArgument(0));

        LiquidacionPagoDTO dto = LiquidacionPagoDTO.builder()
                .metodoPago(" transferencia ")
                .bancoDestino(" bcp ")
                .numeroOperacion(" OP-998877 ")
                .numeroFactura("F001-000555")
                .build();

        LiquidacionFinancieraResponseDTO res = service.registrarPago(1, dto);

        assertThat(res.getEstadoPago()).isEqualTo("PAGADO");
        assertThat(res.getMetodoPago()).isEqualTo("TRANSFERENCIA");
        assertThat(res.getBancoDestino()).isEqualTo("BCP");
        assertThat(res.getNumeroOperacion()).isEqualTo("OP-998877");
        verify(catalogoResolucionService).enriquecerLiquidacion(lf);
        verify(comprobanteFacturaService).emitirAutomaticoPorLiquidacion(eq(lf), isNull());
    }

    @Test
    @DisplayName("registrarPago en estado PAGADO o ANULADO lanza BadRequestException")
    void registrarPago_pagadoOAnulado_lanzaBadRequest() {
        when(liquidacionRepository.findById(1)).thenReturn(Optional.of(crearLiquidacion(1, "PAGADO")));
        when(liquidacionRepository.findById(2)).thenReturn(Optional.of(crearLiquidacion(2, "ANULADO")));

        LiquidacionPagoDTO dto = LiquidacionPagoDTO.builder().metodoPago("BCP").numeroOperacion("123").build();

        assertThatThrownBy(() -> service.registrarPago(1, dto)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.registrarPago(2, dto)).isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("anular cambia estado de pago a ANULADO y audita")
    void anular_existente_marcaAnulado() {
        LiquidacionFinanciera lf = crearLiquidacion(1, "PENDIENTE");
        when(liquidacionRepository.findById(1)).thenReturn(Optional.of(lf));

        service.anular(1);

        ArgumentCaptor<LiquidacionFinanciera> captor = ArgumentCaptor.forClass(LiquidacionFinanciera.class);
        verify(liquidacionRepository).save(captor.capture());
        assertThat(captor.getValue().getEstadoPago()).isEqualTo("ANULADO");
    }

    @Test
    @DisplayName("obtenerMetricas consolida cobrado, por cobrar, tributos, detracciones y contadores")
    void obtenerMetricas_variosEstados_consolidaTotales() {
        LiquidacionFinanciera pagada = crearLiquidacion(1, "PAGADO");
        LiquidacionFinanciera pendiente = crearLiquidacion(2, "PENDIENTE");
        LiquidacionFinanciera conciliacion = crearLiquidacion(3, "EN_CONCILIACION");
        LiquidacionFinanciera anulada = crearLiquidacion(4, "ANULADO");

        when(liquidacionRepository.findAll()).thenReturn(List.of(pagada, pendiente, conciliacion, anulada));

        FinanzasMetricasResponseDTO metricas = service.obtenerMetricas();

        assertThat(metricas.getTotalLiquidaciones()).isEqualTo(4L);
        assertThat(metricas.getLiquidacionesPagadas()).isEqualTo(1L);
        assertThat(metricas.getLiquidacionesPendientes()).isEqualTo(2L);
        assertThat(metricas.getLiquidacionesAnuladas()).isEqualTo(1L);
        assertThat(metricas.getTotalCobradoPen()).isEqualByComparingTo("1208.00");
        assertThat(metricas.getCuentasPorCobrarPen()).isEqualByComparingTo("2416.00");
        assertThat(metricas.getTotalTributosSunatPen()).isEqualByComparingTo("1500.00");
        assertThat(metricas.getTipoCambioOficial()).isEqualByComparingTo("3.7500");
    }
}
