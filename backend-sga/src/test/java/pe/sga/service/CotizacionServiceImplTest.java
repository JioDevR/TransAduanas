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
import org.springframework.security.crypto.password.PasswordEncoder;
import pe.sga.dto.request.CotizacionRequestDTO;
import pe.sga.dto.request.CotizacionRevisionDTO;
import pe.sga.dto.response.CotizacionResponseDTO;
import pe.sga.entity.CatalogoMercancia;
import pe.sga.entity.CatalogoPuerto;
import pe.sga.entity.CatalogoTipoCarga;
import pe.sga.entity.Cliente;
import pe.sga.entity.Cotizacion;
import pe.sga.entity.Expediente;
import pe.sga.entity.NotificacionCliente;
import pe.sga.entity.Usuario;
import pe.sga.entity.UsuarioCliente;
import pe.sga.entity.enums.EstadoCotizacion;
import pe.sga.entity.enums.EstadoPagoCotizacion;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.CatalogoMercanciaRepository;
import pe.sga.repository.CatalogoPuertoRepository;
import pe.sga.repository.CatalogoTipoCargaRepository;
import pe.sga.repository.ClienteRepository;
import pe.sga.repository.CotizacionPagoRepository;
import pe.sga.repository.CotizacionRepository;
import pe.sga.repository.ExpedienteRepository;
import pe.sga.repository.NotificacionClienteRepository;
import pe.sga.repository.UsuarioClienteRepository;
import pe.sga.repository.UsuarioRepository;
import pe.sga.service.impl.CatalogoResolucionService;
import pe.sga.service.impl.CotizacionServiceImpl;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de CotizacionServiceImpl")
class CotizacionServiceImplTest {

    @Mock
    private CotizacionRepository cotizacionRepository;
    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private CatalogoMercanciaRepository mercanciaRepository;
    @Mock
    private CatalogoTipoCargaRepository tipoCargaRepository;
    @Mock
    private CatalogoPuertoRepository puertoRepository;
    @Mock
    private ExpedienteRepository expedienteRepository;
    @Mock
    private CotizacionPagoRepository cotizacionPagoRepository;
    @Mock
    private UsuarioClienteRepository usuarioClienteRepository;
    @Mock
    private NotificacionClienteRepository notificacionClienteRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private IAuditoriaService auditoriaService;
    @Mock
    private CatalogoResolucionService catalogoResolucionService;

    @InjectMocks
    private CotizacionServiceImpl cotizacionService;

    private Cliente prospecto;
    private Cliente clienteFormal;
    private Usuario comercial1;
    private Usuario comercial2;
    private Usuario supervisor;
    private Usuario revisorAduanero;

    @BeforeEach
    void setUp() {
        cotizacionService.setAuditoriaService(auditoriaService);
        cotizacionService.setCatalogoResolucionService(catalogoResolucionService);

        prospecto = Cliente.builder()
                .idCliente(1)
                .numeroDocumento("20111222333")
                .razonSocial("Importaciones Delta S.A.C.")
                .correoContacto("delta@empresa.pe")
                .telefonoContacto("999111222")
                .estadoCliente("PROSPECTO")
                .estadoActivo(true)
                .build();

        clienteFormal = Cliente.builder()
                .idCliente(2)
                .numeroDocumento("20444555666")
                .razonSocial("AgroExport Perú S.A.")
                .correoContacto("agro@empresa.pe")
                .estadoCliente("CLIENTE")
                .estadoActivo(true)
                .build();

        comercial1 = Usuario.builder()
                .idUsuario(10)
                .username("comercial1")
                .nombres("Juan")
                .apellidos("Pérez")
                .rol(RolUsuario.AGENTE_COMERCIAL)
                .estadoActivo(true)
                .build();

        comercial2 = Usuario.builder()
                .idUsuario(20)
                .username("comercial2")
                .nombres("María")
                .apellidos("López")
                .rol(RolUsuario.AGENTE_COMERCIAL)
                .estadoActivo(true)
                .build();

        supervisor = Usuario.builder()
                .idUsuario(30)
                .username("supervisor")
                .nombres("Carlos")
                .apellidos("Díaz")
                .rol(RolUsuario.SUPERVISOR_ADUANERO)
                .estadoActivo(true)
                .build();

        revisorAduanero = Usuario.builder()
                .idUsuario(40)
                .username("aduanero1")
                .nombres("Sofía")
                .apellidos("Ramos")
                .rol(RolUsuario.AGENTE_ADUANERO)
                .estadoActivo(true)
                .build();
    }

    @Test
    @DisplayName("listar como AGENTE_COMERCIAL restringe al propio usuario y aplica filtros adicionales")
    void listar_agenteComercial_filtraPorUsuarioPropioYEstado() {
        Cotizacion c1 = Cotizacion.builder()
                .idCotizacion(101)
                .codigoCotizacion("COT-2026-0001")
                .cliente(prospecto)
                .usuarioComercial(comercial1)
                .estado(EstadoCotizacion.APROBADA)
                .estadoPago("ADELANTO_APROBADO")
                .totalCotizado(new BigDecimal("1500.00"))
                .totalAbonado(new BigDecimal("500.00"))
                .saldoPendiente(new BigDecimal("1000.00"))
                .build();
        Cotizacion c2Anulada = Cotizacion.builder()
                .idCotizacion(102)
                .codigoCotizacion("COT-2026-0002")
                .cliente(prospecto)
                .usuarioComercial(comercial1)
                .estado(EstadoCotizacion.ANULADA)
                .build();

        when(cotizacionRepository.findByUsuarioComercial_IdUsuario(10)).thenReturn(List.of(c1, c2Anulada));
        when(expedienteRepository.findByCotizacion_IdCotizacionIn(List.of(101))).thenReturn(List.of());
        when(cotizacionPagoRepository.findCotizacionIdsWithEstadoPago(List.of(101), EstadoPagoCotizacion.APROBADO))
                .thenReturn(Set.of(101));
        when(usuarioClienteRepository.findClienteIdsWithUsuario(Set.of(1))).thenReturn(Set.of(1));
        when(usuarioClienteRepository.findClienteIdsWithCambioPasswordPendiente(Set.of(1))).thenReturn(Set.of(1));

        List<CotizacionResponseDTO> resultado = cotizacionService.listar(
                true, EstadoCotizacion.APROBADA, 1, 999, comercial1);

        assertThat(resultado).hasSize(1);
        assertThat(resultado.get(0).getIdCotizacion()).isEqualTo(101);
        assertThat(resultado.get(0).getHabilitadoParaExpediente()).isTrue();
        assertThat(resultado.get(0).getClienteTieneUsuario()).isTrue();
        assertThat(resultado.get(0).getClienteDebeCambiarPassword()).isTrue();
        verify(cotizacionRepository).findByUsuarioComercial_IdUsuario(10);
    }

    @Test
    @DisplayName("listar cuando no hay coincidencias devuelve lista vacía sin consultas batch")
    void listar_sinResultados_retornaListaVacia() {
        when(cotizacionRepository.findByEstadoNot(EstadoCotizacion.ANULADA)).thenReturn(List.of());

        List<CotizacionResponseDTO> resultado = cotizacionService.listar(true, null, null, null, supervisor);

        assertThat(resultado).isEmpty();
        verifyNoInteractions(expedienteRepository);
    }

    @Test
    @DisplayName("listarSinAsignar retorna cotizaciones sin asesor comercial activas")
    void listarSinAsignar_conRegistros_retornaMapeados() {
        Cotizacion sinAsesor = Cotizacion.builder()
                .idCotizacion(5)
                .codigoCotizacion("COT-2026-0005")
                .cliente(prospecto)
                .estado(EstadoCotizacion.PENDIENTE)
                .build();
        when(cotizacionRepository.findByUsuarioComercialIsNullAndEstadoNot(EstadoCotizacion.ANULADA))
                .thenReturn(List.of(sinAsesor));
        when(expedienteRepository.findByCotizacion_IdCotizacionIn(anyCollection())).thenReturn(List.of());
        when(cotizacionPagoRepository.findCotizacionIdsWithEstadoPago(anyCollection(), any())).thenReturn(Set.of());
        when(usuarioClienteRepository.findClienteIdsWithUsuario(anySet())).thenReturn(Set.of());
        when(usuarioClienteRepository.findClienteIdsWithCambioPasswordPendiente(anySet())).thenReturn(Set.of());

        List<CotizacionResponseDTO> resultado = cotizacionService.listarSinAsignar();

        assertThat(resultado).hasSize(1);
        assertThat(resultado.get(0).getCodigoCotizacion()).isEqualTo("COT-2026-0005");
    }

    @Test
    @DisplayName("buscarPorId deniega acceso a AGENTE_COMERCIAL sobre cotización de otro asesor")
    void buscarPorId_agenteComercialAjeno_lanzaAccessDeniedException() {
        Cotizacion cotAjena = Cotizacion.builder()
                .idCotizacion(55)
                .usuarioComercial(comercial2)
                .build();
        when(cotizacionRepository.findById(55)).thenReturn(Optional.of(cotAjena));

        assertThatThrownBy(() -> cotizacionService.buscarPorId(55, comercial1))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("buscarPorCodigo permite a AGENTE_COMERCIAL ver cotización sin asignar y mapea expediente")
    void buscarPorCodigo_cotizacionSinAsignarConExpediente_retornaDto() {
        Cotizacion cot = Cotizacion.builder()
                .idCotizacion(60)
                .codigoCotizacion("COT-2026-0060")
                .cliente(clienteFormal)
                .usuarioComercial(null)
                .estado(EstadoCotizacion.APROBADA)
                .totalCotizado(new BigDecimal("2000.00"))
                .build();
        Expediente exp = Expediente.builder()
                .idExpediente(88)
                .codigoExpediente("EXP-2026-0088")
                .cotizacion(cot)
                .build();

        when(cotizacionRepository.findByCodigoCotizacion("COT-2026-0060")).thenReturn(Optional.of(cot));
        when(expedienteRepository.findByCotizacion_IdCotizacion(60)).thenReturn(Optional.of(exp));
        when(cotizacionPagoRepository.existsByCotizacion_IdCotizacionAndEstadoPago(60, EstadoPagoCotizacion.APROBADO))
                .thenReturn(true);
        when(usuarioClienteRepository.findByCliente_IdCliente(2)).thenReturn(Optional.empty());

        CotizacionResponseDTO res = cotizacionService.buscarPorCodigo("COT-2026-0060", comercial1);

        assertThat(res.getTieneExpediente()).isTrue();
        assertThat(res.getIdExpediente()).isEqualTo(88);
        assertThat(res.getHabilitadoParaExpediente()).isFalse();
    }

    @Test
    @DisplayName("crear importación calcula seguro 0.75%, ad valorem, IGV 18%, percepción y transporte interno")
    void crear_importacionConTransporteYCatalogos_calculaTributosYGeneraCodigo() {
        CatalogoMercancia merc = CatalogoMercancia.builder().idMercancia(1).codigo("M1").nombre("Maquinaria").build();
        CatalogoTipoCarga tc = CatalogoTipoCarga.builder().idTipoCarga(2).nombre("FCL 20").build();
        CatalogoPuerto pEnv = CatalogoPuerto.builder().idPuerto(3).codigoPuerto("CNSHA").nombre("Shanghai").tipo("MARITIMO").build();
        CatalogoPuerto pDest = CatalogoPuerto.builder().idPuerto(4).codigoPuerto("PECLL").nombre("Callao").tipo("MARITIMO").build();

        CotizacionRequestDTO dto = CotizacionRequestDTO.builder()
                .idCliente(1)
                .idMercancia(1)
                .idTipoCarga(2)
                .idPuertoEnvio(3)
                .idPuertoDestino(4)
                .regimenAduanero("importacion_definitiva")
                .servicioTransporte(true)
                .origenDepartamento(" callao ")
                .origenProvincia(" callao ")
                .destinoDepartamento(" lima ")
                .destinoProvincia(" lima ")
                .costoTransporteInterno(new BigDecimal("250.00"))
                .valorFob(new BigDecimal("10000.00"))
                .montoFleteEstimado(new BigDecimal("1000.00"))
                .montoHonorariosEstimado(new BigDecimal("500.00"))
                .montoSeguroEstimado(BigDecimal.ZERO)
                .tasaAdValorem(new BigDecimal("6.00"))
                .tasaPercepcion(new BigDecimal("3.50"))
                .totalCotizado(BigDecimal.ZERO)
                .build();

        String expectedCode = String.format("COT-%d-0001", LocalDate.now().getYear());

        when(clienteRepository.findById(1)).thenReturn(Optional.of(prospecto));
        when(usuarioRepository.findById(10)).thenReturn(Optional.of(comercial1));
        when(mercanciaRepository.findById(1)).thenReturn(Optional.of(merc));
        when(tipoCargaRepository.findById(2)).thenReturn(Optional.of(tc));
        when(puertoRepository.findById(3)).thenReturn(Optional.of(pEnv));
        when(puertoRepository.findById(4)).thenReturn(Optional.of(pDest));
        when(cotizacionRepository.count()).thenReturn(0L);
        when(cotizacionRepository.existsByCodigoCotizacion(expectedCode)).thenReturn(false);
        when(cotizacionRepository.save(any(Cotizacion.class))).thenAnswer(inv -> {
            Cotizacion c = inv.getArgument(0);
            c.setIdCotizacion(700);
            return c;
        });

        CotizacionResponseDTO resultado = cotizacionService.crear(dto, comercial1);

        // Seguro = 10000 * 0.0075 = 75.00; CIF = 11075.00
        // AdValorem (6%) = 664.50; BaseIGV = 11739.50; IGV (18%) = 2113.11
        // BasePercep = 13852.61; Percep (3.5%) = 484.84
        // Tributos = 664.50 + 2113.11 + 484.84 = 3262.45
        // Total = 1000 + 500 + 3262.45 + 250 = 5012.45
        assertThat(resultado.getCodigoCotizacion()).isEqualTo(expectedCode);
        assertThat(resultado.getMontoSeguroEstimado()).isEqualByComparingTo("75.00");
        assertThat(resultado.getMontoTributosEstimado()).isEqualByComparingTo("3262.45");
        assertThat(resultado.getTotalCotizado()).isEqualByComparingTo("5012.45");
        assertThat(resultado.getSaldoPendiente()).isEqualByComparingTo("5012.45");
        assertThat(resultado.getOrigenDepartamento()).isEqualTo("CALLAO");
        assertThat(resultado.getDestinoProvincia()).isEqualTo("LIMA");

        verify(catalogoResolucionService).enriquecerCotizacion(any(Cotizacion.class));
        verify(auditoriaService).registrar(eq("COMERCIAL"), eq("CREAR_COTIZACION"), eq("COTIZACION"),
                eq("700"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("crear exportación definitiva anula tributos y limpia transporte cuando servicioTransporte es false")
    void crear_exportacionSinTransporte_tributosEnCero() {
        CotizacionRequestDTO dto = CotizacionRequestDTO.builder()
                .codigoCotizacion(" cot-custom-01 ")
                .idCliente(2)
                .idUsuarioComercial(10)
                .regimenAduanero("EXPORTACION_DEFINITIVA")
                .servicioTransporte(false)
                .origenDepartamento("LIMA")
                .costoTransporteInterno(new BigDecimal("300.00"))
                .valorFob(new BigDecimal("5000.00"))
                .montoFleteEstimado(new BigDecimal("800.00"))
                .montoHonorariosEstimado(new BigDecimal("400.00"))
                .tasaAdValorem(new BigDecimal("11.00"))
                .totalCotizado(BigDecimal.ZERO)
                .estado(EstadoCotizacion.PENDIENTE)
                .build();

        when(clienteRepository.findById(2)).thenReturn(Optional.of(clienteFormal));
        when(usuarioRepository.findById(10)).thenReturn(Optional.of(comercial1));
        when(cotizacionRepository.existsByCodigoCotizacion("COT-CUSTOM-01")).thenReturn(false);
        when(cotizacionRepository.save(any(Cotizacion.class))).thenAnswer(inv -> {
            Cotizacion c = inv.getArgument(0);
            c.setIdCotizacion(701);
            return c;
        });

        CotizacionResponseDTO resultado = cotizacionService.crear(dto, supervisor);

        assertThat(resultado.getCodigoCotizacion()).isEqualTo("COT-CUSTOM-01");
        assertThat(resultado.getMontoTributosEstimado()).isEqualByComparingTo("0.00");
        assertThat(resultado.getCostoTransporteInterno()).isEqualByComparingTo("0.00");
        assertThat(resultado.getOrigenDepartamento()).isNull();
        assertThat(resultado.getTotalCotizado()).isEqualByComparingTo("1200.00");
    }

    @Test
    @DisplayName("crear con código duplicado lanza BadRequestException")
    void crear_codigoDuplicado_lanzaBadRequestException() {
        CotizacionRequestDTO dto = CotizacionRequestDTO.builder()
                .codigoCotizacion("COT-DUP")
                .idCliente(1)
                .totalCotizado(new BigDecimal("500.00"))
                .build();

        when(clienteRepository.findById(1)).thenReturn(Optional.of(prospecto));
        when(usuarioRepository.findById(10)).thenReturn(Optional.of(comercial1));
        when(cotizacionRepository.existsByCodigoCotizacion("COT-DUP")).thenReturn(true);

        assertThatThrownBy(() -> cotizacionService.crear(dto, comercial1))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("COT-DUP");
    }

    @Test
    @DisplayName("crear sin usuario actual ni idUsuarioComercial lanza BadRequestException")
    void crear_sinAsesorComercial_lanzaBadRequestException() {
        CotizacionRequestDTO dto = CotizacionRequestDTO.builder()
                .idCliente(1)
                .totalCotizado(new BigDecimal("500.00"))
                .build();
        when(clienteRepository.findById(1)).thenReturn(Optional.of(prospecto));

        assertThatThrownBy(() -> cotizacionService.crear(dto, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("idUsuarioComercial");
    }

    @Test
    @DisplayName("crear como AGENTE_COMERCIAL enviando estado APROBADA fuerza PENDIENTE y no formaliza cliente")
    void crear_agenteComercialIntentaCrearAprobada_fuerzaEstadoPendienteONoFormaliza() {
        CotizacionRequestDTO dto = CotizacionRequestDTO.builder()
                .idCliente(1)
                .regimenAduanero("IMPORTACION_DEFINITIVA")
                .servicioTransporte(false)
                .valorFob(new BigDecimal("1000.00"))
                .montoFleteEstimado(new BigDecimal("200.00"))
                .montoHonorariosEstimado(new BigDecimal("300.00"))
                .totalCotizado(new BigDecimal("1000.00"))
                .estado(EstadoCotizacion.APROBADA)
                .build();

        String expectedCode = String.format("COT-%d-0001", LocalDate.now().getYear());
        when(clienteRepository.findById(1)).thenReturn(Optional.of(prospecto));
        when(usuarioRepository.findById(10)).thenReturn(Optional.of(comercial1));
        when(cotizacionRepository.count()).thenReturn(0L);
        when(cotizacionRepository.existsByCodigoCotizacion(expectedCode)).thenReturn(false);
        when(cotizacionRepository.save(any(Cotizacion.class))).thenAnswer(inv -> {
            Cotizacion c = inv.getArgument(0);
            c.setIdCotizacion(702);
            return c;
        });

        CotizacionResponseDTO resultado = cotizacionService.crear(dto, comercial1);

        assertThat(resultado.getEstado()).isEqualTo(EstadoCotizacion.PENDIENTE);
        verify(clienteRepository, never()).save(any());
        verify(usuarioClienteRepository, never()).save(any());
        verify(notificacionClienteRepository, never()).save(any());
    }

    @Test
    @DisplayName("actualizar reclama cotización sin asignar y cambia estado OBSERVADA a PENDIENTE")
    void actualizar_cotizacionObservadaSinAsignar_reclamaYReingresaAPendiente() {
        Cotizacion sinAsignarObservada = Cotizacion.builder()
                .idCotizacion(50)
                .codigoCotizacion("COT-2026-0050")
                .cliente(prospecto)
                .usuarioComercial(null)
                .estado(EstadoCotizacion.OBSERVADA)
                .regimenAduanero("IMPORTACION_DEFINITIVA")
                .servicioTransporte(false)
                .observaciones("Observación inicial")
                .build();

        Cotizacion reclamada = Cotizacion.builder()
                .idCotizacion(50)
                .codigoCotizacion("COT-2026-0050")
                .cliente(prospecto)
                .usuarioComercial(comercial1)
                .estado(EstadoCotizacion.OBSERVADA)
                .regimenAduanero("IMPORTACION_DEFINITIVA")
                .servicioTransporte(false)
                .observaciones("Observación inicial")
                .build();

        CotizacionRequestDTO dto = CotizacionRequestDTO.builder()
                .valorFob(new BigDecimal("2000.00"))
                .montoFleteEstimado(new BigDecimal("300.00"))
                .montoHonorariosEstimado(new BigDecimal("200.00"))
                .totalCotizado(new BigDecimal("950.00"))
                .build();

        when(cotizacionRepository.findById(50))
                .thenReturn(Optional.of(sinAsignarObservada))
                .thenReturn(Optional.of(reclamada));
        when(usuarioRepository.findById(10)).thenReturn(Optional.of(comercial1));
        when(cotizacionRepository.asignarSiSinAsignar(50, comercial1)).thenReturn(1);
        when(cotizacionRepository.save(any(Cotizacion.class))).thenAnswer(inv -> inv.getArgument(0));

        CotizacionResponseDTO resultado = cotizacionService.actualizar(50, dto, comercial1);

        assertThat(resultado.getEstado()).isEqualTo(EstadoCotizacion.PENDIENTE);
        assertThat(resultado.getObservaciones()).contains("Corrección subsanada por ventas");
        assertThat(resultado.getTotalCotizado()).isEqualByComparingTo("950.00");
    }

    @Test
    @DisplayName("actualizar cuando otro asesor tomó la solicitud concurrentemente lanza BadRequestException")
    void actualizar_solicitudTomadaConcurrentemente_lanzaBadRequestException() {
        Cotizacion sinAsignar = Cotizacion.builder()
                .idCotizacion(51)
                .cliente(prospecto)
                .usuarioComercial(null)
                .estado(EstadoCotizacion.PENDIENTE)
                .build();
        Cotizacion tomadaPorOtro = Cotizacion.builder()
                .idCotizacion(51)
                .cliente(prospecto)
                .usuarioComercial(comercial2)
                .estado(EstadoCotizacion.PENDIENTE)
                .build();

        when(cotizacionRepository.findById(51))
                .thenReturn(Optional.of(sinAsignar))
                .thenReturn(Optional.of(tomadaPorOtro));
        when(usuarioRepository.findById(10)).thenReturn(Optional.of(comercial1));
        when(cotizacionRepository.asignarSiSinAsignar(51, comercial1)).thenReturn(0);

        CotizacionRequestDTO dto = CotizacionRequestDTO.builder().totalCotizado(BigDecimal.TEN).build();

        assertThatThrownBy(() -> cotizacionService.actualizar(51, dto, comercial1))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("María López");
    }

    @Test
    @DisplayName("actualizar cotización en estado APROBADA lanza BadRequestException")
    void actualizar_estadoAprobada_lanzaBadRequestException() {
        Cotizacion aprobada = Cotizacion.builder()
                .idCotizacion(52)
                .usuarioComercial(comercial1)
                .estado(EstadoCotizacion.APROBADA)
                .build();
        when(cotizacionRepository.findById(52)).thenReturn(Optional.of(aprobada));

        assertThatThrownBy(() -> cotizacionService.actualizar(52, new CotizacionRequestDTO(), comercial1))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("APROBADA");
    }

    @Test
    @DisplayName("revisarTecnicamente aprobando prospecto formaliza a CLIENTE y crea acceso B2B con notificación")
    void revisarTecnicamente_aprobarProspectoSinUsuario_formalizaYCreaAccesoB2B() {
        Cotizacion cot = Cotizacion.builder()
                .idCotizacion(80)
                .codigoCotizacion("COT-2026-0080")
                .cliente(prospecto)
                .usuarioComercial(comercial1)
                .totalCotizado(new BigDecimal("1800.00"))
                .estado(EstadoCotizacion.EN_REVISION)
                .build();

        CotizacionRevisionDTO dto = CotizacionRevisionDTO.builder()
                .idAgenteRevisor(40)
                .estado(EstadoCotizacion.APROBADA)
                .observaciones("Conforme técnicamente")
                .build();

        when(cotizacionRepository.findById(80)).thenReturn(Optional.of(cot));
        when(usuarioRepository.findById(40)).thenReturn(Optional.of(revisorAduanero));
        when(cotizacionRepository.save(any(Cotizacion.class))).thenAnswer(inv -> inv.getArgument(0));
        when(usuarioClienteRepository.findByCliente_IdCliente(1)).thenReturn(Optional.empty());
        when(usuarioClienteRepository.existsByUsername("20111222333")).thenReturn(false);
        when(passwordEncoder.encode("Password123!")).thenReturn("encoded-hash");

        CotizacionResponseDTO resultado = cotizacionService.revisarTecnicamente(80, dto);

        assertThat(resultado.getEstado()).isEqualTo(EstadoCotizacion.APROBADA);
        assertThat(prospecto.getEstadoCliente()).isEqualTo("CLIENTE");
        verify(clienteRepository).save(prospecto);

        ArgumentCaptor<UsuarioCliente> ucCaptor = ArgumentCaptor.forClass(UsuarioCliente.class);
        verify(usuarioClienteRepository).save(ucCaptor.capture());
        assertThat(ucCaptor.getValue().getUsername()).isEqualTo("20111222333");
        assertThat(ucCaptor.getValue().getDebeCambiarPassword()).isTrue();
        assertThat(ucCaptor.getValue().getPasswordHash()).isEqualTo("encoded-hash");

        ArgumentCaptor<NotificacionCliente> notifCaptor = ArgumentCaptor.forClass(NotificacionCliente.class);
        verify(notificacionClienteRepository).save(notifCaptor.capture());
        assertThat(notifCaptor.getValue().getTipo()).isEqualTo("ACCESO_CREADO");
    }

    @Test
    @DisplayName("revisarTecnicamente observando cliente con usuario B2B genera notificación COTIZACION_OBSERVADA")
    void revisarTecnicamente_observarClienteConUsuarioB2B_emiteNotificacion() {
        Cotizacion cot = Cotizacion.builder()
                .idCotizacion(81)
                .codigoCotizacion("COT-2026-0081")
                .cliente(clienteFormal)
                .usuarioComercial(comercial1)
                .estado(EstadoCotizacion.EN_REVISION)
                .build();
        UsuarioCliente uc = UsuarioCliente.builder().idUsuarioCliente(5).cliente(clienteFormal).build();

        CotizacionRevisionDTO dto = CotizacionRevisionDTO.builder()
                .idAgenteRevisor(40)
                .estado(EstadoCotizacion.OBSERVADA)
                .motivoObservacion("Falta partida arancelaria")
                .build();

        when(cotizacionRepository.findById(81)).thenReturn(Optional.of(cot));
        when(usuarioRepository.findById(40)).thenReturn(Optional.of(revisorAduanero));
        when(cotizacionRepository.save(any(Cotizacion.class))).thenAnswer(inv -> inv.getArgument(0));
        when(usuarioClienteRepository.findByCliente_IdCliente(2)).thenReturn(Optional.of(uc));

        CotizacionResponseDTO resultado = cotizacionService.revisarTecnicamente(81, dto);

        assertThat(resultado.getEstado()).isEqualTo(EstadoCotizacion.OBSERVADA);
        ArgumentCaptor<NotificacionCliente> notifCaptor = ArgumentCaptor.forClass(NotificacionCliente.class);
        verify(notificacionClienteRepository).save(notifCaptor.capture());
        assertThat(notifCaptor.getValue().getTipo()).isEqualTo("COTIZACION_OBSERVADA");
        assertThat(notifCaptor.getValue().getMensaje()).contains("Falta partida arancelaria");
    }

    @Test
    @DisplayName("revisarTecnicamente validaciones de estado inválido, sin total y sin motivo lanzan BadRequestException")
    void revisarTecnicamente_validacionesNegocio_lanzanBadRequestException() {
        Cotizacion cotSinTotal = Cotizacion.builder()
                .idCotizacion(82)
                .usuarioComercial(comercial1)
                .totalCotizado(BigDecimal.ZERO)
                .build();

        when(cotizacionRepository.findById(82)).thenReturn(Optional.of(cotSinTotal));
        when(usuarioRepository.findById(40)).thenReturn(Optional.of(revisorAduanero));

        assertThatThrownBy(() -> cotizacionService.revisarTecnicamente(82,
                CotizacionRevisionDTO.builder().idAgenteRevisor(40).estado(EstadoCotizacion.PENDIENTE).build()))
                .isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> cotizacionService.revisarTecnicamente(82,
                CotizacionRevisionDTO.builder().idAgenteRevisor(40).estado(EstadoCotizacion.APROBADA).build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("$0.00");

        assertThatThrownBy(() -> cotizacionService.revisarTecnicamente(82,
                CotizacionRevisionDTO.builder().idAgenteRevisor(40).estado(EstadoCotizacion.OBSERVADA).motivoObservacion(" ").build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("motivo");
    }

    @Test
    @DisplayName("revisarTecnicamente sobre cotización ANULADA lanza BadRequestException")
    void revisarTecnicamente_cotizacionAnulada_lanzaBadRequest() {
        Cotizacion cotAnulada = Cotizacion.builder()
                .idCotizacion(83)
                .usuarioComercial(comercial1)
                .totalCotizado(new BigDecimal("1500.00"))
                .estado(EstadoCotizacion.ANULADA)
                .build();

        when(cotizacionRepository.findById(83)).thenReturn(Optional.of(cotAnulada));
        lenient().when(usuarioRepository.findById(40)).thenReturn(Optional.of(revisorAduanero));

        assertThatThrownBy(() -> cotizacionService.revisarTecnicamente(83,
                CotizacionRevisionDTO.builder().idAgenteRevisor(40).estado(EstadoCotizacion.APROBADA).build()))
                .isInstanceOf(BadRequestException.class);
        verify(cotizacionRepository, never()).save(any());
    }

    @Test
    @DisplayName("enviarAGestionAduanera cambia PENDIENTE con monto válido a EN_REVISION")
    void enviarAGestionAduanera_pendienteConTotalPositivo_cambiaAEnRevision() {
        Cotizacion cot = Cotizacion.builder()
                .idCotizacion(90)
                .codigoCotizacion("COT-2026-0090")
                .cliente(prospecto)
                .usuarioComercial(comercial1)
                .estado(EstadoCotizacion.PENDIENTE)
                .totalCotizado(new BigDecimal("750.00"))
                .build();

        when(cotizacionRepository.findById(90)).thenReturn(Optional.of(cot));
        when(cotizacionRepository.save(any(Cotizacion.class))).thenAnswer(inv -> inv.getArgument(0));

        CotizacionResponseDTO res = cotizacionService.enviarAGestionAduanera(90, comercial1);

        assertThat(res.getEstado()).isEqualTo(EstadoCotizacion.EN_REVISION);
        assertThat(res.getObservaciones()).contains("Enviada formalmente a Gestión Aduanera");
    }

    @Test
    @DisplayName("enviarAGestionAduanera en estado inválido o monto cero lanza BadRequestException")
    void enviarAGestionAduanera_estadoOTotalInvalido_lanzaBadRequestException() {
        Cotizacion aprobada = Cotizacion.builder()
                .idCotizacion(91)
                .usuarioComercial(comercial1)
                .estado(EstadoCotizacion.APROBADA)
                .totalCotizado(new BigDecimal("500.00"))
                .build();
        Cotizacion montoCero = Cotizacion.builder()
                .idCotizacion(92)
                .usuarioComercial(comercial1)
                .estado(EstadoCotizacion.PENDIENTE)
                .totalCotizado(BigDecimal.ZERO)
                .build();

        when(cotizacionRepository.findById(91)).thenReturn(Optional.of(aprobada));
        when(cotizacionRepository.findById(92)).thenReturn(Optional.of(montoCero));

        assertThatThrownBy(() -> cotizacionService.enviarAGestionAduanera(91, comercial1))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> cotizacionService.enviarAGestionAduanera(92, comercial1))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("cambiarEstado a APROBADA formaliza cliente existente y notifica nueva aprobación")
    void cambiarEstado_aprobarClienteConUsuario_emiteNotificacionAprobada() {
        Cotizacion cot = Cotizacion.builder()
                .idCotizacion(95)
                .codigoCotizacion("COT-2026-0095")
                .cliente(clienteFormal)
                .usuarioComercial(comercial1)
                .totalCotizado(new BigDecimal("1200.00"))
                .estado(EstadoCotizacion.EN_REVISION)
                .build();
        UsuarioCliente uc = UsuarioCliente.builder().idUsuarioCliente(9).cliente(clienteFormal).build();

        when(cotizacionRepository.findById(95)).thenReturn(Optional.of(cot));
        when(cotizacionRepository.save(any(Cotizacion.class))).thenAnswer(inv -> inv.getArgument(0));
        when(usuarioClienteRepository.findByCliente_IdCliente(2)).thenReturn(Optional.of(uc));

        CotizacionResponseDTO res = cotizacionService.cambiarEstado(95, EstadoCotizacion.APROBADA, null);

        assertThat(res.getEstado()).isEqualTo(EstadoCotizacion.APROBADA);
        ArgumentCaptor<NotificacionCliente> notifCaptor = ArgumentCaptor.forClass(NotificacionCliente.class);
        verify(notificacionClienteRepository).save(notifCaptor.capture());
        assertThat(notifCaptor.getValue().getTipo()).isEqualTo("COTIZACION_APROBADA");
    }

    @Test
    @DisplayName("cambiarEstado sobre cotización ANULADA lanza BadRequestException")
    void cambiarEstado_cotizacionAnulada_lanzaBadRequest() {
        Cotizacion cotAnulada = Cotizacion.builder()
                .idCotizacion(96)
                .usuarioComercial(comercial1)
                .totalCotizado(new BigDecimal("1500.00"))
                .estado(EstadoCotizacion.ANULADA)
                .build();

        when(cotizacionRepository.findById(96)).thenReturn(Optional.of(cotAnulada));

        assertThatThrownBy(() -> cotizacionService.cambiarEstado(96, EstadoCotizacion.APROBADA, null))
                .isInstanceOf(BadRequestException.class);
        verify(cotizacionRepository, never()).save(any());
    }

    @Test
    @DisplayName("cambiarEstado a APROBADA sin asesor o con total nulo/cero lanza BadRequestException")
    void cambiarEstado_aprobarSinTotalOMontoCero_lanzaBadRequest() {
        Cotizacion sinComercial = Cotizacion.builder()
                .idCotizacion(97)
                .usuarioComercial(null)
                .totalCotizado(new BigDecimal("1000.00"))
                .estado(EstadoCotizacion.EN_REVISION)
                .build();
        Cotizacion sinTotal = Cotizacion.builder()
                .idCotizacion(98)
                .usuarioComercial(comercial1)
                .totalCotizado(null)
                .estado(EstadoCotizacion.EN_REVISION)
                .build();
        Cotizacion montoCero = Cotizacion.builder()
                .idCotizacion(99)
                .usuarioComercial(comercial1)
                .totalCotizado(BigDecimal.ZERO)
                .estado(EstadoCotizacion.EN_REVISION)
                .build();

        when(cotizacionRepository.findById(97)).thenReturn(Optional.of(sinComercial));
        when(cotizacionRepository.findById(98)).thenReturn(Optional.of(sinTotal));
        when(cotizacionRepository.findById(99)).thenReturn(Optional.of(montoCero));

        assertThatThrownBy(() -> cotizacionService.cambiarEstado(97, EstadoCotizacion.APROBADA, null))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> cotizacionService.cambiarEstado(98, EstadoCotizacion.APROBADA, null))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> cotizacionService.cambiarEstado(99, EstadoCotizacion.APROBADA, null))
                .isInstanceOf(BadRequestException.class);
        verify(cotizacionRepository, never()).save(any());
    }

    @Test
    @DisplayName("asignarAsesor como AGENTE_COMERCIAL reclama cotización libre o falla si usuario es null")
    void asignarAsesor_agenteComercialOSinUsuario_funcionaORechaza() {
        assertThatThrownBy(() -> cotizacionService.asignarAsesor(1, 10, null))
                .isInstanceOf(AccessDeniedException.class);

        Cotizacion asignada = Cotizacion.builder()
                .idCotizacion(110)
                .codigoCotizacion("COT-2026-0110")
                .cliente(prospecto)
                .usuarioComercial(comercial1)
                .build();

        when(cotizacionRepository.asignarSiSinAsignar(110, comercial1)).thenReturn(1);
        when(cotizacionRepository.findById(110)).thenReturn(Optional.of(asignada));

        CotizacionResponseDTO res = cotizacionService.asignarAsesor(110, null, comercial1);

        assertThat(res.getIdUsuarioComercial()).isEqualTo(10);
    }

    @Test
    @DisplayName("asignarAsesor cuando AGENTE_COMERCIAL reclama cotización registra auditoría")
    void asignarAsesor_agenteComercialReclama_registraAuditoria() {
        Cotizacion asignada = Cotizacion.builder()
                .idCotizacion(112)
                .codigoCotizacion("COT-2026-0112")
                .cliente(prospecto)
                .usuarioComercial(comercial1)
                .build();

        when(cotizacionRepository.asignarSiSinAsignar(112, comercial1)).thenReturn(1);
        when(cotizacionRepository.findById(112)).thenReturn(Optional.of(asignada));

        cotizacionService.asignarAsesor(112, null, comercial1);

        verify(auditoriaService).registrar(eq("COMERCIAL"), eq("ASIGNAR_COTIZACION"), eq("COTIZACION"),
                eq("112"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("asignarAsesor como supervisor valida usuario activo y estado no anulado")
    void asignarAsesor_supervisorConAsesorInactivo_lanzaBadRequestException() {
        Cotizacion cot = Cotizacion.builder().idCotizacion(111).estado(EstadoCotizacion.PENDIENTE).build();
        Usuario asesorInactivo = Usuario.builder().idUsuario(77).estadoActivo(false).build();

        when(cotizacionRepository.findById(111)).thenReturn(Optional.of(cot));
        when(usuarioRepository.findById(77)).thenReturn(Optional.of(asesorInactivo));

        assertThatThrownBy(() -> cotizacionService.asignarAsesor(111, 77, supervisor))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("inactivo");
    }

    @Test
    @DisplayName("anular y eliminar realizan baja lógica a ANULADA y validan pertenencia comercial")
    void eliminar_propietarioYNoPropietario_anulaODeniega() {
        Cotizacion cotPropia = Cotizacion.builder()
                .idCotizacion(120)
                .codigoCotizacion("COT-2026-0120")
                .usuarioComercial(comercial1)
                .estado(EstadoCotizacion.PENDIENTE)
                .build();
        Cotizacion cotSinAsignar = Cotizacion.builder()
                .idCotizacion(121)
                .usuarioComercial(null)
                .estado(EstadoCotizacion.PENDIENTE)
                .build();

        when(cotizacionRepository.findById(120)).thenReturn(Optional.of(cotPropia));
        when(cotizacionRepository.findById(121)).thenReturn(Optional.of(cotSinAsignar));

        cotizacionService.eliminar(120, comercial1);
        assertThat(cotPropia.getEstado()).isEqualTo(EstadoCotizacion.ANULADA);
        verify(cotizacionRepository).save(cotPropia);

        assertThatThrownBy(() -> cotizacionService.anular(121, comercial1))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("buscarPorId con id inexistente lanza ResourceNotFoundException")
    void buscarPorId_inexistente_lanzaResourceNotFoundException() {
        when(cotizacionRepository.findById(404)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cotizacionService.buscarPorId(404, supervisor))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
