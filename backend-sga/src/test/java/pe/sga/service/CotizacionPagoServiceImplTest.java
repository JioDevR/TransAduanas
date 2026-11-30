package pe.sga.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import pe.sga.dto.request.CotizacionPagoRegistrarDTO;
import pe.sga.dto.request.CotizacionPagoValidarDTO;
import pe.sga.dto.response.ComprobanteFacturaResponseDTO;
import pe.sga.dto.response.CotizacionPagoResponseDTO;
import pe.sga.entity.Cliente;
import pe.sga.entity.ComprobanteFactura;
import pe.sga.entity.Cotizacion;
import pe.sga.entity.CotizacionPago;
import pe.sga.entity.DocumentoAdjunto;
import pe.sga.entity.NotificacionCliente;
import pe.sga.entity.Usuario;
import pe.sga.entity.enums.EstadoCotizacion;
import pe.sga.entity.enums.EstadoPagoCotizacion;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.entity.enums.TipoAbonoCotizacion;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.ComprobanteFacturaRepository;
import pe.sga.repository.CotizacionPagoRepository;
import pe.sga.repository.CotizacionRepository;
import pe.sga.repository.IDocumentoAdjuntoRepository;
import pe.sga.repository.NotificacionClienteRepository;
import pe.sga.repository.UsuarioRepository;
import pe.sga.service.impl.CatalogoResolucionService;
import pe.sga.service.impl.CotizacionPagoServiceImpl;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de CotizacionPagoServiceImpl")
class CotizacionPagoServiceImplTest {

    @Mock
    private CotizacionPagoRepository cotizacionPagoRepository;
    @Mock
    private CotizacionRepository cotizacionRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private IDocumentoAdjuntoRepository documentoRepository;
    @Mock
    private NotificacionClienteRepository notificacionClienteRepository;
    @Mock
    private IAuditoriaService auditoriaService;
    @Mock
    private IComprobanteFacturaService comprobanteFacturaService;
    @Mock
    private ComprobanteFacturaRepository comprobanteFacturaRepository;
    @Mock
    private CatalogoResolucionService catalogoResolucionService;

    @InjectMocks
    private CotizacionPagoServiceImpl pagoService;

    private Cliente cliente;
    private Usuario asesorComercial;
    private Usuario otroAsesor;
    private Usuario usuarioFinanzas;
    private Cotizacion cotizacionAprobada;

    @BeforeEach
    void setUp() {
        pagoService.setAuditoriaService(auditoriaService);
        pagoService.setComprobanteFacturaService(comprobanteFacturaService);
        pagoService.setComprobanteFacturaRepository(comprobanteFacturaRepository);
        pagoService.setCatalogoResolucionService(catalogoResolucionService);

        cliente = Cliente.builder()
                .idCliente(10)
                .numeroDocumento("20500100200")
                .razonSocial("Comercializadora Global S.A.C.")
                .build();

        asesorComercial = Usuario.builder()
                .idUsuario(5)
                .username("asesor1")
                .nombres("Elena")
                .apellidos("Vega")
                .rol(RolUsuario.AGENTE_COMERCIAL)
                .estadoActivo(true)
                .build();

        otroAsesor = Usuario.builder()
                .idUsuario(6)
                .username("asesor2")
                .nombres("Pedro")
                .apellidos("Soto")
                .rol(RolUsuario.AGENTE_COMERCIAL)
                .estadoActivo(true)
                .build();

        usuarioFinanzas = Usuario.builder()
                .idUsuario(9)
                .username("contador1")
                .nombres("Rosa")
                .apellidos("Mendoza")
                .rol(RolUsuario.CONTADOR)
                .estadoActivo(true)
                .build();

        cotizacionAprobada = Cotizacion.builder()
                .idCotizacion(100)
                .codigoCotizacion("COT-2026-0001")
                .cliente(cliente)
                .usuarioComercial(asesorComercial)
                .estado(EstadoCotizacion.APROBADA)
                .totalCotizado(new BigDecimal("1000.00"))
                .totalAbonado(BigDecimal.ZERO)
                .saldoPendiente(new BigDecimal("1000.00"))
                .estadoPago("SIN_PAGO")
                .build();
    }

    @Test
    @DisplayName("registrarPago en USD calcula equivalente PEN con tipo de cambio por defecto y actualiza cotización")
    void registrarPago_enUsdConTipoCambioNulo_registraConTipoCambioPorDefecto() {
        String prefix = "PAG-COT-" + LocalDate.now().getYear() + "-";
        DocumentoAdjunto voucher = DocumentoAdjunto.builder()
                .idDocumento(77)
                .nombreOriginal("voucher.pdf")
                .build();

        CotizacionPagoRegistrarDTO dto = CotizacionPagoRegistrarDTO.builder()
                .idCotizacion(100)
                .tipoAbono(TipoAbonoCotizacion.ADELANTO)
                .montoAbonado(new BigDecimal("400.00"))
                .moneda("usd")
                .tipoCambio(null)
                .metodoPago("TRANSFERENCIA")
                .bancoOrigen("BCP")
                .bancoDestino("BBVA_RECAUDO")
                .numeroOperacion("OP-12345")
                .fechaOperacion(LocalDate.of(2026, 6, 1))
                .idDocumentoComprobante(77)
                .build();

        when(cotizacionRepository.findById(100)).thenReturn(Optional.of(cotizacionAprobada));
        when(usuarioRepository.findById(5)).thenReturn(Optional.of(asesorComercial));
        when(documentoRepository.findById(77)).thenReturn(Optional.of(voucher));
        when(cotizacionPagoRepository.findUltimoPagoPorPrefijo(prefix))
                .thenReturn(Optional.of(CotizacionPago.builder().codigoPago(prefix + "0003").build()));
        when(cotizacionPagoRepository.existsByCodigoPago(prefix + "0004")).thenReturn(false);
        when(cotizacionPagoRepository.save(any(CotizacionPago.class))).thenAnswer(inv -> {
            CotizacionPago p = inv.getArgument(0);
            p.setIdPago(301);
            return p;
        });

        CotizacionPagoResponseDTO resultado = pagoService.registrarPago(dto, 5);

        assertThat(resultado.getIdPago()).isEqualTo(301);
        assertThat(resultado.getCodigoPago()).isEqualTo(prefix + "0004");
        assertThat(resultado.getMoneda()).isEqualTo("USD");
        assertThat(resultado.getTipoCambio()).isEqualByComparingTo("3.7500");
        assertThat(resultado.getMontoEquivalentePen()).isEqualByComparingTo("1500.00");
        assertThat(resultado.getEstadoPago()).isEqualTo(EstadoPagoCotizacion.PENDIENTE_REVISION);
        assertThat(resultado.getDocumentoComprobanteUrl()).isEqualTo("/api/v1/documentos/77/preview");

        assertThat(cotizacionAprobada.getEstadoPago()).isEqualTo("PENDIENTE_REVISION");
        verify(cotizacionRepository).save(cotizacionAprobada);
        verify(catalogoResolucionService).enriquecerPagoCotizacion(any(CotizacionPago.class));
        verify(auditoriaService).registrar(eq("COMERCIAL"), eq("REGISTRAR_PAGO_COTIZACION"),
                eq("COTIZACION_PAGO"), eq("301"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("registrarPago en PEN conserva montoAbonado como equivalente PEN y respeta ADELANTO_APROBADO")
    void registrarPago_enPenConAdelantoPrevio_mantieneEstadoPagoCotizacion() {
        cotizacionAprobada.setEstadoPago("ADELANTO_APROBADO");
        String prefix = "PAG-COT-" + LocalDate.now().getYear() + "-";

        CotizacionPagoRegistrarDTO dto = CotizacionPagoRegistrarDTO.builder()
                .idCotizacion(100)
                .tipoAbono(TipoAbonoCotizacion.PAGO_TOTAL)
                .montoAbonado(new BigDecimal("1875.00"))
                .moneda("PEN")
                .tipoCambio(new BigDecimal("3.7500"))
                .metodoPago("DEPOSITO")
                .bancoDestino("BCP")
                .numeroOperacion("OP-999")
                .fechaOperacion(LocalDate.now())
                .build();

        when(cotizacionRepository.findById(100)).thenReturn(Optional.of(cotizacionAprobada));
        when(usuarioRepository.findFirstByOrderByIdUsuarioAsc()).thenReturn(Optional.of(usuarioFinanzas));
        when(cotizacionPagoRepository.findUltimoPagoPorPrefijo(prefix)).thenReturn(Optional.empty());
        when(cotizacionPagoRepository.count()).thenReturn(0L);
        when(cotizacionPagoRepository.existsByCodigoPago(prefix + "0001")).thenReturn(false);
        when(cotizacionPagoRepository.save(any(CotizacionPago.class))).thenAnswer(inv -> {
            CotizacionPago p = inv.getArgument(0);
            p.setIdPago(302);
            return p;
        });

        CotizacionPagoResponseDTO resultado = pagoService.registrarPago(dto, null);

        assertThat(resultado.getMoneda()).isEqualTo("PEN");
        assertThat(resultado.getMontoEquivalentePen()).isEqualByComparingTo("1875.00");
        assertThat(cotizacionAprobada.getEstadoPago()).isEqualTo("ADELANTO_APROBADO");
        verify(cotizacionRepository, never()).save(any());
    }

    @Test
    @DisplayName("registrarPago para cotización no aprobada lanza BadRequestException")
    void registrarPago_cotizacionNoAprobada_lanzaBadRequestException() {
        cotizacionAprobada.setEstado(EstadoCotizacion.PENDIENTE);
        CotizacionPagoRegistrarDTO dto = CotizacionPagoRegistrarDTO.builder().idCotizacion(100).build();
        when(cotizacionRepository.findById(100)).thenReturn(Optional.of(cotizacionAprobada));

        assertThatThrownBy(() -> pagoService.registrarPago(dto, 5))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("APROBADAS");
    }

    @Test
    @DisplayName("registrarPago por AGENTE_COMERCIAL sobre cotización ajena lanza AccessDeniedException")
    void registrarPago_agenteComercialAjeno_lanzaAccessDeniedException() {
        CotizacionPagoRegistrarDTO dto = CotizacionPagoRegistrarDTO.builder().idCotizacion(100).build();
        when(cotizacionRepository.findById(100)).thenReturn(Optional.of(cotizacionAprobada));
        when(usuarioRepository.findById(6)).thenReturn(Optional.of(otroAsesor));

        assertThatThrownBy(() -> pagoService.registrarPago(dto, 6))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("listarPorCotizacion valida propiedad comercial y mapea factura emitida")
    void listarPorCotizacion_propietario_retornaPagosConFactura() {
        CotizacionPago pago = CotizacionPago.builder()
                .idPago(50)
                .cotizacion(cotizacionAprobada)
                .codigoPago("PAG-COT-2026-0001")
                .montoAbonado(new BigDecimal("400.00"))
                .moneda("USD")
                .estadoPago(EstadoPagoCotizacion.APROBADO)
                .build();
        ComprobanteFactura factura = ComprobanteFactura.builder()
                .idComprobante(900)
                .numeroCompleto("F001-00000123")
                .build();

        when(cotizacionRepository.findById(100)).thenReturn(Optional.of(cotizacionAprobada));
        when(cotizacionPagoRepository.findByCotizacion_IdCotizacionOrderByFechaRegistroDesc(100))
                .thenReturn(List.of(pago));
        when(comprobanteFacturaRepository.findFirstByPagoCotizacion_IdPagoAndEstadoOrderByIdComprobanteDesc(50, "EMITIDA"))
                .thenReturn(Optional.of(factura));

        List<CotizacionPagoResponseDTO> lista = pagoService.listarPorCotizacion(100, asesorComercial);

        assertThat(lista).hasSize(1);
        assertThat(lista.get(0).getIdComprobanteFactura()).isEqualTo(900);
        assertThat(lista.get(0).getNumeroFacturaEmitida()).isEqualTo("F001-00000123");
    }

    @Test
    @DisplayName("listarPorCotizacion por asesor ajeno lanza AccessDeniedException")
    void listarPorCotizacion_asesorAjeno_lanzaAccessDeniedException() {
        when(cotizacionRepository.findById(100)).thenReturn(Optional.of(cotizacionAprobada));

        assertThatThrownBy(() -> pagoService.listarPorCotizacion(100, otroAsesor))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("listarPorEstado y listarTodos retornan listas mapeadas")
    void listarPorEstadoYListarTodos_conResultados_retornanDtos() {
        CotizacionPago pago = CotizacionPago.builder()
                .idPago(51)
                .cotizacion(cotizacionAprobada)
                .codigoPago("PAG-COT-2026-0002")
                .estadoPago(EstadoPagoCotizacion.PENDIENTE_REVISION)
                .build();
        when(cotizacionPagoRepository.findByEstadoPagoOrderByFechaRegistroDesc(EstadoPagoCotizacion.PENDIENTE_REVISION))
                .thenReturn(List.of(pago));
        when(cotizacionPagoRepository.findAllByOrderByFechaRegistroDesc())
                .thenReturn(List.of(pago));

        assertThat(pagoService.listarPorEstado(EstadoPagoCotizacion.PENDIENTE_REVISION)).hasSize(1);
        assertThat(pagoService.listarTodos()).hasSize(1);
    }

    @Test
    @DisplayName("validarPago con APROBAR recalcula saldo USD+PEN, emite factura y notifica al cliente")
    void validarPago_aprobarConPagosMixtosUsdYPen_recalculaTotalYEmiteFactura() {
        CotizacionPago pagoActual = CotizacionPago.builder()
                .idPago(60)
                .cotizacion(cotizacionAprobada)
                .codigoPago("PAG-COT-2026-0010")
                .montoAbonado(new BigDecimal("1875.00"))
                .moneda("PEN")
                .tipoCambio(new BigDecimal("3.7500"))
                .numeroOperacion("OP-PEN-01")
                .estadoPago(EstadoPagoCotizacion.PENDIENTE_REVISION)
                .build();

        CotizacionPago pagoPrevioUsd = CotizacionPago.builder()
                .idPago(59)
                .cotizacion(cotizacionAprobada)
                .montoAbonado(new BigDecimal("500.00"))
                .moneda("USD")
                .estadoPago(EstadoPagoCotizacion.APROBADO)
                .build();

        CotizacionPagoValidarDTO dto = CotizacionPagoValidarDTO.builder()
                .accion("aprobar")
                .observacionFinanzas("Abono verificado en extracto")
                .build();

        ComprobanteFacturaResponseDTO facturaEmitida = ComprobanteFacturaResponseDTO.builder()
                .idComprobante(88)
                .numeroCompleto("F001-00000088")
                .build();

        when(cotizacionPagoRepository.findById(60)).thenReturn(Optional.of(pagoActual));
        when(usuarioRepository.findById(9)).thenReturn(Optional.of(usuarioFinanzas));
        when(cotizacionPagoRepository.save(any(CotizacionPago.class))).thenAnswer(inv -> inv.getArgument(0));
        when(cotizacionPagoRepository.findByCotizacion_IdCotizacionOrderByFechaRegistroDesc(100))
                .thenReturn(List.of(pagoActual, pagoPrevioUsd));
        when(comprobanteFacturaService.emitirAutomaticoPorAbono(pagoActual, usuarioFinanzas))
                .thenReturn(facturaEmitida);

        CotizacionPagoResponseDTO resultado = pagoService.validarPago(60, dto, 9);

        assertThat(resultado.getEstadoPago()).isEqualTo(EstadoPagoCotizacion.APROBADO);
        assertThat(cotizacionAprobada.getTotalAbonado()).isEqualByComparingTo("1000.00");
        assertThat(cotizacionAprobada.getSaldoPendiente()).isEqualByComparingTo("0.00");
        assertThat(cotizacionAprobada.getEstadoPago()).isEqualTo("PAGADO_TOTAL");

        verify(cotizacionRepository).save(cotizacionAprobada);
        ArgumentCaptor<NotificacionCliente> notifCaptor = ArgumentCaptor.forClass(NotificacionCliente.class);
        verify(notificacionClienteRepository).save(notifCaptor.capture());
        assertThat(notifCaptor.getValue().getMensaje()).contains("F001-00000088");
        verify(auditoriaService).registrar(eq("FINANZAS"), eq("VALIDAR_PAGO_APROBADO"),
                eq("COTIZACION_PAGO"), eq("60"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("validarPago con OBSERVAR actualiza estado a OBSERVADO y usa motivo por defecto si está vacío")
    void validarPago_observarSinMotivo_marcaObservadoYNotifica() {
        CotizacionPago pago = CotizacionPago.builder()
                .idPago(61)
                .cotizacion(cotizacionAprobada)
                .codigoPago("PAG-COT-2026-0011")
                .montoAbonado(new BigDecimal("350.00"))
                .moneda("USD")
                .numeroOperacion("OP-OBS-1")
                .estadoPago(EstadoPagoCotizacion.PENDIENTE_REVISION)
                .build();

        CotizacionPagoValidarDTO dto = CotizacionPagoValidarDTO.builder()
                .accion("OBSERVAR")
                .observacionFinanzas("  ")
                .build();

        when(cotizacionPagoRepository.findById(61)).thenReturn(Optional.of(pago));
        when(usuarioRepository.findFirstByRolInOrderByIdUsuarioAsc(List.of(RolUsuario.CONTADOR, RolUsuario.ADMINISTRADOR_TI)))
                .thenReturn(Optional.of(usuarioFinanzas));
        when(cotizacionPagoRepository.findByCotizacion_IdCotizacionOrderByFechaRegistroDesc(100))
                .thenReturn(List.of(pago));

        CotizacionPagoResponseDTO resultado = pagoService.validarPago(61, dto, null);

        assertThat(resultado.getEstadoPago()).isEqualTo(EstadoPagoCotizacion.OBSERVADO);
        assertThat(cotizacionAprobada.getEstadoPago()).isEqualTo("OBSERVADO");
        ArgumentCaptor<NotificacionCliente> notifCaptor = ArgumentCaptor.forClass(NotificacionCliente.class);
        verify(notificacionClienteRepository).save(notifCaptor.capture());
        assertThat(notifCaptor.getValue().getMensaje()).contains("extractos bancarios");
    }

    @Test
    @DisplayName("validarPago con RECHAZAR marca pago rechazado y deja cotización en SIN_PAGO si no hay otros")
    void validarPago_rechazarSinOtrosPagos_marcaRechazadoYSinPago() {
        CotizacionPago pago = CotizacionPago.builder()
                .idPago(62)
                .cotizacion(cotizacionAprobada)
                .codigoPago("PAG-COT-2026-0012")
                .montoAbonado(new BigDecimal("350.00"))
                .moneda("USD")
                .numeroOperacion("OP-REJ-1")
                .estadoPago(EstadoPagoCotizacion.PENDIENTE_REVISION)
                .build();

        CotizacionPagoValidarDTO dto = CotizacionPagoValidarDTO.builder()
                .accion("RECHAZAR")
                .observacionFinanzas("Voucher ilegible")
                .build();

        when(cotizacionPagoRepository.findById(62)).thenReturn(Optional.of(pago));
        when(usuarioRepository.findById(9)).thenReturn(Optional.of(usuarioFinanzas));
        when(cotizacionPagoRepository.findByCotizacion_IdCotizacionOrderByFechaRegistroDesc(100))
                .thenReturn(List.of(pago));

        CotizacionPagoResponseDTO resultado = pagoService.validarPago(62, dto, 9);

        assertThat(resultado.getEstadoPago()).isEqualTo(EstadoPagoCotizacion.RECHAZADO);
        assertThat(cotizacionAprobada.getEstadoPago()).isEqualTo("SIN_PAGO");
        verify(notificacionClienteRepository).save(any(NotificacionCliente.class));
    }

    @Test
    @DisplayName("validarPago con acción inválida lanza BadRequestException")
    void validarPago_accionInvalida_lanzaBadRequestException() {
        CotizacionPago pago = CotizacionPago.builder()
                .idPago(63)
                .cotizacion(cotizacionAprobada)
                .build();

        when(cotizacionPagoRepository.findById(63)).thenReturn(Optional.of(pago));
        when(usuarioRepository.findById(9)).thenReturn(Optional.of(usuarioFinanzas));

        CotizacionPagoValidarDTO dto = CotizacionPagoValidarDTO.builder().accion("INVALIDA").build();

        assertThatThrownBy(() -> pagoService.validarPago(63, dto, 9))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Acción no válida");
    }

    @Test
    @DisplayName("validarPago sin usuario finanzas disponible lanza ResourceNotFoundException")
    void validarPago_sinUsuarioFinanzas_lanzaResourceNotFoundException() {
        CotizacionPago pago = CotizacionPago.builder().idPago(64).cotizacion(cotizacionAprobada).build();
        when(cotizacionPagoRepository.findById(64)).thenReturn(Optional.of(pago));
        when(usuarioRepository.findFirstByRolInOrderByIdUsuarioAsc(any())).thenReturn(Optional.empty());
        when(usuarioRepository.findFirstByOrderByIdUsuarioAsc()).thenReturn(Optional.empty());

        CotizacionPagoValidarDTO dto = CotizacionPagoValidarDTO.builder().accion("APROBAR").build();

        assertThatThrownBy(() -> pagoService.validarPago(64, dto, null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("buscarPorId retorna el pago o lanza ResourceNotFoundException si no existe")
    void buscarPorId_noEncontrado_lanzaResourceNotFoundException() {
        when(cotizacionPagoRepository.findById(999)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> pagoService.buscarPorId(999))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("999");
    }
}
