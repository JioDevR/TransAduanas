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
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import pe.sga.config.JwtTokenProvider;
import pe.sga.dto.portal.NotificacionClienteDTO;
import pe.sga.dto.portal.PortalAuthResponseDTO;
import pe.sga.dto.portal.PortalCambioPasswordDTO;
import pe.sga.dto.portal.PortalCorreccionPagoDTO;
import pe.sga.dto.portal.PortalCotizacionDTO;
import pe.sga.dto.portal.PortalCotizacionRechazoDTO;
import pe.sga.dto.portal.PortalCotizacionSolicitudDTO;
import pe.sga.dto.portal.PortalExpedienteDTO;
import pe.sga.dto.portal.PortalExpedienteDatosClienteDTO;
import pe.sga.dto.portal.PortalExpedienteSimpleDTO;
import pe.sga.dto.portal.PortalLiquidacionDTO;
import pe.sga.dto.portal.PortalObligacionPagoDTO;
import pe.sga.dto.portal.PortalPagoAnticipoDTO;
import pe.sga.dto.portal.PortalPerfilDTO;
import pe.sga.dto.portal.PortalRegistroVoucherDTO;
import pe.sga.dto.portal.PortalResumenFinancieroDTO;
import pe.sga.dto.request.LoginRequestDTO;
import pe.sga.dto.response.ExpedienteResponseDTO;
import pe.sga.entity.CatalogoMercancia;
import pe.sga.entity.CatalogoPuerto;
import pe.sga.entity.CatalogoTipoCarga;
import pe.sga.entity.Cliente;
import pe.sga.entity.ComprobanteFactura;
import pe.sga.entity.ControlAlmacen;
import pe.sga.entity.Cotizacion;
import pe.sga.entity.CotizacionPago;
import pe.sga.entity.DocumentoAdjunto;
import pe.sga.entity.Expediente;
import pe.sga.entity.ExpedienteEvento;
import pe.sga.entity.LiquidacionFinanciera;
import pe.sga.entity.NotificacionCliente;
import pe.sga.entity.Usuario;
import pe.sga.entity.UsuarioCliente;
import pe.sga.entity.enums.CanalSunat;
import pe.sga.entity.enums.EstadoCotizacion;
import pe.sga.entity.enums.EstadoExpediente;
import pe.sga.entity.enums.EstadoPagoCotizacion;
import pe.sga.entity.enums.TipoAbonoCotizacion;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.CatalogoMercanciaRepository;
import pe.sga.repository.CatalogoPuertoRepository;
import pe.sga.repository.CatalogoTipoCargaRepository;
import pe.sga.repository.ClienteRepository;
import pe.sga.repository.ComprobanteFacturaRepository;
import pe.sga.repository.ControlAlmacenRepository;
import pe.sga.repository.CotizacionPagoRepository;
import pe.sga.repository.CotizacionRepository;
import pe.sga.repository.ExpedienteEventoRepository;
import pe.sga.repository.ExpedienteRepository;
import pe.sga.repository.IDocumentoAdjuntoRepository;
import pe.sga.repository.LiquidacionFinancieraRepository;
import pe.sga.repository.NotificacionClienteRepository;
import pe.sga.repository.UsuarioClienteRepository;
import pe.sga.repository.UsuarioRepository;
import pe.sga.service.impl.CatalogoResolucionService;
import pe.sga.service.impl.PortalServiceImpl;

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
@DisplayName("Pruebas unitarias de PortalServiceImpl")
class PortalServiceImplTest {

    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private UsuarioClienteRepository usuarioClienteRepository;
    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private CotizacionRepository cotizacionRepository;
    @Mock
    private ExpedienteRepository expedienteRepository;
    @Mock
    private CotizacionPagoRepository cotizacionPagoRepository;
    @Mock
    private LiquidacionFinancieraRepository liquidacionFinancieraRepository;
    @Mock
    private ControlAlmacenRepository controlAlmacenRepository;
    @Mock
    private CatalogoMercanciaRepository mercanciaRepository;
    @Mock
    private CatalogoTipoCargaRepository tipoCargaRepository;
    @Mock
    private CatalogoPuertoRepository puertoRepository;
    @Mock
    private IDocumentoAdjuntoRepository documentoRepository;
    @Mock
    private NotificacionClienteRepository notificacionClienteRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtTokenProvider tokenProvider;
    @Mock
    private ExpedienteEventoRepository expedienteEventoRepository;
    @Mock
    private CatalogoResolucionService catalogoResolucionService;
    @Mock
    private IAuditoriaService auditoriaService;
    @Mock
    private ComprobanteFacturaRepository comprobanteFacturaRepository;

    @InjectMocks
    private PortalServiceImpl portalService;

    private Cliente cliente;
    private UsuarioCliente usuarioCliente;

    @BeforeEach
    void setUp() {
        portalService.setDocumentoService(null);
        portalService.setExpedienteEventoRepository(expedienteEventoRepository);
        portalService.setCatalogoResolucionService(catalogoResolucionService);
        portalService.setAuditoriaService(auditoriaService);
        portalService.setComprobanteFacturaRepository(comprobanteFacturaRepository);

        cliente = Cliente.builder()
                .idCliente(10)
                .numeroDocumento("20123456789")
                .razonSocial("Importaciones Andinas S.A.C.")
                .contactoRepresentante("Luis Paredes")
                .direccionFiscal("Av. Argentina 500")
                .correoContacto("luis@andinas.pe")
                .telefonoContacto("999000111")
                .estadoCliente("CLIENTE")
                .estadoActivo(true)
                .build();

        usuarioCliente = UsuarioCliente.builder()
                .idUsuarioCliente(50)
                .cliente(cliente)
                .username("20123456789")
                .passwordHash("hashed-pw")
                .estadoActivo(true)
                .debeCambiarPassword(true)
                .build();
    }

    @Test
    @DisplayName("autenticarCliente con credenciales válidas por RUC genera token y actualiza último acceso")
    void autenticarCliente_credencialesValidas_retornaTokenYActualizaUltimoAcceso() {
        LoginRequestDTO req = LoginRequestDTO.builder()
                .username(" 20123456789 ")
                .password("Secret123")
                .build();

        when(usuarioClienteRepository.findByUsername("20123456789")).thenReturn(Optional.empty());
        when(usuarioClienteRepository.findByCorreoElectronico("20123456789")).thenReturn(List.of());
        when(usuarioClienteRepository.findByCliente_NumeroDocumento("20123456789")).thenReturn(List.of(usuarioCliente));
        when(passwordEncoder.matches("Secret123", "hashed-pw")).thenReturn(true);
        when(tokenProvider.generateTokenForPortal(usuarioCliente)).thenReturn("jwt-portal-token");

        PortalAuthResponseDTO res = portalService.autenticarCliente(req);

        assertThat(res.getToken()).isEqualTo("jwt-portal-token");
        assertThat(res.getTokenType()).isEqualTo("Bearer");
        assertThat(res.getIdCliente()).isEqualTo(10);
        assertThat(res.getRuc()).isEqualTo("20123456789");
        assertThat(res.getDebeCambiarPassword()).isTrue();
        assertThat(usuarioCliente.getUltimoAcceso()).isNotNull();
        verify(usuarioClienteRepository).save(usuarioCliente);
        verify(auditoriaService).registrarConActor(eq("20123456789"), eq("CLIENTE_PORTAL"),
                eq("PORTAL_B2B"), eq("LOGIN_PORTAL_EXITOSO"), eq("USUARIO_CLIENTE"), eq("50"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("autenticarCliente con usuario inexistente, inactivo o clave incorrecta lanza BadCredentialsException")
    void autenticarCliente_cuentaInvalida_lanzaBadCredentialsException() {
        LoginRequestDTO req = LoginRequestDTO.builder().username("noexiste").password("123").build();
        when(usuarioClienteRepository.findByUsername("noexiste")).thenReturn(Optional.empty());
        when(usuarioClienteRepository.findByCorreoElectronico("noexiste")).thenReturn(List.of());
        when(usuarioClienteRepository.findByCliente_NumeroDocumento("noexiste")).thenReturn(List.of());

        assertThatThrownBy(() -> portalService.autenticarCliente(req))
                .isInstanceOf(BadCredentialsException.class);

        usuarioCliente.setEstadoActivo(false);
        when(usuarioClienteRepository.findByUsername("20123456789")).thenReturn(Optional.of(usuarioCliente));
        assertThatThrownBy(() -> portalService.autenticarCliente(new LoginRequestDTO("20123456789", "123")))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("inactiva");

        usuarioCliente.setEstadoActivo(true);
        cliente.setEstadoActivo(false);
        assertThatThrownBy(() -> portalService.autenticarCliente(new LoginRequestDTO("20123456789", "123")))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("empresa cliente");

        cliente.setEstadoActivo(true);
        when(passwordEncoder.matches("bad", "hashed-pw")).thenReturn(false);
        assertThatThrownBy(() -> portalService.autenticarCliente(new LoginRequestDTO("20123456789", "bad")))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    @DisplayName("autenticarCliente con correo compartido por dos clientes resuelve por lista y evita HTTP 500")
    void autenticarCliente_correoCompartidoPorDosClientes_noLanza500() {
        Cliente cliente2 = Cliente.builder()
                .idCliente(11)
                .numeroDocumento("20999888777")
                .razonSocial("Exportaciones Norte S.A.C.")
                .correoContacto("luis@andinas.pe")
                .estadoActivo(true)
                .build();
        UsuarioCliente uc2 = UsuarioCliente.builder()
                .idUsuarioCliente(51)
                .cliente(cliente2)
                .username("20999888777")
                .passwordHash("hashed-pw-2")
                .estadoActivo(true)
                .debeCambiarPassword(false)
                .build();

        when(usuarioClienteRepository.findByUsername("luis@andinas.pe")).thenReturn(Optional.empty());
        when(usuarioClienteRepository.findByCorreoElectronico("luis@andinas.pe")).thenReturn(List.of(usuarioCliente, uc2));

        // Si ambas cuentas activas comparten correo y ninguna o más de una coincide con la clave -> BadCredentialsException (no 500)
        when(passwordEncoder.matches("wrong", "hashed-pw")).thenReturn(false);
        when(passwordEncoder.matches("wrong", "hashed-pw-2")).thenReturn(false);
        assertThatThrownBy(() -> portalService.autenticarCliente(new LoginRequestDTO("luis@andinas.pe", "wrong")))
                .isInstanceOf(BadCredentialsException.class);

        when(passwordEncoder.matches("same-pw", "hashed-pw")).thenReturn(true);
        when(passwordEncoder.matches("same-pw", "hashed-pw-2")).thenReturn(true);
        assertThatThrownBy(() -> portalService.autenticarCliente(new LoginRequestDTO("luis@andinas.pe", "same-pw")))
                .isInstanceOf(BadCredentialsException.class);

        // Si solo una cuenta activa coincide con la contraseña -> autentica sin error 500
        when(passwordEncoder.matches("Secret2", "hashed-pw")).thenReturn(false);
        when(passwordEncoder.matches("Secret2", "hashed-pw-2")).thenReturn(true);
        when(tokenProvider.generateTokenForPortal(uc2)).thenReturn("jwt-uc2");

        PortalAuthResponseDTO res = portalService.autenticarCliente(new LoginRequestDTO("luis@andinas.pe", "Secret2"));
        assertThat(res.getToken()).isEqualTo("jwt-uc2");
        assertThat(res.getIdCliente()).isEqualTo(11);
    }

    @Test
    @DisplayName("obtenerPerfil y obtenerUsuarioClientePorUsername mapean y resuelven usuario B2B")
    void obtenerPerfilYUsuario_datosValidos_retornaPerfilCorrecto() {
        PortalPerfilDTO perfil = portalService.obtenerPerfil(usuarioCliente);

        assertThat(perfil.getIdUsuario()).isEqualTo(50);
        assertThat(perfil.getRuc()).isEqualTo("20123456789");
        assertThat(perfil.getRazonSocial()).isEqualTo("Importaciones Andinas S.A.C.");
        assertThat(perfil.getDebeCambiarPassword()).isTrue();

        when(usuarioClienteRepository.findByUsername("desconocido")).thenReturn(Optional.empty());
        when(usuarioClienteRepository.findByCorreoElectronico("desconocido")).thenReturn(List.of());
        when(usuarioClienteRepository.findByCliente_NumeroDocumento("desconocido")).thenReturn(List.of());

        assertThatThrownBy(() -> portalService.obtenerUsuarioClientePorUsername("desconocido"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("buscarCotizacionPorId con cotización de otra empresa lanza ResourceNotFoundException")
    void buscarCotizacionPorId_otraEmpresa_lanzaResourceNotFoundException() {
        Cliente otroCliente = Cliente.builder().idCliente(999).build();
        Cotizacion cot = Cotizacion.builder().idCotizacion(1).cliente(otroCliente).build();
        when(cotizacionRepository.findById(1)).thenReturn(Optional.of(cot));

        assertThatThrownBy(() -> portalService.buscarCotizacionPorId(10, 1))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("no pertenece");
    }

    @Test
    @DisplayName("solicitarCotizacion crea solicitud sin asignar en PENDIENTE y normaliza transporte")
    void solicitarCotizacion_conTransporteYCatalogos_creaCotizacionPendiente() {
        PortalCotizacionSolicitudDTO dto = PortalCotizacionSolicitudDTO.builder()
                .idMercancia(1)
                .idTipoCarga(2)
                .idPuertoEnvio(3)
                .idPuertoDestino(4)
                .regimenAduanero("importacion_definitiva")
                .servicioTransporte(true)
                .origenDepartamento(" callao ")
                .origenProvincia(" callao ")
                .destinoDepartamento(" lima ")
                .destinoProvincia(" miraflores ")
                .valorFob(new BigDecimal("15000.129"))
                .montoFleteEstimado(new BigDecimal("1200.5"))
                .validezDias(null)
                .observaciones("Carga urgente")
                .build();

        String expectedCode = String.format("COT-%d-0001", LocalDate.now().getYear());

        when(clienteRepository.findById(10)).thenReturn(Optional.of(cliente));
        when(cotizacionRepository.count()).thenReturn(0L);
        when(cotizacionRepository.existsByCodigoCotizacion(expectedCode)).thenReturn(false);
        when(mercanciaRepository.findById(1)).thenReturn(Optional.of(CatalogoMercancia.builder().idMercancia(1).nombre("Textiles").build()));
        when(tipoCargaRepository.findById(2)).thenReturn(Optional.of(CatalogoTipoCarga.builder().idTipoCarga(2).nombre("LCL").build()));
        when(puertoRepository.findById(3)).thenReturn(Optional.of(CatalogoPuerto.builder().idPuerto(3).nombre("Miami").build()));
        when(puertoRepository.findById(4)).thenReturn(Optional.of(CatalogoPuerto.builder().idPuerto(4).nombre("Callao").build()));
        when(cotizacionRepository.save(any(Cotizacion.class))).thenAnswer(inv -> {
            Cotizacion c = inv.getArgument(0);
            c.setIdCotizacion(300);
            return c;
        });

        PortalCotizacionDTO res = portalService.solicitarCotizacion(10, dto, 50);

        assertThat(res.getIdCotizacion()).isEqualTo(300);
        assertThat(res.getCodigoCotizacion()).isEqualTo(expectedCode);
        assertThat(res.getEstado()).isEqualTo("PENDIENTE");
        assertThat(res.getIdUsuarioComercial()).isNull();
        assertThat(res.getValidezDias()).isEqualTo(15);
        assertThat(res.getValorFob()).isEqualByComparingTo("15000.13");
        assertThat(res.getOrigenDepartamento()).isEqualTo("CALLAO");
        assertThat(res.getDestinoProvincia()).isEqualTo("MIRAFLORES");
        assertThat(res.getObservaciones()).contains("Solicitud generada desde el Portal del Cliente: Carga urgente");

        verify(catalogoResolucionService).enriquecerCotizacion(any(Cotizacion.class));
        verify(auditoriaService).registrar(eq("PORTAL_B2B"), eq("SOLICITAR_COTIZACION_PORTAL"),
                eq("COTIZACION"), eq("300"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("aceptarCotizacion en estado APROBADA actualiza saldo pendiente y observaciones")
    void aceptarCotizacion_aprobadaSinAceptacionPrevia_aceptaCorrectamente() {
        Cotizacion cot = Cotizacion.builder()
                .idCotizacion(20)
                .codigoCotizacion("COT-2026-0020")
                .cliente(cliente)
                .estado(EstadoCotizacion.APROBADA)
                .estadoPago("SIN_PAGO")
                .totalCotizado(new BigDecimal("2500.00"))
                .totalAbonado(BigDecimal.ZERO)
                .observaciones("Aprobada")
                .build();

        when(cotizacionRepository.findById(20)).thenReturn(Optional.of(cot));
        when(cotizacionRepository.save(any(Cotizacion.class))).thenAnswer(inv -> inv.getArgument(0));

        PortalCotizacionDTO res = portalService.aceptarCotizacion(10, 20);

        assertThat(res.getAceptadaPorCliente()).isTrue();
        assertThat(res.getSaldoPendiente()).isEqualByComparingTo("2500.00");
        assertThat(res.getObservaciones()).contains("Aceptada formalmente por el cliente vía Portal B2B");
    }

    @Test
    @DisplayName("aceptarCotizacion no aprobada o ya aceptada lanza BadRequestException")
    void aceptarCotizacion_estadoInvalidoOYaAceptada_lanzaBadRequestException() {
        Cotizacion pendiente = Cotizacion.builder().idCotizacion(21).cliente(cliente).estado(EstadoCotizacion.PENDIENTE).build();
        Cotizacion yaAceptada = Cotizacion.builder()
                .idCotizacion(22).cliente(cliente).estado(EstadoCotizacion.APROBADA)
                .observaciones("Aceptada formalmente por el cliente vía Portal B2B").build();

        when(cotizacionRepository.findById(21)).thenReturn(Optional.of(pendiente));
        when(cotizacionRepository.findById(22)).thenReturn(Optional.of(yaAceptada));

        assertThatThrownBy(() -> portalService.aceptarCotizacion(10, 21))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> portalService.aceptarCotizacion(10, 22))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("aceptada previamente");
    }

    @Test
    @DisplayName("rechazarCotizacion con acción OBSERVAR devuelve a OBSERVADA y con RECHAZAR marca RECHAZADA")
    void rechazarCotizacion_observarORechazar_actualizaEstadoSegunAccion() {
        Cotizacion cot = Cotizacion.builder()
                .idCotizacion(25)
                .codigoCotizacion("COT-2026-0025")
                .cliente(cliente)
                .estado(EstadoCotizacion.APROBADA)
                .totalAbonado(BigDecimal.ZERO)
                .build();

        when(cotizacionRepository.findById(25)).thenReturn(Optional.of(cot));
        when(cotizacionRepository.save(any(Cotizacion.class))).thenAnswer(inv -> inv.getArgument(0));

        PortalCotizacionDTO observada = portalService.rechazarCotizacion(10, 25,
                new PortalCotizacionRechazoDTO("Ajustar flete", "OBSERVAR"));
        assertThat(observada.getEstado()).isEqualTo("OBSERVADA");
        assertThat(observada.getMotivoObservacion()).contains("[Solicitud de ajuste B2B]");

        cot.setEstado(EstadoCotizacion.APROBADA);
        PortalCotizacionDTO rechazada = portalService.rechazarCotizacion(10, 25,
                new PortalCotizacionRechazoDTO("Muy caro", "RECHAZAR"));
        assertThat(rechazada.getEstado()).isEqualTo("RECHAZADA");
        assertThat(rechazada.getMotivoObservacion()).contains("[Rechazada por cliente B2B]");
    }

    @Test
    @DisplayName("rechazarCotizacion con abonos previos lanza BadRequestException")
    void rechazarCotizacion_conAbonosPrevios_lanzaBadRequestException() {
        Cotizacion cot = Cotizacion.builder()
                .idCotizacion(26).cliente(cliente).estado(EstadoCotizacion.APROBADA)
                .totalAbonado(new BigDecimal("100.00")).build();
        when(cotizacionRepository.findById(26)).thenReturn(Optional.of(cot));

        assertThatThrownBy(() -> portalService.rechazarCotizacion(10, 26, new PortalCotizacionRechazoDTO()))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("listarExpedientes mapea datos de almacén, eventos y transporte solicitado")
    void listarExpedientes_conAlmacenYTransporte_mapeaCompleto() {
        Expediente exp = Expediente.builder()
                .idExpediente(70)
                .codigoExpediente("EXP-2026-0070")
                .cliente(cliente)
                .estadoExpediente(EstadoExpediente.EN_TRAMITE)
                .canalSunat(CanalSunat.VERDE)
                .transporteSolicitado(true)
                .transporteTipoTraslado("LOCAL")
                .transporteDireccionLlegada("Av. Industrial 900")
                .build();
        ControlAlmacen almacen = ControlAlmacen.builder()
                .idControlAlmacen(1)
                .expediente(exp)
                .depositoTemporal("NEPTUNIA")
                .fechaLimiteRetiro(LocalDate.now().plusDays(5))
                .estadoAlmacen("EN_CUSTODIA")
                .build();
        ExpedienteEvento evento = ExpedienteEvento.builder()
                .idEvento(1).codigoEstado("NUMERADO").titulo("DAM Numerada").fechaEvento(LocalDateTime.now()).build();

        when(clienteRepository.existsById(10)).thenReturn(true);
        when(expedienteRepository.findByCliente_IdCliente(10)).thenReturn(List.of(exp));
        when(controlAlmacenRepository.findByExpediente_IdExpedienteIn(List.of(70))).thenReturn(List.of(almacen));
        when(expedienteEventoRepository.findByExpediente_IdExpedienteOrderByFechaEventoAscIdEventoAsc(70))
                .thenReturn(List.of(evento));

        List<PortalExpedienteDTO> res = portalService.listarExpedientes(10);

        assertThat(res).hasSize(1);
        PortalExpedienteDTO dto = res.get(0);
        assertThat(dto.getTieneAlmacen()).isTrue();
        assertThat(dto.getDepositoTemporal()).isEqualTo("NEPTUNIA");
        assertThat(dto.getDiasRestantesAlmacen()).isEqualTo(5L);
        assertThat(dto.getTieneTransporte()).isTrue();
        assertThat(dto.getEstadoTransporte()).isEqualTo("SOLICITADO");
        assertThat(dto.getEventos()).hasSize(1);
    }

    @Test
    @DisplayName("crearExpedienteSimple genera expediente, evento inicial y notificación cuando tiene pago aprobado")
    void crearExpedienteSimple_cotizacionAprobadaYPagada_creaExpedienteYEvento() {
        Cotizacion cot = Cotizacion.builder()
                .idCotizacion(40)
                .codigoCotizacion("COT-2026-0040")
                .cliente(cliente)
                .estado(EstadoCotizacion.APROBADA)
                .estadoPago("ADELANTO_APROBADO")
                .regimenAduanero("IMPORTACION_DEFINITIVA")
                .build();
        PortalExpedienteSimpleDTO dto = PortalExpedienteSimpleDTO.builder()
                .idCotizacion(40)
                .contactoExteriorNombre("John Doe")
                .contactoExteriorTelefono("+1-555-1234")
                .contactoExteriorCorreo("john@supplier.com")
                .numeroContenedor("MSKU1234567")
                .build();

        String expectedExp = String.format("EXP-%d-0001", LocalDate.now().getYear());

        when(clienteRepository.existsById(10)).thenReturn(true);
        when(clienteRepository.findById(10)).thenReturn(Optional.of(cliente));
        when(cotizacionRepository.findById(40)).thenReturn(Optional.of(cot));
        when(expedienteRepository.existsByCotizacion_IdCotizacion(40)).thenReturn(false);
        when(expedienteRepository.count()).thenReturn(0L);
        when(expedienteRepository.existsByCodigoExpediente(expectedExp)).thenReturn(false);
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> {
            Expediente e = inv.getArgument(0);
            e.setIdExpediente(700);
            return e;
        });

        PortalExpedienteDTO res = portalService.crearExpedienteSimple(10, dto, 50);

        assertThat(res.getIdExpediente()).isEqualTo(700);
        assertThat(res.getCodigoExpediente()).isEqualTo(expectedExp);
        assertThat(res.getPendienteAsignacionAgente()).isTrue();
        assertThat(res.getContactoExteriorNombre()).isEqualTo("John Doe");

        verify(expedienteEventoRepository).save(any(ExpedienteEvento.class));
        verify(notificacionClienteRepository).save(any(NotificacionCliente.class));
    }

    @Test
    @DisplayName("crearExpedienteSimple sin pago aprobado o con expediente existente lanza BadRequestException")
    void crearExpedienteSimple_sinPagoOExpedienteDuplicado_lanzaBadRequestException() {
        Cotizacion sinPago = Cotizacion.builder()
                .idCotizacion(41).cliente(cliente).estado(EstadoCotizacion.APROBADA).estadoPago("SIN_PAGO").build();
        Cotizacion conExp = Cotizacion.builder()
                .idCotizacion(42).codigoCotizacion("COT-42").cliente(cliente).estado(EstadoCotizacion.APROBADA).estadoPago("PAGADO_TOTAL").build();

        when(clienteRepository.existsById(10)).thenReturn(true);
        when(cotizacionRepository.findById(41)).thenReturn(Optional.of(sinPago));
        when(cotizacionPagoRepository.existsByCotizacion_IdCotizacionAndEstadoPago(41, EstadoPagoCotizacion.APROBADO))
                .thenReturn(false);
        when(cotizacionRepository.findById(42)).thenReturn(Optional.of(conExp));
        when(expedienteRepository.existsByCotizacion_IdCotizacion(42)).thenReturn(true);

        assertThatThrownBy(() -> portalService.crearExpedienteSimple(10,
                PortalExpedienteSimpleDTO.builder().idCotizacion(41).contactoExteriorNombre("A").build(), 50))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("anticipo");

        assertThatThrownBy(() -> portalService.crearExpedienteSimple(10,
                PortalExpedienteSimpleDTO.builder().idCotizacion(42).contactoExteriorNombre("A").build(), 50))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Ya existe un expediente");
    }

    @Test
    @DisplayName("actualizarDatosClienteExpediente actualiza contacto exterior y bloquea expedientes cerrados")
    void actualizarDatosClienteExpediente_abiertoOCerrado_actualizaOBloquea() {
        Expediente abierto = Expediente.builder()
                .idExpediente(80).codigoExpediente("EXP-80").cliente(cliente)
                .estadoExpediente(EstadoExpediente.EN_TRAMITE).build();
        Expediente cerrado = Expediente.builder()
                .idExpediente(81).cliente(cliente).estadoExpediente(EstadoExpediente.CERRADO).build();

        when(expedienteRepository.findById(80)).thenReturn(Optional.of(abierto));
        when(expedienteRepository.findById(81)).thenReturn(Optional.of(cerrado));
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> inv.getArgument(0));

        PortalExpedienteDatosClienteDTO dto = PortalExpedienteDatosClienteDTO.builder()
                .contactoExteriorNombre(" Jane Smith ")
                .contactoExteriorTelefono("999")
                .contactoExteriorCorreo("jane@ext.com")
                .numeroContenedor("CONT-1")
                .naveViaje("MSC V1")
                .build();

        PortalExpedienteDTO res = portalService.actualizarDatosClienteExpediente(10, 80, dto);
        assertThat(res.getContactoExteriorNombre()).isEqualTo("Jane Smith");
        assertThat(res.getNumeroContenedor()).isEqualTo("CONT-1");

        assertThatThrownBy(() -> portalService.actualizarDatosClienteExpediente(10, 81, dto))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("obtenerExpedienteParaInformePdf retorna datos de conformidad o falla si no pertenece")
    void obtenerExpedienteParaInformePdf_propioYAgeno_retornaOFalla() {
        Expediente exp = Expediente.builder()
                .idExpediente(85)
                .codigoExpediente("EXP-85")
                .cliente(cliente)
                .numeroDam("118-2026-10-0001")
                .canalSunat(CanalSunat.VERDE)
                .receptorConformidadNombre("Carlos")
                .build();
        when(expedienteRepository.findById(85)).thenReturn(Optional.of(exp));

        ExpedienteResponseDTO res = portalService.obtenerExpedienteParaInformePdf(10, 85);
        assertThat(res.getNumeroDam()).isEqualTo("118-2026-10-0001");
        assertThat(res.getReceptorConformidadNombre()).isEqualTo("Carlos");

        assertThatThrownBy(() -> portalService.obtenerExpedienteParaInformePdf(999, 85))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("obtenerResumenFinanciero consolida totales de cotizaciones, liquidaciones y contadores")
    void obtenerResumenFinanciero_conMovimientos_consolidaTotales() {
        Cotizacion c1 = Cotizacion.builder()
                .estado(EstadoCotizacion.APROBADA)
                .totalCotizado(new BigDecimal("1000.00"))
                .totalAbonado(new BigDecimal("400.00"))
                .saldoPendiente(new BigDecimal("600.00"))
                .build();
        Cotizacion c2Anulada = Cotizacion.builder()
                .estado(EstadoCotizacion.ANULADA)
                .totalCotizado(BigDecimal.ZERO)
                .build();
        LiquidacionFinanciera liq = LiquidacionFinanciera.builder()
                .totalGeneralPen(new BigDecimal("3750.00"))
                .totalGeneralUsd(new BigDecimal("1000.00"))
                .montoDetraccion(new BigDecimal("450.00"))
                .build();
        Expediente expActivo = Expediente.builder().estadoExpediente(EstadoExpediente.EN_TRAMITE).build();
        Expediente expCerrado = Expediente.builder().estadoExpediente(EstadoExpediente.CERRADO).build();
        CotizacionPago pagoPend = CotizacionPago.builder().estadoPago(EstadoPagoCotizacion.PENDIENTE_REVISION).build();

        when(clienteRepository.existsById(10)).thenReturn(true);
        when(cotizacionRepository.findByCliente_IdCliente(10)).thenReturn(List.of(c1, c2Anulada));
        when(liquidacionFinancieraRepository.findByExpediente_Cliente_IdCliente(10)).thenReturn(List.of(liq));
        when(expedienteRepository.findByCliente_IdCliente(10)).thenReturn(List.of(expActivo, expCerrado));
        when(cotizacionPagoRepository.findByCotizacion_Cliente_IdClienteOrderByFechaRegistroDesc(10))
                .thenReturn(List.of(pagoPend));

        PortalResumenFinancieroDTO res = portalService.obtenerResumenFinanciero(10);

        assertThat(res.getTotalCotizadoUsd()).isEqualByComparingTo("1000.00");
        assertThat(res.getTotalAbonadoUsd()).isEqualByComparingTo("400.00");
        assertThat(res.getSaldoPendienteUsd()).isEqualByComparingTo("600.00");
        assertThat(res.getTotalLiquidacionesPen()).isEqualByComparingTo("3750.00");
        assertThat(res.getTotalDetraccionesPen()).isEqualByComparingTo("450.00");
        assertThat(res.getCotizacionesActivas()).isEqualTo(1L);
        assertThat(res.getExpedientesEnTransito()).isEqualTo(1L);
        assertThat(res.getPagosPendientesRevision()).isEqualTo(1L);
    }

    @Test
    @DisplayName("listarObligacionesPendientes incluye anticipos aceptados y expedientes con saldo")
    void listarObligacionesPendientes_conAnticipoAceptadoYExpediente_retornaObligaciones() {
        Cotizacion cotAnticipo = Cotizacion.builder()
                .idCotizacion(1)
                .codigoCotizacion("COT-1")
                .estado(EstadoCotizacion.APROBADA)
                .observaciones("Aceptada formalmente por el cliente")
                .totalCotizado(new BigDecimal("1000.00"))
                .totalAbonado(BigDecimal.ZERO)
                .saldoPendiente(new BigDecimal("1000.00"))
                .estadoPago("SIN_PAGO")
                .fechaEmision(LocalDate.now())
                .build();
        Cotizacion cotNoAceptada = Cotizacion.builder()
                .idCotizacion(2)
                .codigoCotizacion("COT-2")
                .estado(EstadoCotizacion.APROBADA)
                .estadoPago("SIN_PAGO")
                .totalCotizado(new BigDecimal("500.00"))
                .totalAbonado(BigDecimal.ZERO)
                .build();
        Cotizacion cotConExp = Cotizacion.builder()
                .idCotizacion(3)
                .codigoCotizacion("COT-3")
                .estado(EstadoCotizacion.APROBADA)
                .totalCotizado(new BigDecimal("2000.00"))
                .totalAbonado(new BigDecimal("800.00"))
                .saldoPendiente(new BigDecimal("1200.00"))
                .estadoPago("ADELANTO_APROBADO")
                .build();
        Expediente exp = Expediente.builder()
                .idExpediente(30)
                .codigoExpediente("EXP-30")
                .cotizacion(cotConExp)
                .canalSunat(CanalSunat.NARANJA)
                .build();
        LiquidacionFinanciera liq = LiquidacionFinanciera.builder()
                .idLiquidacion(5)
                .expediente(exp)
                .totalGeneralUsd(new BigDecimal("300.00"))
                .build();

        when(clienteRepository.existsById(10)).thenReturn(true);
        when(cotizacionRepository.findByCliente_IdCliente(10)).thenReturn(List.of(cotAnticipo, cotNoAceptada, cotConExp));
        when(expedienteRepository.findByCliente_IdCliente(10)).thenReturn(List.of(exp));
        when(liquidacionFinancieraRepository.findByExpediente_Cliente_IdCliente(10)).thenReturn(List.of(liq));

        List<PortalObligacionPagoDTO> res = portalService.listarObligacionesPendientes(10);

        assertThat(res).hasSize(2);
        assertThat(res.get(0).getTipoObligacion()).isEqualTo("ANTICIPO_COTIZACION");
        assertThat(res.get(0).getMontoSugeridoAnticipoUsd()).isEqualByComparingTo("350.00");
        assertThat(res.get(1).getTipoObligacion()).isEqualTo("EXPEDIENTE_HEREDADO");
        assertThat(res.get(1).getSaldoPendienteUsd()).isEqualByComparingTo("1500.00");
    }

    @Test
    @DisplayName("registrarVoucherPago para LIQUIDACION_EXPEDIENTE actualiza liquidación a EN_CONCILIACION")
    void registrarVoucherPago_liquidacionExpediente_actualizaEstadoEnConciliacion() {
        Expediente exp = Expediente.builder().idExpediente(10).cliente(cliente).build();
        LiquidacionFinanciera liq = LiquidacionFinanciera.builder()
                .idLiquidacion(9)
                .codigoLiquidacion("LIQ-2026-0009")
                .expediente(exp)
                .tipoCambio(new BigDecimal("3.8000"))
                .build();
        DocumentoAdjunto doc = DocumentoAdjunto.builder().idDocumento(55).nombreOriginal("voucher.jpg").cliente(cliente).activo(true).build();

        PortalRegistroVoucherDTO dto = PortalRegistroVoucherDTO.builder()
                .tipoObligacion("LIQUIDACION_EXPEDIENTE")
                .idReferencia(9)
                .montoAbonado(new BigDecimal("500.00"))
                .metodoPago("TRANSFERENCIA")
                .bancoOrigen("BCP")
                .bancoDestino("BBVA")
                .numeroOperacion("OP-LIQ-1")
                .fechaOperacion(LocalDate.of(2026, 6, 10))
                .idDocumentoComprobante(55)
                .build();

        when(liquidacionFinancieraRepository.findById(9)).thenReturn(Optional.of(liq));
        when(documentoRepository.findByIdDocumentoAndActivoTrue(55)).thenReturn(Optional.of(doc));

        PortalPagoAnticipoDTO res = portalService.registrarVoucherPago(10, dto, 50);

        assertThat(res.getCodigoPago()).isEqualTo("LIQ-PAG-9");
        assertThat(res.getEstadoPago()).isEqualTo("EN_CONCILIACION");
        assertThat(res.getMoneda()).isEqualTo("USD");
        assertThat(res.getMontoEquivalentePen()).isEqualByComparingTo("1900.00");
        assertThat(liq.getEstadoPago()).isEqualTo("EN_CONCILIACION");
        verify(liquidacionFinancieraRepository).save(liq);
    }

    @Test
    @DisplayName("registrarVoucherPago valida anticipo mínimo mayor al 30% cuando es primer abono parcial")
    void registrarVoucherPago_anticipoInicialMenorOIgualAl30PorCiento_lanzaBadRequestException() {
        Cotizacion cot = Cotizacion.builder()
                .idCotizacion(15)
                .codigoCotizacion("COT-15")
                .cliente(cliente)
                .totalCotizado(new BigDecimal("1000.00"))
                .totalAbonado(BigDecimal.ZERO)
                .saldoPendiente(new BigDecimal("1000.00"))
                .build();

        PortalRegistroVoucherDTO dto = PortalRegistroVoucherDTO.builder()
                .tipoObligacion("ANTICIPO_COTIZACION")
                .idReferencia(15)
                .montoAbonado(new BigDecimal("300.00"))
                .metodoPago("TRANSFERENCIA")
                .bancoDestino("BCP")
                .numeroOperacion("OP-1")
                .fechaOperacion(LocalDate.now())
                .build();

        when(cotizacionRepository.findById(15)).thenReturn(Optional.of(cot));

        assertThatThrownBy(() -> portalService.registrarVoucherPago(10, dto, 50))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("30%");
    }

    @Test
    @DisplayName("registrarVoucherPago para ANTICIPO_COTIZACION válido guarda pago total y actualiza estadoPago")
    void registrarVoucherPago_anticipoValidoQueCubreSaldo_guardaComoPagoTotal() {
        Cotizacion cot = Cotizacion.builder()
                .idCotizacion(16)
                .codigoCotizacion("COT-16")
                .cliente(cliente)
                .totalCotizado(new BigDecimal("1000.00"))
                .totalAbonado(BigDecimal.ZERO)
                .saldoPendiente(new BigDecimal("1000.00"))
                .estadoPago("SIN_PAGO")
                .build();
        String prefix = "PAG-COT-" + LocalDate.now().getYear() + "-";

        PortalRegistroVoucherDTO dto = PortalRegistroVoucherDTO.builder()
                .tipoObligacion("ANTICIPO_COTIZACION")
                .idReferencia(16)
                .montoAbonado(new BigDecimal("1000.00"))
                .metodoPago("TRANSFERENCIA")
                .bancoDestino("BCP")
                .numeroOperacion("OP-FULL-1")
                .fechaOperacion(LocalDate.now())
                .build();

        when(cotizacionRepository.findById(16)).thenReturn(Optional.of(cot));
        when(cotizacionPagoRepository.findUltimoPagoPorPrefijo(prefix)).thenReturn(Optional.empty());
        when(cotizacionPagoRepository.count()).thenReturn(0L);
        when(cotizacionPagoRepository.existsByCodigoPago(prefix + "0001")).thenReturn(false);
        when(usuarioRepository.findFirstByOrderByIdUsuarioAsc()).thenReturn(Optional.of(Usuario.builder().idUsuario(1).build()));
        when(cotizacionPagoRepository.save(any(CotizacionPago.class))).thenAnswer(inv -> {
            CotizacionPago p = inv.getArgument(0);
            p.setIdPago(400);
            return p;
        });

        PortalPagoAnticipoDTO res = portalService.registrarVoucherPago(10, dto, 50);

        assertThat(res.getIdPago()).isEqualTo(400);
        assertThat(res.getTipoAbono()).isEqualTo(TipoAbonoCotizacion.PAGO_TOTAL.name());
        assertThat(cot.getEstadoPago()).isEqualTo("PENDIENTE_REVISION");
        verify(cotizacionRepository).save(cot);
    }

    @Test
    @DisplayName("corregirPagoAnticipo subsana pago OBSERVADO y rechaza pagos ya aprobados")
    void corregirPagoAnticipo_observadoYAprobado_subsanaORechaza() {
        Cotizacion cot = Cotizacion.builder().idCotizacion(17).codigoCotizacion("COT-17").cliente(cliente).estadoPago("OBSERVADO").build();
        CotizacionPago pagoObs = CotizacionPago.builder()
                .idPago(90)
                .cotizacion(cot)
                .estadoPago(EstadoPagoCotizacion.OBSERVADO)
                .build();
        CotizacionPago pagoAprob = CotizacionPago.builder()
                .idPago(91)
                .cotizacion(cot)
                .estadoPago(EstadoPagoCotizacion.APROBADO)
                .build();

        PortalCorreccionPagoDTO dto = PortalCorreccionPagoDTO.builder()
                .montoAbonado(new BigDecimal("500.00"))
                .moneda("USD")
                .metodoPago("TRANSFERENCIA")
                .bancoDestino("BBVA")
                .numeroOperacion("OP-FIX")
                .fechaOperacion(LocalDate.now())
                .observaciones("Voucher nítido")
                .build();

        when(cotizacionPagoRepository.findById(90)).thenReturn(Optional.of(pagoObs));
        when(cotizacionPagoRepository.findById(91)).thenReturn(Optional.of(pagoAprob));
        when(cotizacionPagoRepository.save(any(CotizacionPago.class))).thenAnswer(inv -> inv.getArgument(0));

        PortalPagoAnticipoDTO res = portalService.corregirPagoAnticipo(10, 90, dto, 50);
        assertThat(res.getEstadoPago()).isEqualTo("PENDIENTE_REVISION");
        assertThat(res.getObservacionFinanzas()).contains("Subsanado por cliente");

        assertThatThrownBy(() -> portalService.corregirPagoAnticipo(10, 91, dto, 50))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("registrarVoucherPago con documento de otro cliente lanza AccessDeniedException en liquidación y anticipo")
    void registrarVoucherPago_documentoDeOtroCliente_lanzaAccessDeniedOException() {
        Cliente otroCliente = Cliente.builder().idCliente(999).razonSocial("Otra Empresa S.A.C.").build();
        DocumentoAdjunto docAjeno = DocumentoAdjunto.builder()
                .idDocumento(88)
                .nombreOriginal("voucher-ajeno.pdf")
                .cliente(otroCliente)
                .activo(true)
                .build();

        Expediente expPropio = Expediente.builder().idExpediente(10).cliente(cliente).build();
        LiquidacionFinanciera liqPropia = LiquidacionFinanciera.builder()
                .idLiquidacion(9)
                .codigoLiquidacion("LIQ-2026-0009")
                .expediente(expPropio)
                .tipoCambio(new BigDecimal("3.8000"))
                .build();

        PortalRegistroVoucherDTO dtoLiq = PortalRegistroVoucherDTO.builder()
                .tipoObligacion("LIQUIDACION_EXPEDIENTE")
                .idReferencia(9)
                .montoAbonado(new BigDecimal("500.00"))
                .metodoPago("TRANSFERENCIA")
                .bancoOrigen("BCP")
                .bancoDestino("BBVA")
                .numeroOperacion("OP-IDOR-1")
                .fechaOperacion(LocalDate.of(2026, 6, 10))
                .idDocumentoComprobante(88)
                .build();

        when(liquidacionFinancieraRepository.findById(9)).thenReturn(Optional.of(liqPropia));
        when(documentoRepository.findByIdDocumentoAndActivoTrue(88)).thenReturn(Optional.of(docAjeno));

        assertThatThrownBy(() -> portalService.registrarVoucherPago(10, dtoLiq, 50))
                .isInstanceOf(AccessDeniedException.class);
        verify(liquidacionFinancieraRepository, never()).save(any());

        Cotizacion cotPropia = Cotizacion.builder()
                .idCotizacion(16)
                .codigoCotizacion("COT-16")
                .cliente(cliente)
                .totalCotizado(new BigDecimal("1000.00"))
                .totalAbonado(BigDecimal.ZERO)
                .saldoPendiente(new BigDecimal("1000.00"))
                .estadoPago("SIN_PAGO")
                .build();

        PortalRegistroVoucherDTO dtoCot = PortalRegistroVoucherDTO.builder()
                .tipoObligacion("ANTICIPO_COTIZACION")
                .idReferencia(16)
                .montoAbonado(new BigDecimal("1000.00"))
                .metodoPago("TRANSFERENCIA")
                .bancoDestino("BCP")
                .numeroOperacion("OP-IDOR-2")
                .fechaOperacion(LocalDate.now())
                .idDocumentoComprobante(88)
                .build();

        when(cotizacionRepository.findById(16)).thenReturn(Optional.of(cotPropia));

        assertThatThrownBy(() -> portalService.registrarVoucherPago(10, dtoCot, 50))
                .isInstanceOf(AccessDeniedException.class);
        verify(cotizacionPagoRepository, never()).save(any());

        expPropio.setCotizacion(cotPropia);
        when(expedienteRepository.findById(10)).thenReturn(Optional.of(expPropio));

        PortalRegistroVoucherDTO dtoExp = PortalRegistroVoucherDTO.builder()
                .tipoObligacion("EXPEDIENTE")
                .idReferencia(10)
                .montoAbonado(new BigDecimal("1000.00"))
                .metodoPago("TRANSFERENCIA")
                .bancoDestino("BCP")
                .numeroOperacion("OP-IDOR-3")
                .fechaOperacion(LocalDate.now())
                .idDocumentoComprobante(88)
                .build();

        assertThatThrownBy(() -> portalService.registrarVoucherPago(10, dtoExp, 50))
                .isInstanceOf(AccessDeniedException.class);

        PortalRegistroVoucherDTO dtoExpHeredado = PortalRegistroVoucherDTO.builder()
                .tipoObligacion("EXPEDIENTE_HEREDADO")
                .idReferencia(10)
                .montoAbonado(new BigDecimal("1000.00"))
                .metodoPago("TRANSFERENCIA")
                .bancoDestino("BCP")
                .numeroOperacion("OP-IDOR-4")
                .fechaOperacion(LocalDate.now())
                .idDocumentoComprobante(88)
                .build();

        assertThatThrownBy(() -> portalService.registrarVoucherPago(10, dtoExpHeredado, 50))
                .isInstanceOf(AccessDeniedException.class);
        verify(cotizacionPagoRepository, never()).save(any());
    }

    @Test
    @DisplayName("registrarVoucherPago con IDocumentoService inyectado delega validarPropiedadDocumentoCliente")
    void registrarVoucherPago_conDocumentoServiceInyectado_delegaValidacionPropiedad() {
        IDocumentoService mockDocumentoService = mock(IDocumentoService.class);
        portalService.setDocumentoService(mockDocumentoService);

        try {
            Cotizacion cotPropia = Cotizacion.builder()
                    .idCotizacion(16)
                    .codigoCotizacion("COT-16")
                    .cliente(cliente)
                    .totalCotizado(new BigDecimal("1000.00"))
                    .totalAbonado(BigDecimal.ZERO)
                    .saldoPendiente(new BigDecimal("1000.00"))
                    .estadoPago("SIN_PAGO")
                    .build();

            DocumentoAdjunto docSinClienteDirecto = DocumentoAdjunto.builder()
                    .idDocumento(56)
                    .nombreOriginal("voucher-pago.pdf")
                    .activo(true)
                    .build();

            DocumentoAdjunto docAjeno = DocumentoAdjunto.builder()
                    .idDocumento(89)
                    .nombreOriginal("ajeno.pdf")
                    .activo(true)
                    .build();

            String prefix = "PAG-COT-" + LocalDate.now().getYear() + "-";
            when(cotizacionRepository.findById(16)).thenReturn(Optional.of(cotPropia));
            when(documentoRepository.findByIdDocumentoAndActivoTrue(56)).thenReturn(Optional.of(docSinClienteDirecto));
            when(documentoRepository.findByIdDocumentoAndActivoTrue(89)).thenReturn(Optional.of(docAjeno));
            when(cotizacionPagoRepository.findUltimoPagoPorPrefijo(prefix)).thenReturn(Optional.empty());
            when(cotizacionPagoRepository.count()).thenReturn(0L);
            when(cotizacionPagoRepository.existsByCodigoPago(prefix + "0001")).thenReturn(false);
            when(usuarioRepository.findFirstByOrderByIdUsuarioAsc()).thenReturn(Optional.of(Usuario.builder().idUsuario(1).build()));
            when(cotizacionPagoRepository.save(any(CotizacionPago.class))).thenAnswer(inv -> {
                CotizacionPago p = inv.getArgument(0);
                p.setIdPago(401);
                return p;
            });

            PortalRegistroVoucherDTO dtoPermitido = PortalRegistroVoucherDTO.builder()
                    .tipoObligacion("ANTICIPO_COTIZACION")
                    .idReferencia(16)
                    .montoAbonado(new BigDecimal("1000.00"))
                    .metodoPago("TRANSFERENCIA")
                    .bancoDestino("BCP")
                    .numeroOperacion("OP-DEL-1")
                    .fechaOperacion(LocalDate.now())
                    .idDocumentoComprobante(56)
                    .build();

            PortalPagoAnticipoDTO res = portalService.registrarVoucherPago(10, dtoPermitido, 50);
            assertThat(res.getIdPago()).isEqualTo(401);
            verify(mockDocumentoService).validarPropiedadDocumentoCliente(10, docSinClienteDirecto);

            doThrow(new AccessDeniedException("Documento ajeno"))
                    .when(mockDocumentoService).validarPropiedadDocumentoCliente(10, docAjeno);

            PortalRegistroVoucherDTO dtoRechazado = PortalRegistroVoucherDTO.builder()
                    .tipoObligacion("ANTICIPO_COTIZACION")
                    .idReferencia(16)
                    .montoAbonado(new BigDecimal("1000.00"))
                    .metodoPago("TRANSFERENCIA")
                    .bancoDestino("BCP")
                    .numeroOperacion("OP-DEL-2")
                    .fechaOperacion(LocalDate.now())
                    .idDocumentoComprobante(89)
                    .build();

            assertThatThrownBy(() -> portalService.registrarVoucherPago(10, dtoRechazado, 50))
                    .isInstanceOf(AccessDeniedException.class);
            verify(mockDocumentoService).validarPropiedadDocumentoCliente(10, docAjeno);
            verify(cotizacionPagoRepository, times(1)).save(any());
        } finally {
            portalService.setDocumentoService(null);
        }
    }

    @Test
    @DisplayName("corregirPagoAnticipo con documento inactivo o de otro cliente lanza excepción")
    void corregirPagoAnticipo_documentoInactivoOAieno_lanzaExcepcion() {
        Cotizacion cot = Cotizacion.builder().idCotizacion(17).codigoCotizacion("COT-17").cliente(cliente).estadoPago("OBSERVADO").build();
        CotizacionPago pagoObs = CotizacionPago.builder()
                .idPago(90)
                .cotizacion(cot)
                .estadoPago(EstadoPagoCotizacion.OBSERVADO)
                .build();

        Cliente otroCliente = Cliente.builder().idCliente(999).build();
        DocumentoAdjunto docAjeno = DocumentoAdjunto.builder()
                .idDocumento(88)
                .nombreOriginal("ajeno.pdf")
                .cliente(otroCliente)
                .activo(true)
                .build();

        PortalCorreccionPagoDTO dtoInactivo = PortalCorreccionPagoDTO.builder()
                .montoAbonado(new BigDecimal("500.00"))
                .moneda("USD")
                .metodoPago("TRANSFERENCIA")
                .bancoDestino("BBVA")
                .numeroOperacion("OP-FIX-1")
                .fechaOperacion(LocalDate.now())
                .idDocumentoComprobante(777)
                .build();

        PortalCorreccionPagoDTO dtoAjeno = PortalCorreccionPagoDTO.builder()
                .montoAbonado(new BigDecimal("500.00"))
                .moneda("USD")
                .metodoPago("TRANSFERENCIA")
                .bancoDestino("BBVA")
                .numeroOperacion("OP-FIX-2")
                .fechaOperacion(LocalDate.now())
                .idDocumentoComprobante(88)
                .build();

        when(cotizacionPagoRepository.findById(90)).thenReturn(Optional.of(pagoObs));
        when(documentoRepository.findByIdDocumentoAndActivoTrue(777)).thenReturn(Optional.empty());
        when(documentoRepository.findByIdDocumentoAndActivoTrue(88)).thenReturn(Optional.of(docAjeno));

        assertThatThrownBy(() -> portalService.corregirPagoAnticipo(10, 90, dtoInactivo, 50))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> portalService.corregirPagoAnticipo(10, 90, dtoAjeno, 50))
                .isInstanceOf(AccessDeniedException.class);
        verify(cotizacionPagoRepository, never()).save(any());
    }

    @Test
    @DisplayName("listarAnticipos y listarLiquidaciones incluyen datos de factura emitida")
    void listarAnticiposYLiquidaciones_conComprobantes_mapeaNumeroFactura() {
        Cotizacion cot = Cotizacion.builder().idCotizacion(1).codigoCotizacion("COT-1").build();
        CotizacionPago pago = CotizacionPago.builder().idPago(11).cotizacion(cot).codigoPago("PAG-1").build();
        Expediente exp = Expediente.builder().idExpediente(2).codigoExpediente("EXP-2").build();
        LiquidacionFinanciera liq = LiquidacionFinanciera.builder().idLiquidacion(22).codigoLiquidacion("LIQ-22").expediente(exp).build();

        when(clienteRepository.existsById(10)).thenReturn(true);
        when(cotizacionPagoRepository.findByCotizacion_Cliente_IdClienteOrderByFechaRegistroDesc(10)).thenReturn(List.of(pago));
        when(liquidacionFinancieraRepository.findByExpediente_Cliente_IdCliente(10)).thenReturn(List.of(liq));
        when(comprobanteFacturaRepository.findFirstByPagoCotizacion_IdPagoAndEstadoOrderByIdComprobanteDesc(11, "EMITIDA"))
                .thenReturn(Optional.of(ComprobanteFactura.builder().idComprobante(1).numeroCompleto("F001-1").tipoComprobante("FACTURA").build()));
        when(comprobanteFacturaRepository.findFirstByLiquidacion_IdLiquidacionAndEstadoOrderByIdComprobanteDesc(22, "EMITIDA"))
                .thenReturn(Optional.of(ComprobanteFactura.builder().idComprobante(2).numeroCompleto("F001-2").build()));

        List<PortalPagoAnticipoDTO> anticipos = portalService.listarAnticipos(10);
        List<PortalLiquidacionDTO> liquidaciones = portalService.listarLiquidaciones(10);

        assertThat(anticipos).hasSize(1);
        assertThat(anticipos.get(0).getNumeroFacturaEmitida()).isEqualTo("F001-1");
        assertThat(liquidaciones).hasSize(1);
        assertThat(liquidaciones.get(0).getNumeroFactura()).isEqualTo("F001-2");
    }

    @Test
    @DisplayName("cambiarPassword actualiza hash, desactiva flag de cambio obligatorio y emite notificación")
    void cambiarPassword_datosValidos_actualizaYNotifica() {
        PortalCambioPasswordDTO dto = new PortalCambioPasswordDTO("Old123", "New456!");

        when(passwordEncoder.matches("Old123", "hashed-pw")).thenReturn(true);
        when(passwordEncoder.matches("New456!", "hashed-pw")).thenReturn(false);
        when(passwordEncoder.encode("New456!")).thenReturn("new-hashed-pw");
        when(clienteRepository.findById(10)).thenReturn(Optional.of(cliente));

        portalService.cambiarPassword(usuarioCliente, dto);

        assertThat(usuarioCliente.getPasswordHash()).isEqualTo("new-hashed-pw");
        assertThat(usuarioCliente.getDebeCambiarPassword()).isFalse();
        verify(usuarioClienteRepository).save(usuarioCliente);
        verify(notificacionClienteRepository).save(any(NotificacionCliente.class));
    }

    @Test
    @DisplayName("cambiarPassword falla si contraseña actual es incorrecta o nueva es idéntica")
    void cambiarPassword_actualIncorrectaOIdentica_lanzaBadRequestException() {
        when(passwordEncoder.matches("Wrong", "hashed-pw")).thenReturn(false);
        assertThatThrownBy(() -> portalService.cambiarPassword(usuarioCliente,
                new PortalCambioPasswordDTO("Wrong", "New123")))
                .isInstanceOf(BadRequestException.class);

        when(passwordEncoder.matches("Old123", "hashed-pw")).thenReturn(true);
        assertThatThrownBy(() -> portalService.cambiarPassword(usuarioCliente,
                new PortalCambioPasswordDTO("Old123", "Old123")))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("gestión de notificaciones lista, cuenta, marca como leída y valida cliente")
    void notificaciones_operacionesVarias_funcionanCorrectamente() {
        NotificacionCliente notif = NotificacionCliente.builder()
                .idNotificacion(5)
                .cliente(cliente)
                .titulo("Aviso")
                .mensaje("Detalle")
                .tipo("PAGO")
                .leido(false)
                .fechaCreacion(LocalDateTime.now())
                .build();

        when(clienteRepository.existsById(10)).thenReturn(true);
        when(notificacionClienteRepository.findByCliente_IdClienteOrderByFechaCreacionDesc(10)).thenReturn(List.of(notif));
        when(notificacionClienteRepository.countByCliente_IdClienteAndLeidoFalse(10)).thenReturn(1L);
        when(notificacionClienteRepository.findByCliente_IdClienteAndIdNotificacion(10, 5)).thenReturn(Optional.of(notif));

        List<NotificacionClienteDTO> lista = portalService.listarNotificaciones(10);
        long noLeidas = portalService.contarNotificacionesNoLeidas(10);
        portalService.marcarNotificacionLeida(10, 5);
        portalService.marcarTodasNotificacionesLeidas(10);

        assertThat(lista).hasSize(1);
        assertThat(noLeidas).isEqualTo(1L);
        assertThat(notif.getLeido()).isTrue();
        verify(notificacionClienteRepository).save(notif);
        verify(notificacionClienteRepository).marcarTodasLeidasPorCliente(10);

        assertThatThrownBy(() -> portalService.listarNotificaciones(null))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("listarObligacionesPendientes no suma liquidaciones PAGADO, ANULADO o EN_CONCILIACION")
    void listarObligacionesPendientes_liquidacionPagadaOAnulada_noSumaSaldoLiquidacion() {
        Cotizacion cotPagada = Cotizacion.builder()
                .idCotizacion(101)
                .codigoCotizacion("COT-101")
                .estado(EstadoCotizacion.APROBADA)
                .estadoPago("PAGADO_TOTAL")
                .totalCotizado(new BigDecimal("2000.00"))
                .totalAbonado(new BigDecimal("2000.00"))
                .saldoPendiente(BigDecimal.ZERO)
                .build();
        Cotizacion cotAnuladaLiq = Cotizacion.builder()
                .idCotizacion(102)
                .codigoCotizacion("COT-102")
                .estado(EstadoCotizacion.APROBADA)
                .estadoPago("PAGADO_TOTAL")
                .totalCotizado(new BigDecimal("1500.00"))
                .totalAbonado(new BigDecimal("1500.00"))
                .saldoPendiente(BigDecimal.ZERO)
                .build();
        Cotizacion cotEnConciliacion = Cotizacion.builder()
                .idCotizacion(103)
                .codigoCotizacion("COT-103")
                .estado(EstadoCotizacion.APROBADA)
                .estadoPago("PAGADO_TOTAL")
                .totalCotizado(new BigDecimal("1200.00"))
                .totalAbonado(new BigDecimal("1200.00"))
                .saldoPendiente(BigDecimal.ZERO)
                .build();

        Expediente exp1 = Expediente.builder().idExpediente(201).codigoExpediente("EXP-201").cotizacion(cotPagada).build();
        Expediente exp2 = Expediente.builder().idExpediente(202).codigoExpediente("EXP-202").cotizacion(cotAnuladaLiq).build();
        Expediente exp3 = Expediente.builder().idExpediente(203).codigoExpediente("EXP-203").cotizacion(cotEnConciliacion).build();

        LiquidacionFinanciera liqPagada = LiquidacionFinanciera.builder()
                .idLiquidacion(301).expediente(exp1).estadoPago("PAGADO").totalGeneralUsd(new BigDecimal("400.00")).build();
        LiquidacionFinanciera liqAnulada = LiquidacionFinanciera.builder()
                .idLiquidacion(302).expediente(exp2).estadoPago("ANULADO").totalGeneralUsd(new BigDecimal("350.00")).build();
        LiquidacionFinanciera liqConciliacion = LiquidacionFinanciera.builder()
                .idLiquidacion(303).expediente(exp3).estadoPago("EN_CONCILIACION").totalGeneralUsd(new BigDecimal("250.00")).build();

        when(clienteRepository.existsById(10)).thenReturn(true);
        when(cotizacionRepository.findByCliente_IdCliente(10)).thenReturn(List.of(cotPagada, cotAnuladaLiq, cotEnConciliacion));
        when(expedienteRepository.findByCliente_IdCliente(10)).thenReturn(List.of(exp1, exp2, exp3));
        when(liquidacionFinancieraRepository.findByExpediente_Cliente_IdCliente(10))
                .thenReturn(List.of(liqPagada, liqAnulada, liqConciliacion));

        List<PortalObligacionPagoDTO> res = portalService.listarObligacionesPendientes(10);

        assertThat(res).isEmpty();
    }

    @Test
    @DisplayName("registrarVoucherPago rechaza liquidaciones ya PAGADO, ANULADO o EN_CONCILIACION")
    void registrarVoucherPago_liquidacionYaPagadaOAnulada_lanzaBadRequest() {
        Expediente exp = Expediente.builder().idExpediente(10).cliente(cliente).build();
        LiquidacionFinanciera liqPagada = LiquidacionFinanciera.builder()
                .idLiquidacion(51).codigoLiquidacion("LIQ-51").expediente(exp).estadoPago("PAGADO").build();
        LiquidacionFinanciera liqAnulada = LiquidacionFinanciera.builder()
                .idLiquidacion(52).codigoLiquidacion("LIQ-52").expediente(exp).estadoPago("ANULADO").build();
        LiquidacionFinanciera liqConciliacion = LiquidacionFinanciera.builder()
                .idLiquidacion(53).codigoLiquidacion("LIQ-53").expediente(exp).estadoPago("EN_CONCILIACION").build();

        when(liquidacionFinancieraRepository.findById(51)).thenReturn(Optional.of(liqPagada));
        when(liquidacionFinancieraRepository.findById(52)).thenReturn(Optional.of(liqAnulada));
        when(liquidacionFinancieraRepository.findById(53)).thenReturn(Optional.of(liqConciliacion));

        for (Integer idLiq : List.of(51, 52, 53)) {
            PortalRegistroVoucherDTO dto = PortalRegistroVoucherDTO.builder()
                    .tipoObligacion("LIQUIDACION_EXPEDIENTE")
                    .idReferencia(idLiq)
                    .montoAbonado(new BigDecimal("400.00"))
                    .moneda("USD")
                    .metodoPago("TRANSFERENCIA")
                    .bancoDestino("BCP")
                    .numeroOperacion("OP-DUP-" + idLiq)
                    .fechaOperacion(LocalDate.now())
                    .build();

            assertThatThrownBy(() -> portalService.registrarVoucherPago(10, dto, 50))
                    .isInstanceOf(BadRequestException.class);
        }
        verify(liquidacionFinancieraRepository, never()).save(any());
    }

    @Test
    @DisplayName("registrarVoucherPago en moneda PEN calcula equivalentes USD/PEN, valida mínimo 30% en USD y guarda moneda PEN")
    void registrarVoucherPago_enMonedaPen_calculaEquivalentesYGuardaMonedaPen() {
        Cotizacion cot = Cotizacion.builder()
                .idCotizacion(60)
                .codigoCotizacion("COT-60")
                .cliente(cliente)
                .totalCotizado(new BigDecimal("2000.00"))
                .totalAbonado(BigDecimal.ZERO)
                .saldoPendiente(new BigDecimal("2000.00"))
                .estadoPago("SIN_PAGO")
                .build();
        String prefix = "PAG-COT-" + LocalDate.now().getYear() + "-";

        when(cotizacionRepository.findById(60)).thenReturn(Optional.of(cot));
        when(cotizacionPagoRepository.findUltimoPagoPorPrefijo(prefix)).thenReturn(Optional.empty());
        when(cotizacionPagoRepository.count()).thenReturn(0L);
        when(cotizacionPagoRepository.existsByCodigoPago(prefix + "0001")).thenReturn(false);
        when(usuarioRepository.findFirstByOrderByIdUsuarioAsc()).thenReturn(Optional.of(Usuario.builder().idUsuario(1).build()));
        when(cotizacionPagoRepository.save(any(CotizacionPago.class))).thenAnswer(inv -> {
            CotizacionPago p = inv.getArgument(0);
            p.setIdPago(600);
            return p;
        });

        // 2250 PEN / 3.75 = 600 USD == 30% de 2000 USD -> debe fallar por no superar el 30%
        PortalRegistroVoucherDTO dtoBajoMinimo = PortalRegistroVoucherDTO.builder()
                .tipoObligacion("ANTICIPO_COTIZACION")
                .idReferencia(60)
                .montoAbonado(new BigDecimal("2250.00"))
                .moneda("PEN")
                .metodoPago("TRANSFERENCIA")
                .bancoDestino("BCP")
                .numeroOperacion("OP-PEN-MIN")
                .fechaOperacion(LocalDate.now())
                .build();

        assertThatThrownBy(() -> portalService.registrarVoucherPago(10, dtoBajoMinimo, 50))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("30%");

        // 3750 PEN / 3.75 = 1000 USD (> 30% y < 2000 USD) -> ADELANTO en PEN
        PortalRegistroVoucherDTO dtoPenValido = PortalRegistroVoucherDTO.builder()
                .tipoObligacion("ANTICIPO_COTIZACION")
                .idReferencia(60)
                .montoAbonado(new BigDecimal("3750.00"))
                .moneda("pen")
                .metodoPago("TRANSFERENCIA")
                .bancoDestino("BCP")
                .numeroOperacion("OP-PEN-OK")
                .fechaOperacion(LocalDate.now())
                .build();

        PortalPagoAnticipoDTO res = portalService.registrarVoucherPago(10, dtoPenValido, 50);

        ArgumentCaptor<CotizacionPago> pagoCaptor = ArgumentCaptor.forClass(CotizacionPago.class);
        verify(cotizacionPagoRepository).save(pagoCaptor.capture());
        CotizacionPago guardado = pagoCaptor.getValue();

        assertThat(guardado.getMoneda()).isEqualTo("PEN");
        assertThat(guardado.getMontoAbonado()).isEqualByComparingTo("3750.00");
        assertThat(guardado.getMontoEquivalentePen()).isEqualByComparingTo("3750.00");
        assertThat(guardado.getTipoAbono()).isEqualTo(TipoAbonoCotizacion.ADELANTO);

        assertThat(res.getMoneda()).isEqualTo("PEN");
        assertThat(res.getMontoAbonado()).isEqualByComparingTo("3750.00");
        assertThat(res.getMontoEquivalentePen()).isEqualByComparingTo("3750.00");

        PortalRegistroVoucherDTO dtoMonedaInvalida = PortalRegistroVoucherDTO.builder()
                .tipoObligacion("ANTICIPO_COTIZACION")
                .idReferencia(60)
                .montoAbonado(new BigDecimal("1000.00"))
                .moneda("EUR")
                .metodoPago("TRANSFERENCIA")
                .bancoDestino("BCP")
                .numeroOperacion("OP-EUR-ERR")
                .fechaOperacion(LocalDate.now())
                .build();

        assertThatThrownBy(() -> portalService.registrarVoucherPago(10, dtoMonedaInvalida, 50))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Moneda no soportada");
    }

    @Test
    @DisplayName("registrarVoucherPago para EXPEDIENTE_HEREDADO con cotización saldada y liquidación PENDIENTE registra en liquidación")
    void registrarVoucherPago_expedienteHeredadoConCotizacionPagadaYLiquidacionPendiente_registraEnLiquidacion() {
        Cotizacion cotSaldada = Cotizacion.builder()
                .idCotizacion(70)
                .codigoCotizacion("COT-70")
                .cliente(cliente)
                .totalCotizado(new BigDecimal("2000.00"))
                .totalAbonado(new BigDecimal("2000.00"))
                .saldoPendiente(BigDecimal.ZERO)
                .estadoPago("PAGADO_TOTAL")
                .build();
        Expediente exp = Expediente.builder()
                .idExpediente(700)
                .codigoExpediente("EXP-700")
                .cliente(cliente)
                .cotizacion(cotSaldada)
                .build();
        LiquidacionFinanciera liqPendiente = LiquidacionFinanciera.builder()
                .idLiquidacion(800)
                .codigoLiquidacion("LIQ-2026-0800")
                .expediente(exp)
                .estadoPago("PENDIENTE")
                .tipoCambio(new BigDecimal("3.7500"))
                .totalGeneralUsd(new BigDecimal("400.00"))
                .totalGeneralPen(new BigDecimal("1500.00"))
                .build();
        DocumentoAdjunto doc = DocumentoAdjunto.builder()
                .idDocumento(99)
                .nombreOriginal("voucher-liq.pdf")
                .cliente(cliente)
                .activo(true)
                .build();

        PortalRegistroVoucherDTO dto = PortalRegistroVoucherDTO.builder()
                .tipoObligacion("EXPEDIENTE_HEREDADO")
                .idReferencia(700)
                .montoAbonado(new BigDecimal("1500.00"))
                .moneda("PEN")
                .metodoPago("TRANSFERENCIA")
                .bancoOrigen("BBVA")
                .bancoDestino("BCP")
                .numeroOperacion("OP-HER-1")
                .fechaOperacion(LocalDate.of(2026, 6, 15))
                .idDocumentoComprobante(99)
                .build();

        when(expedienteRepository.findById(700)).thenReturn(Optional.of(exp));
        when(liquidacionFinancieraRepository.findByExpediente_IdExpediente(700)).thenReturn(Optional.of(liqPendiente));
        when(documentoRepository.findByIdDocumentoAndActivoTrue(99)).thenReturn(Optional.of(doc));

        PortalPagoAnticipoDTO res = portalService.registrarVoucherPago(10, dto, 50);

        assertThat(liqPendiente.getEstadoPago()).isEqualTo("EN_CONCILIACION");
        assertThat(liqPendiente.getDocumentoVoucher()).isEqualTo(doc);
        assertThat(res.getCodigoPago()).isEqualTo("LIQ-PAG-800");
        assertThat(res.getMoneda()).isEqualTo("PEN");
        assertThat(res.getMontoEquivalentePen()).isEqualByComparingTo("1500.00");
        assertThat(res.getEstadoPago()).isEqualTo("EN_CONCILIACION");

        verify(liquidacionFinancieraRepository).save(liqPendiente);
        verify(cotizacionPagoRepository, never()).save(any());
    }
}
