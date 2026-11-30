package pe.sga.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.sga.dto.request.ControlAlmacenRequestDTO;
import pe.sga.dto.request.ControlAlmacenSalidaDTO;
import pe.sga.dto.response.ControlAlmacenResponseDTO;
import pe.sga.entity.Cliente;
import pe.sga.entity.ControlAlmacen;
import pe.sga.entity.Expediente;
import pe.sga.entity.enums.CanalSunat;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.ControlAlmacenRepository;
import pe.sga.repository.ExpedienteRepository;
import pe.sga.service.impl.ControlAlmacenServiceImpl;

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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de ControlAlmacenServiceImpl")
class ControlAlmacenServiceImplTest {

    @Mock
    private ControlAlmacenRepository controlAlmacenRepository;
    @Mock
    private ExpedienteRepository expedienteRepository;
    @Mock
    private IAuditoriaService auditoriaService;

    private ControlAlmacenServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ControlAlmacenServiceImpl(controlAlmacenRepository, expedienteRepository);
        service.setAuditoriaService(auditoriaService);
    }

    private Expediente crearExpediente(Integer id, CanalSunat canal) {
        return Expediente.builder()
                .idExpediente(id)
                .codigoExpediente("EXP-2026-0001")
                .numeroDam("118-2026-10-001122")
                .canalSunat(canal)
                .cliente(Cliente.builder().idCliente(1).razonSocial("Logística Global S.A.C.").build())
                .build();
    }

    private ControlAlmacen crearControl(Integer id, String estado, LocalDateTime ingreso, LocalDate limite) {
        return ControlAlmacen.builder()
                .idControlAlmacen(id)
                .expediente(crearExpediente(10, CanalSunat.VERDE))
                .depositoTemporal("DP World Callao")
                .ubicacionBahia("Bahía A-12")
                .tipoIngreso("DIRECTO_VERDE")
                .finalidadAlmacenaje("INGRESO_IMPORTACION")
                .fechaIngreso(ingreso)
                .diasLibresAlmacen(15)
                .fechaLimiteRetiro(limite)
                .cantidadBultos(30)
                .pesoBrutoKg(new BigDecimal("1250.50"))
                .precintoConforme(true)
                .autorizadoMovimiento(false)
                .estadoAlmacen(estado)
                .build();
    }

    @Test
    @DisplayName("listarTodos con soloActivos true filtra anulados y con false consulta todos")
    void listarTodos_soloActivosTrueYFalse_invocaConsultaCorrecta() {
        ControlAlmacen ca = crearControl(1, "EN_CUSTODIA", LocalDateTime.now(), LocalDate.now().plusDays(10));
        when(controlAlmacenRepository.findByEstadoAlmacenNot("ANULADO")).thenReturn(List.of(ca));
        when(controlAlmacenRepository.findAll()).thenReturn(List.of(ca));

        List<ControlAlmacenResponseDTO> activos = service.listarTodos(true);
        List<ControlAlmacenResponseDTO> todos = service.listarTodos(false);

        assertThat(activos).hasSize(1);
        assertThat(activos.get(0).getDiasRestantes()).isEqualTo(10L);
        assertThat(todos).hasSize(1);
        verify(controlAlmacenRepository).findByEstadoAlmacenNot("ANULADO");
        verify(controlAlmacenRepository).findAll();
    }

    @Test
    @DisplayName("listarPorDeposito delega búsqueda case-insensitive por depósito temporal")
    void listarPorDeposito_nombreDeposito_retornaListaMapeada() {
        ControlAlmacen ca = crearControl(1, "EN_CUSTODIA", LocalDateTime.now(), LocalDate.now().plusDays(5));
        when(controlAlmacenRepository.findByDepositoTemporalIgnoreCase("ransa")).thenReturn(List.of(ca));

        List<ControlAlmacenResponseDTO> res = service.listarPorDeposito("ransa");

        assertThat(res).hasSize(1);
        assertThat(res.get(0).getClienteRazonSocial()).isEqualTo("Logística Global S.A.C.");
    }

    @Test
    @DisplayName("buscarPorId y buscarPorExpediente inexistentes lanzan ResourceNotFoundException")
    void buscar_inexistentes_lanzanResourceNotFound() {
        when(controlAlmacenRepository.findById(99)).thenReturn(Optional.empty());
        when(controlAlmacenRepository.findByExpediente_IdExpediente(88)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.buscarPorId(99)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.buscarPorExpediente(88)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("registrarIngreso con tipoIngreso nulo deduce DIRECTO_VERDE para canal VERDE y POST_INSPECCION para otros")
    void registrarIngreso_tipoIngresoNulo_deduceSegunCanalSunat() {
        Expediente expVerde = crearExpediente(10, CanalSunat.VERDE);
        when(expedienteRepository.findById(10)).thenReturn(Optional.of(expVerde));
        when(controlAlmacenRepository.existsByExpediente_IdExpediente(10)).thenReturn(false);
        when(controlAlmacenRepository.save(any(ControlAlmacen.class))).thenAnswer(inv -> {
            ControlAlmacen ca = inv.getArgument(0);
            ca.setIdControlAlmacen(5);
            return ca;
        });

        ControlAlmacenRequestDTO dtoVerde = ControlAlmacenRequestDTO.builder()
                .idExpediente(10)
                .depositoTemporal(" APM Terminals ")
                .ubicacionBahia(null)
                .tipoIngreso(null)
                .finalidadAlmacenaje(null)
                .diasLibresAlmacen(null)
                .cantidadBultos(null)
                .pesoBrutoKg(null)
                .precintoConforme(null)
                .build();

        ControlAlmacenResponseDTO resVerde = service.registrarIngreso(dtoVerde);

        assertThat(resVerde.getTipoIngreso()).isEqualTo("DIRECTO_VERDE");
        assertThat(resVerde.getDepositoTemporal()).isEqualTo("APM Terminals");
        assertThat(resVerde.getUbicacionBahia()).isEqualTo("Patio General");
        assertThat(resVerde.getDiasLibresAlmacen()).isEqualTo(15);
        assertThat(resVerde.getCantidadBultos()).isEqualTo(0);
        assertThat(resVerde.getEstadoAlmacen()).isEqualTo("EN_CUSTODIA");
        assertThat(resVerde.getAutorizadoMovimiento()).isFalse();

        Expediente expRojo = crearExpediente(11, CanalSunat.ROJO);
        when(expedienteRepository.findById(11)).thenReturn(Optional.of(expRojo));
        when(controlAlmacenRepository.existsByExpediente_IdExpediente(11)).thenReturn(false);

        ControlAlmacenRequestDTO dtoRojo = ControlAlmacenRequestDTO.builder()
                .idExpediente(11)
                .depositoTemporal("RANSA")
                .tipoIngreso("   ")
                .cantidadBultos(65)
                .pesoBrutoKg(new BigDecimal("2500.00"))
                .ticketPesajeVgm(" VGM-777 ")
                .build();

        ControlAlmacenResponseDTO resRojo = service.registrarIngreso(dtoRojo);

        assertThat(resRojo.getTipoIngreso()).isEqualTo("POST_INSPECCION");
        assertThat(resRojo.getTicketPesajeVgm()).isEqualTo("VGM-777");
        assertThat(resRojo.getCantidadBultos()).isEqualTo(65);
    }

    @Test
    @DisplayName("registrarIngreso con expediente inexistente o duplicado lanza excepción")
    void registrarIngreso_expedienteInexistenteODuplicado_lanzaExcepcion() {
        when(expedienteRepository.findById(404)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.registrarIngreso(
                ControlAlmacenRequestDTO.builder().idExpediente(404).depositoTemporal("A").build()))
                .isInstanceOf(ResourceNotFoundException.class);

        when(expedienteRepository.findById(10)).thenReturn(Optional.of(crearExpediente(10, CanalSunat.VERDE)));
        when(controlAlmacenRepository.existsByExpediente_IdExpediente(10)).thenReturn(true);
        assertThatThrownBy(() -> service.registrarIngreso(
                ControlAlmacenRequestDTO.builder().idExpediente(10).depositoTemporal("A").build()))
                .isInstanceOf(BadRequestException.class);
        verify(controlAlmacenRepository, never()).save(any());
    }

    @Test
    @DisplayName("actualizar registro en estado DESPACHADO o ANULADO lanza BadRequestException")
    void actualizar_despachadoOAnulado_lanzaBadRequest() {
        LocalDateTime ahora = LocalDateTime.now();
        when(controlAlmacenRepository.findById(1)).thenReturn(Optional.of(crearControl(1, "DESPACHADO", ahora, LocalDate.now())));
        when(controlAlmacenRepository.findById(2)).thenReturn(Optional.of(crearControl(2, "ANULADO", ahora, LocalDate.now())));

        assertThatThrownBy(() -> service.actualizar(1, new ControlAlmacenRequestDTO()))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.actualizar(2, new ControlAlmacenRequestDTO()))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("actualizar en estado EN_CUSTODIA recalcula fechaLimiteRetiro al cambiar diasLibresAlmacen")
    void actualizar_enCustodia_actualizaCamposYRecalculaFechaLimite() {
        LocalDateTime ingreso = LocalDateTime.of(2026, 11, 1, 9, 0);
        ControlAlmacen ca = crearControl(1, "EN_CUSTODIA", ingreso, LocalDate.of(2026, 11, 16));
        when(controlAlmacenRepository.findById(1)).thenReturn(Optional.of(ca));
        when(controlAlmacenRepository.save(any(ControlAlmacen.class))).thenAnswer(inv -> inv.getArgument(0));

        ControlAlmacenRequestDTO dto = ControlAlmacenRequestDTO.builder()
                .depositoTemporal(" Neptunia ")
                .diasLibresAlmacen(20)
                .cantidadBultos(55)
                .precintoConforme(false)
                .observaciones("Reestiba completada")
                .build();

        ControlAlmacenResponseDTO res = service.actualizar(1, dto);

        assertThat(res.getDepositoTemporal()).isEqualTo("Neptunia");
        assertThat(res.getFechaLimiteRetiro()).isEqualTo(LocalDate.of(2026, 11, 21));
        assertThat(res.getCantidadBultos()).isEqualTo(55);
        assertThat(res.getPrecintoConforme()).isFalse();
        verify(auditoriaService).registrar(eq("ALMACEN"), eq("ACTUALIZAR_ALMACEN"), eq("CONTROL_ALMACEN"),
                eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("autorizarSalida marca autorizadoMovimiento true, estado DESPACHADO y fechaSalida")
    void autorizarSalida_existente_cambiaADespachado() {
        ControlAlmacen ca = crearControl(1, "EN_CUSTODIA", LocalDateTime.now().minusDays(2), LocalDate.now().plusDays(13));
        LocalDateTime salida = LocalDateTime.of(2026, 11, 28, 16, 0);
        when(controlAlmacenRepository.findById(1)).thenReturn(Optional.of(ca));
        when(controlAlmacenRepository.save(any(ControlAlmacen.class))).thenAnswer(inv -> inv.getArgument(0));

        ControlAlmacenResponseDTO res = service.autorizarSalida(1, ControlAlmacenSalidaDTO.builder()
                .fechaSalida(salida)
                .observaciones("Retiro autorizado por supervisor")
                .build());

        assertThat(res.getAutorizadoMovimiento()).isTrue();
        assertThat(res.getEstadoAlmacen()).isEqualTo("DESPACHADO");
        assertThat(res.getFechaSalida()).isEqualTo(salida);
        assertThat(res.getObservaciones()).isEqualTo("Retiro autorizado por supervisor");
    }

    @Test
    @DisplayName("autorizarSalida sobre registro ANULADO o DESPACHADO lanza BadRequestException")
    void autorizarSalida_registroAnuladoODespachado_lanzaBadRequest() {
        LocalDateTime ahora = LocalDateTime.now();
        when(controlAlmacenRepository.findById(1)).thenReturn(Optional.of(crearControl(1, "DESPACHADO", ahora, LocalDate.now())));
        when(controlAlmacenRepository.findById(2)).thenReturn(Optional.of(crearControl(2, "ANULADO", ahora, LocalDate.now())));

        assertThatThrownBy(() -> service.autorizarSalida(1, new ControlAlmacenSalidaDTO()))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.autorizarSalida(2, new ControlAlmacenSalidaDTO()))
                .isInstanceOf(BadRequestException.class);
        verify(controlAlmacenRepository, never()).save(any());
    }

    @Test
    @DisplayName("anular marca estadoAlmacen como ANULADO y audita")
    void anular_existente_marcaAnulado() {
        ControlAlmacen ca = crearControl(1, "EN_CUSTODIA", LocalDateTime.now(), LocalDate.now().plusDays(10));
        when(controlAlmacenRepository.findById(1)).thenReturn(Optional.of(ca));

        service.anular(1);

        ArgumentCaptor<ControlAlmacen> captor = ArgumentCaptor.forClass(ControlAlmacen.class);
        verify(controlAlmacenRepository).save(captor.capture());
        assertThat(captor.getValue().getEstadoAlmacen()).isEqualTo("ANULADO");
        verify(auditoriaService).registrar(eq("ALMACEN"), eq("ANULAR_ALMACEN"), eq("CONTROL_ALMACEN"),
                eq("1"), anyString(), eq("EXITO"));
    }
}
