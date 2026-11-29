package pe.sga.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.sga.dto.request.ExpedienteActualizarDTO;
import pe.sga.dto.request.ExpedienteArriboDestinoDTO;
import pe.sga.dto.request.ExpedienteAsignarAgenteDTO;
import pe.sga.dto.request.ExpedienteCanalDTO;
import pe.sga.dto.request.ExpedienteCerrarDTO;
import pe.sga.dto.request.ExpedienteCrearDTO;
import pe.sga.dto.request.ExpedienteCuadrillaCitaDTO;
import pe.sga.dto.request.ExpedienteDiligenciaDTO;
import pe.sga.dto.request.ExpedienteEmbarqueExportacionDTO;
import pe.sga.dto.request.ExpedienteEventoRequestDTO;
import pe.sga.dto.request.ExpedienteInformeConformidadDTO;
import pe.sga.dto.request.ExpedienteIngresoOrigenDTO;
import pe.sga.dto.request.ExpedienteLevanteDTO;
import pe.sga.dto.request.ExpedienteRecepcionExteriorDTO;
import pe.sga.dto.request.ExpedienteRecojoExportacionDTO;
import pe.sga.dto.request.ExpedienteRetiroDirectoDTO;
import pe.sga.dto.request.ExpedienteSalidaOrigenDTO;
import pe.sga.dto.request.ExpedienteSolicitudTransporteDTO;
import pe.sga.dto.request.ExpedienteSunatSimuladoDTO;
import pe.sga.dto.response.ExpedienteResponseDTO;
import pe.sga.entity.CatalogoMercancia;
import pe.sga.entity.CatalogoPuerto;
import pe.sga.entity.CatalogoTipoCarga;
import pe.sga.entity.Cliente;
import pe.sga.entity.Cotizacion;
import pe.sga.entity.Expediente;
import pe.sga.entity.ExpedienteEvento;
import pe.sga.entity.NotificacionCliente;
import pe.sga.entity.Usuario;
import pe.sga.entity.enums.CanalSunat;
import pe.sga.entity.enums.EstadoCotizacion;
import pe.sga.entity.enums.EstadoExpediente;
import pe.sga.entity.enums.EstadoPagoCotizacion;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.CotizacionPagoRepository;
import pe.sga.repository.CotizacionRepository;
import pe.sga.repository.ExpedienteEventoRepository;
import pe.sga.repository.ExpedienteRepository;
import pe.sga.repository.NotificacionClienteRepository;
import pe.sga.repository.UsuarioRepository;
import pe.sga.service.impl.ExpedienteServiceImpl;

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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de ExpedienteServiceImpl")
class ExpedienteServiceImplTest {

    @Mock
    private ExpedienteRepository expedienteRepository;
    @Mock
    private CotizacionRepository cotizacionRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private CotizacionPagoRepository cotizacionPagoRepository;
    @Mock
    private NotificacionClienteRepository notificacionClienteRepository;
    @Mock
    private IAuditoriaService auditoriaService;
    @Mock
    private ExpedienteEventoRepository expedienteEventoRepository;

    private ExpedienteServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ExpedienteServiceImpl(
                expedienteRepository,
                cotizacionRepository,
                usuarioRepository,
                cotizacionPagoRepository,
                notificacionClienteRepository
        );
        service.setAuditoriaService(auditoriaService);
        service.setExpedienteEventoRepository(expedienteEventoRepository);
    }

    private Cliente crearCliente() {
        return Cliente.builder()
                .idCliente(10)
                .tipoDocumento("RUC")
                .numeroDocumento("20512345678")
                .razonSocial("Importadora Pacífico S.A.C.")
                .correoContacto("ops@pacifico.pe")
                .build();
    }

    private Usuario crearAgente(Integer id, String nombres, String apellidos) {
        return Usuario.builder()
                .idUsuario(id)
                .rol(RolUsuario.AGENTE_ADUANERO)
                .username("agente" + id)
                .nombres(nombres)
                .apellidos(apellidos)
                .correoInstitucional("agente" + id + "@sga.pe")
                .build();
    }

    private Cotizacion crearCotizacionBase(EstadoCotizacion estado, String estadoPago, String regimen) {
        return Cotizacion.builder()
                .idCotizacion(100)
                .codigoCotizacion("COT-2026-0001")
                .cliente(crearCliente())
                .mercancia(CatalogoMercancia.builder().idMercancia(1).codigo("8471.30").nombre("Laptops").build())
                .tipoCarga(CatalogoTipoCarga.builder().idTipoCarga(2).codigo("FCL-40").nombre("Contenedor 40").build())
                .puertoEnvio(CatalogoPuerto.builder().idPuerto(3).codigoPuerto("CNSHA").nombre("Shanghai").pais("China").tipo("MARITIMO").build())
                .puertoDestino(CatalogoPuerto.builder().idPuerto(4).codigoPuerto("PECLL").nombre("Callao").pais("Perú").tipo("MARITIMO").build())
                .regimenAduanero(regimen)
                .servicioTransporte(true)
                .destinoProvincia("Lima")
                .estado(estado)
                .estadoPago(estadoPago)
                .valorFob(new BigDecimal("10000.00"))
                .totalCotizado(new BigDecimal("12500.00"))
                .build();
    }

    private Expediente crearExpedienteBase(EstadoExpediente estado, CanalSunat canal) {
        return Expediente.builder()
                .idExpediente(50)
                .codigoExpediente("EXP-2026-0001")
                .cotizacion(crearCotizacionBase(EstadoCotizacion.APROBADA, "ADELANTO_APROBADO", "IMPORTACION_DEFINITIVA"))
                .cliente(crearCliente())
                .agenteAduanero(crearAgente(7, "Carlos", "Mendoza"))
                .canalSunat(canal)
                .estadoExpediente(estado)
                .transporteSolicitado(false)
                .build();
    }

    @Test
    @DisplayName("listarTodos con soloActivos true filtra expedientes anulados y mapea eventos")
    void listarTodos_soloActivosTrue_filtraAnuladosYMapeaEventos() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.EN_TRAMITE, CanalSunat.PENDIENTE);
        ExpedienteEvento evento = ExpedienteEvento.builder()
                .idEvento(1)
                .expediente(exp)
                .codigoEstado("EXPEDIENTE_CREADO")
                .titulo("Expediente Aperturado")
                .fechaEvento(LocalDateTime.now())
                .build();

        when(expedienteRepository.findByEstadoExpedienteNot(EstadoExpediente.ANULADO)).thenReturn(List.of(exp));
        when(expedienteEventoRepository.findByExpediente_IdExpedienteInOrderByFechaEventoAscIdEventoAsc(List.of(50)))
                .thenReturn(List.of(evento));

        List<ExpedienteResponseDTO> result = service.listarTodos(true);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getCodigoExpediente()).isEqualTo("EXP-2026-0001");
        assertThat(result.get(0).getEventos()).hasSize(1);
        verify(expedienteRepository).findByEstadoExpedienteNot(EstadoExpediente.ANULADO);
        verify(expedienteRepository, never()).findAll();
    }

    @Test
    @DisplayName("listarTodos con soloActivos false o nulo consulta todos los expedientes")
    void listarTodos_soloActivosFalseONull_consultaTodos() {
        when(expedienteRepository.findAll()).thenReturn(List.of());

        assertThat(service.listarTodos(false)).isEmpty();
        assertThat(service.listarTodos(null)).isEmpty();
        verify(expedienteRepository, times(2)).findAll();
    }

    @Test
    @DisplayName("buscarPorId existente retorna respuesta mapeada")
    void buscarPorId_existente_retornaDTO() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.ASIGNADO, CanalSunat.PENDIENTE);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));
        when(expedienteEventoRepository.findByExpediente_IdExpedienteOrderByFechaEventoAscIdEventoAsc(50))
                .thenReturn(List.of());

        ExpedienteResponseDTO dto = service.buscarPorId(50);

        assertThat(dto.getIdExpediente()).isEqualTo(50);
        assertThat(dto.getClienteRazonSocial()).isEqualTo("Importadora Pacífico S.A.C.");
        assertThat(dto.getAgenteAduaneroNombre()).isEqualTo("Carlos Mendoza");
    }

    @Test
    @DisplayName("buscarPorId inexistente lanza ResourceNotFoundException")
    void buscarPorId_inexistente_lanzaResourceNotFound() {
        when(expedienteRepository.findById(999)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.buscarPorId(999))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("999");
    }

    @Test
    @DisplayName("buscarPorCodigo y buscarPorCotizacion inexistentes lanzan ResourceNotFoundException")
    void buscarPorCodigoYCotizacion_inexistentes_lanzanResourceNotFound() {
        when(expedienteRepository.findByCodigoExpediente("EXP-NO")).thenReturn(Optional.empty());
        when(expedienteRepository.findByCotizacion_IdCotizacion(888)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.buscarPorCodigo("EXP-NO"))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.buscarPorCotizacion(888))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("crear con datos válidos y adelanto aprobado genera código, notifica y registra eventos")
    void crear_validoConAdelantoAprobado_creaExpedienteYNotifica() {
        Cotizacion cot = crearCotizacionBase(EstadoCotizacion.APROBADA, "ADELANTO_APROBADO", "IMPORTACION_DEFINITIVA");
        Usuario agente = crearAgente(7, "Carlos", "Mendoza");
        ExpedienteCrearDTO dto = ExpedienteCrearDTO.builder()
                .idCotizacion(100)
                .idAgenteAduanero(7)
                .contactoExteriorNombre("John Doe")
                .numeroContenedor("MSCU1234567")
                .naveViaje("MSC ANNA V.12")
                .build();

        String year = String.valueOf(LocalDate.now().getYear());
        when(cotizacionRepository.findById(100)).thenReturn(Optional.of(cot));
        when(expedienteRepository.existsByCotizacion_IdCotizacion(100)).thenReturn(false);
        when(usuarioRepository.findById(7)).thenReturn(Optional.of(agente));
        when(expedienteRepository.count()).thenReturn(0L);
        when(expedienteRepository.existsByCodigoExpediente("EXP-" + year + "-0001")).thenReturn(true);
        when(expedienteRepository.existsByCodigoExpediente("EXP-" + year + "-0002")).thenReturn(false);
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> {
            Expediente saved = inv.getArgument(0);
            saved.setIdExpediente(55);
            return saved;
        });

        ExpedienteResponseDTO response = service.crear(dto);

        assertThat(response.getIdExpediente()).isEqualTo(55);
        assertThat(response.getCodigoExpediente()).isEqualTo("EXP-" + year + "-0002");
        assertThat(response.getEstadoExpediente()).isEqualTo(EstadoExpediente.ASIGNADO);
        assertThat(response.getCanalSunat()).isEqualTo(CanalSunat.PENDIENTE);

        verify(notificacionClienteRepository, times(2)).save(any(NotificacionCliente.class));
        verify(expedienteEventoRepository, times(2)).save(any(ExpedienteEvento.class));
        verify(auditoriaService).registrar(eq("ADUANAS"), eq("APERTURAR_EXPEDIENTE"), eq("EXPEDIENTE"),
                eq("55"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("crear cuando cotización no está aprobada lanza BadRequestException")
    void crear_cotizacionNoAprobada_lanzaBadRequest() {
        Cotizacion cot = crearCotizacionBase(EstadoCotizacion.PENDIENTE, "PAGADO_TOTAL", "IMPORTACION_DEFINITIVA");
        when(cotizacionRepository.findById(100)).thenReturn(Optional.of(cot));

        ExpedienteCrearDTO dto = ExpedienteCrearDTO.builder().idCotizacion(100).idAgenteAduanero(7).build();

        assertThatThrownBy(() -> service.crear(dto))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("APROBADA");
    }

    @Test
    @DisplayName("crear sin pago o adelanto aprobado por finanzas lanza BadRequestException")
    void crear_sinPagoAprobado_lanzaBadRequest() {
        Cotizacion cot = crearCotizacionBase(EstadoCotizacion.APROBADA, "SIN_PAGO", "IMPORTACION_DEFINITIVA");
        when(cotizacionRepository.findById(100)).thenReturn(Optional.of(cot));
        when(cotizacionPagoRepository.existsByCotizacion_IdCotizacionAndEstadoPago(100, EstadoPagoCotizacion.APROBADO))
                .thenReturn(false);

        ExpedienteCrearDTO dto = ExpedienteCrearDTO.builder().idCotizacion(100).idAgenteAduanero(7).build();

        assertThatThrownBy(() -> service.crear(dto))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Finanzas");
    }

    @Test
    @DisplayName("crear cuando ya existe expediente para la cotización lanza BadRequestException")
    void crear_expedienteYaExiste_lanzaBadRequest() {
        Cotizacion cot = crearCotizacionBase(EstadoCotizacion.APROBADA, "SIN_PAGO", "IMPORTACION_DEFINITIVA");
        when(cotizacionRepository.findById(100)).thenReturn(Optional.of(cot));
        when(cotizacionPagoRepository.existsByCotizacion_IdCotizacionAndEstadoPago(100, EstadoPagoCotizacion.APROBADO))
                .thenReturn(true);
        when(expedienteRepository.existsByCotizacion_IdCotizacion(100)).thenReturn(true);

        ExpedienteCrearDTO dto = ExpedienteCrearDTO.builder().idCotizacion(100).idAgenteAduanero(7).build();

        assertThatThrownBy(() -> service.crear(dto))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Ya existe un expediente");
    }

    @Test
    @DisplayName("crear con agente inexistente lanza ResourceNotFoundException")
    void crear_agenteInexistente_lanzaResourceNotFound() {
        Cotizacion cot = crearCotizacionBase(EstadoCotizacion.APROBADA, "PAGADO_TOTAL", "IMPORTACION_DEFINITIVA");
        when(cotizacionRepository.findById(100)).thenReturn(Optional.of(cot));
        when(expedienteRepository.existsByCotizacion_IdCotizacion(100)).thenReturn(false);
        when(usuarioRepository.findById(999)).thenReturn(Optional.empty());

        ExpedienteCrearDTO dto = ExpedienteCrearDTO.builder().idCotizacion(100).idAgenteAduanero(999).build();

        assertThatThrownBy(() -> service.crear(dto))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Agente aduanero");
    }

    @Test
    @DisplayName("actualizar expediente cerrado o anulado lanza BadRequestException")
    void actualizar_estadoCerradoOAnulado_lanzaBadRequest() {
        Expediente cerrado = crearExpedienteBase(EstadoExpediente.CERRADO, CanalSunat.VERDE);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(cerrado));

        assertThatThrownBy(() -> service.actualizar(50, new ExpedienteActualizarDTO()))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("confirmarSalidaOrigen cambia estado a EN_TRAMITE y registra bitácora y notificación")
    void confirmarSalidaOrigen_expedienteActivo_cambiaAEnTramite() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.ASIGNADO, CanalSunat.PENDIENTE);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpedienteSalidaOrigenDTO dto = ExpedienteSalidaOrigenDTO.builder()
                .fechaZarpeReal(LocalDate.of(2026, 11, 20))
                .naveViaje("MAERSK LIMA")
                .observaciones("Zarpe puntual")
                .build();

        ExpedienteResponseDTO response = service.confirmarSalidaOrigen(50, dto);

        assertThat(response.getEstadoExpediente()).isEqualTo(EstadoExpediente.EN_TRAMITE);
        assertThat(response.getNaveViaje()).isEqualTo("MAERSK LIMA");
        assertThat(response.getObservaciones()).contains("[SALIDA ORIGEN CONFIRMADA]").contains("Zarpe puntual");
        verify(notificacionClienteRepository).save(any(NotificacionCliente.class));
        verify(expedienteEventoRepository).save(any(ExpedienteEvento.class));
    }

    @Test
    @DisplayName("confirmarArriboDestino en estado ASIGNADO actualiza a EN_TRAMITE y registra fecha de arribo")
    void confirmarArriboDestino_estadoAsignado_actualizaFechaYEstado() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.ASIGNADO, CanalSunat.PENDIENTE);
        LocalDateTime arribo = LocalDateTime.of(2026, 11, 25, 14, 30);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpedienteArriboDestinoDTO dto = ExpedienteArriboDestinoDTO.builder()
                .fechaArriboAduana(arribo)
                .terminalAlmacenDestino("APM Terminals Callao")
                .build();

        ExpedienteResponseDTO response = service.confirmarArriboDestino(50, dto);

        assertThat(response.getEstadoExpediente()).isEqualTo(EstadoExpediente.EN_TRAMITE);
        assertThat(response.getFechaArriboAduana()).isEqualTo(arribo);
        assertThat(response.getObservaciones()).contains("APM Terminals Callao");
    }

    @Test
    @DisplayName("asignarCanal en importación sin arribo previo lanza BadRequestException")
    void asignarCanal_importacionSinArribo_lanzaBadRequest() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.EN_TRAMITE, CanalSunat.PENDIENTE);
        exp.setFechaArriboAduana(null);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));

        ExpedienteCanalDTO dto = ExpedienteCanalDTO.builder()
                .numeroDam("118-2026-10-001234")
                .canalSunat(CanalSunat.VERDE)
                .build();

        assertThatThrownBy(() -> service.asignarCanal(50, dto))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("arribo");
    }

    @Test
    @DisplayName("asignarCanal VERDE en exportación sin arribo previo concede levante automático")
    void asignarCanal_exportacionCanalVerde_concedeLevanteAutomatico() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.EN_TRAMITE, CanalSunat.PENDIENTE);
        exp.getCotizacion().setRegimenAduanero("EXPORTACION_DEFINITIVA");
        exp.setFechaArriboAduana(null);

        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));
        when(expedienteRepository.existsByNumeroDam("118-2026-40-009999")).thenReturn(false);
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpedienteCanalDTO dto = ExpedienteCanalDTO.builder()
                .numeroDam("118-2026-40-009999")
                .canalSunat(CanalSunat.VERDE)
                .build();

        ExpedienteResponseDTO response = service.asignarCanal(50, dto);

        assertThat(response.getCanalSunat()).isEqualTo(CanalSunat.VERDE);
        assertThat(response.getEstadoExpediente()).isEqualTo(EstadoExpediente.LEVANTE_AUTORIZADO);
        assertThat(response.getFechaLevanteAutorizacion()).isNotNull();
        assertThat(response.getObservaciones()).contains("[CANAL VERDE SUNAT]");
    }

    @Test
    @DisplayName("asignarCanal ROJO con DAM duplicada lanza BadRequestException")
    void asignarCanal_damDuplicada_lanzaBadRequest() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.EN_TRAMITE, CanalSunat.PENDIENTE);
        exp.setFechaArriboAduana(LocalDateTime.now());
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));
        when(expedienteRepository.existsByNumeroDam("DAM-DUP-001")).thenReturn(true);

        ExpedienteCanalDTO dto = ExpedienteCanalDTO.builder()
                .numeroDam("DAM-DUP-001")
                .canalSunat(CanalSunat.ROJO)
                .build();

        assertThatThrownBy(() -> service.asignarCanal(50, dto))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("DAM-DUP-001");
    }

    @Test
    @DisplayName("asignarCanal NARANJA pasa expediente a estado INSPECCION y notifica al agente")
    void asignarCanal_canalNaranja_pasaAInspeccion() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.EN_TRAMITE, CanalSunat.PENDIENTE);
        exp.setFechaArriboAduana(LocalDateTime.now());
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));
        when(expedienteRepository.existsByNumeroDam("DAM-NAR-01")).thenReturn(false);
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpedienteCanalDTO dto = ExpedienteCanalDTO.builder()
                .numeroDam("DAM-NAR-01")
                .canalSunat(CanalSunat.NARANJA)
                .detalleInspeccion("Revisión documentaria SUNAT")
                .build();

        ExpedienteResponseDTO response = service.asignarCanal(50, dto);

        assertThat(response.getEstadoExpediente()).isEqualTo(EstadoExpediente.INSPECCION);
        assertThat(response.getNotificadoAgente()).isTrue();
    }

    @Test
    @DisplayName("autorizarLevante sin DAM o canal pendiente lanza BadRequestException")
    void autorizarLevante_sinDamOCanalPendiente_lanzaBadRequest() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.EN_TRAMITE, CanalSunat.PENDIENTE);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));

        assertThatThrownBy(() -> service.autorizarLevante(50, new ExpedienteLevanteDTO()))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("autorizarLevante con canal asignado actualiza a LEVANTE_AUTORIZADO")
    void autorizarLevante_valido_autorizaLevante() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.INSPECCION, CanalSunat.NARANJA);
        exp.setNumeroDam("DAM-001");
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpedienteResponseDTO response = service.autorizarLevante(50, ExpedienteLevanteDTO.builder()
                .detalleInspeccion("Documentos conformes")
                .build());

        assertThat(response.getEstadoExpediente()).isEqualTo(EstadoExpediente.LEVANTE_AUTORIZADO);
        assertThat(response.getFechaLevanteAutorizacion()).isNotNull();
    }

    @Test
    @DisplayName("solicitarRecojoExportacion con servicio contratado registra solicitud de transporte")
    void solicitarRecojoExportacion_valido_registraTransporte() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.ASIGNADO, CanalSunat.PENDIENTE);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpedienteRecojoExportacionDTO dto = ExpedienteRecojoExportacionDTO.builder()
                .direccionRecojoPlanta("Av. Industrial 450")
                .distritoRecojo("Ate")
                .almacenDestinoTerminal("DP World Callao")
                .fechaProgramadaRecojo(LocalDateTime.now().plusDays(1))
                .build();

        ExpedienteResponseDTO response = service.solicitarRecojoExportacion(50, dto);

        assertThat(response.getTransporteSolicitado()).isTrue();
        assertThat(response.getTransporteTipoTraslado()).isEqualTo("RECOJO_EXPORTACION");
        assertThat(response.getTransporteDireccionPartida()).isEqualTo("Av. Industrial 450 (Ate)");
        assertThat(response.getTransporteDistritoLlegada()).isEqualTo("Lima");
    }

    @Test
    @DisplayName("solicitarRecojoExportacion sin servicio de transporte o duplicado lanza BadRequestException")
    void solicitarRecojoExportacion_sinServicioODuplicado_lanzaBadRequest() {
        Expediente expSinTransporte = crearExpedienteBase(EstadoExpediente.ASIGNADO, CanalSunat.PENDIENTE);
        expSinTransporte.getCotizacion().setServicioTransporte(false);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(expSinTransporte));

        ExpedienteRecojoExportacionDTO dto = ExpedienteRecojoExportacionDTO.builder()
                .direccionRecojoPlanta("Av. 1")
                .distritoRecojo("Ate")
                .almacenDestinoTerminal("Callao")
                .fechaProgramadaRecojo(LocalDateTime.now().plusDays(1))
                .build();

        assertThatThrownBy(() -> service.solicitarRecojoExportacion(50, dto))
                .isInstanceOf(BadRequestException.class);

        expSinTransporte.getCotizacion().setServicioTransporte(true);
        expSinTransporte.setTransporteSolicitado(true);

        assertThatThrownBy(() -> service.solicitarRecojoExportacion(50, dto))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("solicitarTransporte requiere LEVANTE_AUTORIZADO y registra traslado terrestre")
    void solicitarTransporte_conLevante_registraEntregaImportacion() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.LEVANTE_AUTORIZADO, CanalSunat.VERDE);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpedienteSolicitudTransporteDTO dto = ExpedienteSolicitudTransporteDTO.builder()
                .direccionPartida("Terminal Callao")
                .direccionLlegada("Av. Argentina 1200")
                .distritoLlegada("Lima")
                .fechaProgramada(LocalDateTime.now().plusDays(1))
                .build();

        ExpedienteResponseDTO response = service.solicitarTransporte(50, dto);

        assertThat(response.getTransporteSolicitado()).isTrue();
        assertThat(response.getTransporteTipoTraslado()).isEqualTo("ENTREGA_IMPORTACION");
    }

    @Test
    @DisplayName("solicitarTransporte sin levante autorizado lanza BadRequestException")
    void solicitarTransporte_sinLevante_lanzaBadRequest() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.EN_TRAMITE, CanalSunat.NARANJA);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));

        assertThatThrownBy(() -> service.solicitarTransporte(50, new ExpedienteSolicitudTransporteDTO()))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("confirmarIngresoOrigen, registrarDiligencia y registrarRetiroDirecto operan en estados permitidos")
    void hitosOperativos_estadosValidos_actualizanObservaciones() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.LEVANTE_AUTORIZADO, CanalSunat.VERDE);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> inv.getArgument(0));

        service.confirmarIngresoOrigen(50, ExpedienteIngresoOrigenDTO.builder()
                .terminalAlmacenOrigen("RANSA")
                .numeroTicketIngreso("TK-10")
                .build());
        exp.setEstadoExpediente(EstadoExpediente.LEVANTE_AUTORIZADO);
        service.registrarDiligencia(50, ExpedienteDiligenciaDTO.builder()
                .detalleInspeccion("Bultos íntegros")
                .observaciones("Sin incidencias")
                .build());
        ExpedienteResponseDTO res = service.registrarRetiroDirecto(50, ExpedienteRetiroDirectoDTO.builder()
                .receptorNombre("Juan Pérez")
                .receptorDni("44556677")
                .build());

        assertThat(res.getObservaciones())
                .contains("[INGRESO A ZONA PRIMARIA / ALMACÉN ORIGEN]")
                .contains("[DILIGENCIA AGENTE]")
                .contains("[RETIRO DIRECTO CLIENTE]");
    }

    @Test
    @DisplayName("confirmarEmbarqueOrigen y confirmarRecepcionExterior validan levante y registran hitos")
    void embarqueYRecepcionExterior_conLevante_registranHitos() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.LEVANTE_AUTORIZADO, CanalSunat.VERDE);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpedienteResponseDTO embarque = service.confirmarEmbarqueOrigen(50, ExpedienteEmbarqueExportacionDTO.builder()
                .naveViaje("LAN CARGO 777")
                .tipoTransporteInternacional("aereo")
                .numeroVuelo("LA-777")
                .puertoDestinoExterior("Miami")
                .build());
        assertThat(embarque.getTipoTransporteInternacional()).isEqualTo("AEREO");
        assertThat(embarque.getEnEsperaTransito()).isFalse();

        ExpedienteResponseDTO recepcion = service.confirmarRecepcionExterior(50, ExpedienteRecepcionExteriorDTO.builder()
                .consignatarioExterior("Miami Imports LLC")
                .idDocumentoConformidad(901)
                .build());
        assertThat(recepcion.getIdDocumentoConformidadDestino()).isEqualTo(901);
        assertThat(recepcion.getObservaciones()).contains("[RECEPCIÓN DESTINO EXTERIOR]");
    }

    @Test
    @DisplayName("flujos específicos de canal ROJO, NARANJA y VERDE validan canal correspondiente")
    void flujosPorCanal_validanCanalYActualizanEstado() {
        Expediente expRojo = crearExpedienteBase(EstadoExpediente.INSPECCION, CanalSunat.ROJO);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(expRojo));
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpedienteResponseDTO cita = service.solicitarCuadrillaYCitaRojo(50, ExpedienteCuadrillaCitaDTO.builder()
                .cuadrillaDetalle("Cuadrilla 3 operarios")
                .fechaCitaInspeccion(LocalDateTime.now().plusDays(1))
                .build(), "Agente");
        assertThat(cita.getCuadrillaSolicitada()).isTrue();
        assertThat(cita.getCodigoCitaInspeccion()).isEqualTo("CITA-ROJO-50");

        ExpedienteResponseDTO finRojo = service.finalizarRevisionRojo(50, new ExpedienteLevanteDTO(), "Agente");
        assertThat(finRojo.getRevisionRojoFinalizada()).isTrue();
        assertThat(finRojo.getEstadoExpediente()).isEqualTo(EstadoExpediente.LEVANTE_AUTORIZADO);

        // Canal incorrecto para transmisión naranja
        assertThatThrownBy(() -> service.enviarDocumentosSunatSimulado(50, new ExpedienteSunatSimuladoDTO(), "Agente"))
                .isInstanceOf(BadRequestException.class);

        Expediente expNaranja = crearExpedienteBase(EstadoExpediente.INSPECCION, CanalSunat.NARANJA);
        when(expedienteRepository.findById(51)).thenReturn(Optional.of(expNaranja));
        ExpedienteResponseDTO txNaranja = service.enviarDocumentosSunatSimulado(51, new ExpedienteSunatSimuladoDTO(), "Agente");
        assertThat(txNaranja.getEnvioSunatSimuladoOk()).isTrue();
        assertThat(txNaranja.getCodigoTransmisionSunat()).startsWith("SUNAT-SIM-");
        assertThat(txNaranja.getEstadoExpediente()).isEqualTo(EstadoExpediente.LEVANTE_AUTORIZADO);

        Expediente expVerde = crearExpedienteBase(EstadoExpediente.LEVANTE_AUTORIZADO, CanalSunat.VERDE);
        when(expedienteRepository.findById(52)).thenReturn(Optional.of(expVerde));
        ExpedienteResponseDTO verde = service.marcarEntregadoAlmacenVerde(52, null, "Agente");
        assertThat(verde.getEntregadoAlmacenVerde()).isTrue();
    }

    @Test
    @DisplayName("registrarEventoManual, confirmarVerificacionOrigen, asignarAgente y emitirInformeConformidad funcionan correctamente")
    void accionesComplementarias_expedienteValido_persistenCambios() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.ASIGNADO, CanalSunat.PENDIENTE);
        Usuario nuevoAgente = crearAgente(9, "Lucía", "Torres");
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));
        when(usuarioRepository.findById(9)).thenReturn(Optional.of(nuevoAgente));
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpedienteResponseDTO asignado = service.asignarAgente(50, new ExpedienteAsignarAgenteDTO(9), "Supervisor");
        assertThat(asignado.getIdAgenteAduanero()).isEqualTo(9);

        ExpedienteResponseDTO verif = service.confirmarVerificacionOrigen(50, "Packing verificado", "Lucía Torres");
        assertThat(verif.getVerificacionOrigenOk()).isTrue();
        assertThat(verif.getEstadoExpediente()).isEqualTo(EstadoExpediente.EN_TRAMITE);

        ExpedienteResponseDTO evManual = service.registrarEventoManual(50, ExpedienteEventoRequestDTO.builder()
                .codigoEstado("REVISION_ADUANA")
                .titulo("Revisión Aduanera")
                .descripcion("En evaluación")
                .build(), "Lucía Torres");
        assertThat(evManual.getEnRevisionAduana()).isTrue();

        ExpedienteResponseDTO informe = service.emitirInformeConformidadEntrega(50, ExpedienteInformeConformidadDTO.builder()
                .receptorNombre("María López")
                .receptorDni("12345678")
                .detalleConformidad("Carga entregada sin daños")
                .idDocumentoConformidad(33)
                .build(), "Lucía Torres");
        assertThat(informe.getReceptorConformidadNombre()).isEqualTo("María López");
        assertThat(informe.getIdDocumentoConformidadInforme()).isEqualTo(33);
    }

    @Test
    @DisplayName("cerrar sin levante o ya cerrado lanza BadRequestException; con levante cierra correctamente")
    void cerrar_validacionesYCierreExitoso() {
        Expediente sinLevante = crearExpedienteBase(EstadoExpediente.EN_TRAMITE, CanalSunat.NARANJA);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(sinLevante));
        assertThatThrownBy(() -> service.cerrar(50, new ExpedienteCerrarDTO()))
                .isInstanceOf(BadRequestException.class);

        Expediente yaCerrado = crearExpedienteBase(EstadoExpediente.CERRADO, CanalSunat.VERDE);
        when(expedienteRepository.findById(51)).thenReturn(Optional.of(yaCerrado));
        assertThatThrownBy(() -> service.cerrar(51, new ExpedienteCerrarDTO()))
                .isInstanceOf(BadRequestException.class);

        Expediente conLevante = crearExpedienteBase(EstadoExpediente.LEVANTE_AUTORIZADO, CanalSunat.VERDE);
        when(expedienteRepository.findById(52)).thenReturn(Optional.of(conLevante));
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpedienteResponseDTO cerrado = service.cerrar(52, new ExpedienteCerrarDTO("Conforme al 100%"));

        assertThat(cerrado.getEstadoExpediente()).isEqualTo(EstadoExpediente.CERRADO);
        assertThat(cerrado.getFechaCierre()).isNotNull();
        assertThat(cerrado.getObservaciones()).contains("[CIERRE CONFORME SUPERVISOR]: Conforme al 100%");
        verify(notificacionClienteRepository).save(any(NotificacionCliente.class));
    }

    @Test
    @DisplayName("anular cambia estado a ANULADO y registra fecha de cierre")
    void anular_expedienteExistente_marcaAnulado() {
        Expediente exp = crearExpedienteBase(EstadoExpediente.ASIGNADO, CanalSunat.PENDIENTE);
        when(expedienteRepository.findById(50)).thenReturn(Optional.of(exp));

        service.anular(50);

        ArgumentCaptor<Expediente> captor = ArgumentCaptor.forClass(Expediente.class);
        verify(expedienteRepository).save(captor.capture());
        assertThat(captor.getValue().getEstadoExpediente()).isEqualTo(EstadoExpediente.ANULADO);
        assertThat(captor.getValue().getFechaCierre()).isNotNull();
    }

    @Test
    @DisplayName("operaciones de canal, levante y cierre por canal rechazan expedientes CERRADO o ANULADO")
    void operacionesOperativas_expedienteCerradoOAnulado_lanzanBadRequest() {
        for (EstadoExpediente estadoBloqueado : List.of(EstadoExpediente.CERRADO, EstadoExpediente.ANULADO)) {
            Expediente expCanal = crearExpedienteBase(estadoBloqueado, CanalSunat.PENDIENTE);
            expCanal.setFechaArriboAduana(LocalDateTime.now());
            when(expedienteRepository.findById(50)).thenReturn(Optional.of(expCanal));

            assertThatThrownBy(() -> service.asignarCanal(50, ExpedienteCanalDTO.builder()
                    .numeroDam("DAM-BLOCK-01")
                    .canalSunat(CanalSunat.VERDE)
                    .build()))
                    .isInstanceOf(BadRequestException.class);

            Expediente expNaranja = crearExpedienteBase(estadoBloqueado, CanalSunat.NARANJA);
            expNaranja.setNumeroDam("DAM-NAR-BLOCK");
            when(expedienteRepository.findById(51)).thenReturn(Optional.of(expNaranja));

            assertThatThrownBy(() -> service.autorizarLevante(51, new ExpedienteLevanteDTO()))
                    .isInstanceOf(BadRequestException.class);
            assertThatThrownBy(() -> service.enviarDocumentosSunatSimulado(51, new ExpedienteSunatSimuladoDTO(), "Agente"))
                    .isInstanceOf(BadRequestException.class);

            Expediente expRojo = crearExpedienteBase(estadoBloqueado, CanalSunat.ROJO);
            expRojo.setNumeroDam("DAM-ROJ-BLOCK");
            when(expedienteRepository.findById(52)).thenReturn(Optional.of(expRojo));

            assertThatThrownBy(() -> service.solicitarCuadrillaYCitaRojo(52, ExpedienteCuadrillaCitaDTO.builder()
                    .cuadrillaDetalle("Cuadrilla 1")
                    .fechaCitaInspeccion(LocalDateTime.now().plusDays(1))
                    .build(), "Agente"))
                    .isInstanceOf(BadRequestException.class);
            assertThatThrownBy(() -> service.finalizarRevisionRojo(52, new ExpedienteLevanteDTO(), "Agente"))
                    .isInstanceOf(BadRequestException.class);

            Expediente expVerde = crearExpedienteBase(estadoBloqueado, CanalSunat.VERDE);
            expVerde.setNumeroDam("DAM-VER-BLOCK");
            when(expedienteRepository.findById(53)).thenReturn(Optional.of(expVerde));

            assertThatThrownBy(() -> service.marcarEntregadoAlmacenVerde(53, "Obs", "Agente"))
                    .isInstanceOf(BadRequestException.class);
        }
        verify(expedienteRepository, never()).save(any());
    }
}
