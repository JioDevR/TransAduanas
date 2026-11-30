package pe.sga.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.info.BuildProperties;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import pe.sga.dto.portal.PortalCotizacionDTO;
import pe.sga.dto.response.AdminAlmacenamientoDTO;
import pe.sga.dto.response.AdminDashboardResponseDTO;
import pe.sga.dto.response.AdminSistemaEstadoDTO;
import pe.sga.dto.response.ComprobanteFacturaResponseDTO;
import pe.sga.dto.response.CotizacionResponseDTO;
import pe.sga.dto.response.ExpedienteResponseDTO;
import pe.sga.entity.AuditoriaEvento;
import pe.sga.entity.Cliente;
import pe.sga.entity.Sede;
import pe.sga.entity.Usuario;
import pe.sga.entity.UsuarioCliente;
import pe.sga.entity.enums.CanalSunat;
import pe.sga.entity.enums.EstadoCotizacion;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.repository.AuditoriaEventoRepository;
import pe.sga.repository.CatalogoMercanciaRepository;
import pe.sga.repository.CatalogoPuertoRepository;
import pe.sga.repository.CatalogoTipoCargaRepository;
import pe.sga.repository.ClienteRepository;
import pe.sga.repository.SedeRepository;
import pe.sga.repository.UsuarioClienteRepository;
import pe.sga.repository.UsuarioRepository;
import pe.sga.service.impl.ReporteJasperServiceImpl;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de ReporteJasperServiceImpl")
class ReporteJasperServiceImplTest {

    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private UsuarioClienteRepository usuarioClienteRepository;
    @Mock
    private SedeRepository sedeRepository;
    @Mock
    private CatalogoPuertoRepository puertoRepository;
    @Mock
    private CatalogoTipoCargaRepository tipoCargaRepository;
    @Mock
    private CatalogoMercanciaRepository mercanciaRepository;
    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private ICotizacionService cotizacionService;
    @Mock
    private AuditoriaEventoRepository auditoriaRepository;
    @Mock
    private IAdminSistemaService adminSistemaService;

    private SpringTemplateEngine templateEngine;
    private ReporteJasperServiceImpl service;

    @BeforeEach
    void setUp() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");

        templateEngine = new SpringTemplateEngine();
        templateEngine.setTemplateResolver(resolver);

        service = new ReporteJasperServiceImpl(
                usuarioRepository,
                usuarioClienteRepository,
                sedeRepository,
                puertoRepository,
                tipoCargaRepository,
                mercanciaRepository,
                clienteRepository,
                cotizacionService,
                templateEngine
        );
        service.setAuditoriaRepository(auditoriaRepository);
        service.setAdminSistemaService(adminSistemaService);
    }

    private void assertValidPdf(ByteArrayInputStream stream) {
        assertThat(stream).isNotNull();
        byte[] bytes = stream.readAllBytes();
        assertThat(bytes.length).isGreaterThan(500);
        String header = new String(bytes, 0, Math.min(bytes.length, 5), StandardCharsets.US_ASCII);
        assertThat(header).isEqualTo("%PDF-");
    }

    @Test
    @DisplayName("exportarCotizacionPortalPdf con cotización nula lanza IllegalArgumentException")
    void exportarCotizacionPortalPdf_nula_lanzaIllegalArgument() {
        assertThatThrownBy(() -> service.exportarCotizacionPortalPdf(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nula");
    }

    @Test
    @DisplayName("exportarCotizacionPortalPdf genera PDF válido en memoria para cotización liquidada y pendiente")
    void exportarCotizacionPortalPdf_datosCompletosYPendiente_generaPdfValido() {
        PortalCotizacionDTO liquidada = PortalCotizacionDTO.builder()
                .idCotizacion(10)
                .codigoCotizacion("COT-2026-0010")
                .razonSocialCliente("Importadora del Sur S.A.C.\u0007")
                .rucCliente("20512345678")
                .regimenAduanero("IMPORTACION_DEFINITIVA")
                .nombreTipoCarga("FCL 40")
                .nombreMercancia("Maquinaria Industrial")
                .codigoMercancia("8429.51")
                .nombrePuertoEnvio("Shanghai")
                .nombrePuertoDestino("Callao")
                .idUsuarioComercial(5)
                .usuarioComercialNombre("Valeria Ruiz")
                .servicioTransporte(true)
                .origenDepartamento("Callao")
                .origenProvincia("Callao")
                .destinoDepartamento("Lima")
                .destinoProvincia("Ate")
                .valorFob(new BigDecimal("25000.00"))
                .montoFlete(new BigDecimal("1800.00"))
                .montoSeguroEstimado(new BigDecimal("250.00"))
                .montoHonorarios(new BigDecimal("450.00"))
                .costoTransporteInterno(new BigDecimal("350.00"))
                .montoTributos(new BigDecimal("4800.00"))
                .totalCotizado(new BigDecimal("7650.00"))
                .totalAbonado(new BigDecimal("3000.00"))
                .saldoPendiente(new BigDecimal("4650.00"))
                .validezDias(15)
                .fechaEmision(LocalDate.of(2026, 11, 15))
                .estado("OBSERVADA")
                .estadoPago("ADELANTO_APROBADO")
                .motivoObservacion("Falta adjuntar certificado de origen")
                .observaciones("Prioridad alta")
                .aceptadaPorCliente(true)
                .build();

        assertValidPdf(service.exportarCotizacionPortalPdf(liquidada));

        PortalCotizacionDTO pendienteExport = PortalCotizacionDTO.builder()
                .idCotizacion(11)
                .regimenAduanero("EXPORTACION_DEFINITIVA")
                .servicioTransporte(true)
                .estado("PENDIENTE")
                .estadoPago("SIN_PAGO")
                .totalCotizado(BigDecimal.ZERO)
                .build();

        assertValidPdf(service.exportarCotizacionPortalPdf(pendienteExport));
    }

    @Test
    @DisplayName("exportarComprobanteFacturaPdf con DTO nulo lanza IllegalArgumentException")
    void exportarComprobanteFacturaPdf_nulo_lanzaIllegalArgument() {
        assertThatThrownBy(() -> service.exportarComprobanteFacturaPdf(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("exportarComprobanteFacturaPdf genera PDF válido en memoria para Factura USD y Boleta PEN")
    void exportarComprobanteFacturaPdf_facturaYBoleta_generaPdfValido() {
        ComprobanteFacturaResponseDTO factura = ComprobanteFacturaResponseDTO.builder()
                .tipoComprobante("FACTURA")
                .numeroCompleto("F001-000125")
                .origenTipo("LIQUIDACION_ADUANERA")
                .clienteRazonSocial("Agroexportadora Norte S.A.C.")
                .clienteNumeroDocumento("20601234567")
                .clienteDireccion("Av. El Polo 401, Surco")
                .codigoReferencia("LIQ-2026-0008 / EXP-2026-0008")
                .concepto("Liquidación aduanera consolidada")
                .moneda("USD")
                .tipoCambio(BigDecimal.ZERO)
                .inafecto(new BigDecimal("500.00"))
                .subtotalGravado(new BigDecimal("1000.00"))
                .igvMonto(new BigDecimal("180.00"))
                .totalComprobante(new BigDecimal("1680.00"))
                .totalEquivalentePen(new BigDecimal("6300.00"))
                .bancoDestino("BCP")
                .numeroOperacion("OP-778899")
                .estado("EMITIDA")
                .fechaEmision(LocalDateTime.of(2026, 11, 20, 11, 15))
                .observaciones("Cancelado vía transferencia")
                .build();

        assertValidPdf(service.exportarComprobanteFacturaPdf(factura));

        ComprobanteFacturaResponseDTO boleta = ComprobanteFacturaResponseDTO.builder()
                .tipoComprobante("BOLETA")
                .numeroCompleto("B001-000010")
                .origenTipo("ABONO_COTIZACION")
                .clienteRazonSocial("Carlos Paredes")
                .clienteNumeroDocumento("44556677")
                .moneda("PEN")
                .inafecto(BigDecimal.ZERO)
                .subtotalGravado(new BigDecimal("100.00"))
                .igvMonto(new BigDecimal("18.00"))
                .totalComprobante(new BigDecimal("118.00"))
                .totalEquivalentePen(new BigDecimal("118.00"))
                .estado("EMITIDA")
                .build();

        assertValidPdf(service.exportarComprobanteFacturaPdf(boleta));
    }

    @Test
    @DisplayName("exportarReporteComercialPdf genera PDF válido en memoria con filtros, métricas y listado vacío")
    void exportarReporteComercialPdf_conDatosYListaVacia_generaPdfValido() {
        Usuario asesor = Usuario.builder()
                .idUsuario(8)
                .username("vruiz")
                .nombres("Valeria")
                .apellidos("Ruiz")
                .rol(RolUsuario.AGENTE_COMERCIAL)
                .build();

        CotizacionResponseDTO cot1 = CotizacionResponseDTO.builder()
                .idCotizacion(1)
                .codigoCotizacion("COT-2026-0001")
                .clienteRazonSocial("Importadora Pacífico S.A.C.")
                .clienteNumeroDocumento("20511122233")
                .usuarioComercialNombre("Valeria Ruiz")
                .regimenAduanero("IMPORTACION_DEFINITIVA")
                .estado(EstadoCotizacion.APROBADA)
                .fechaEmision(LocalDate.of(2026, 11, 10))
                .totalCotizado(new BigDecimal("8500.00"))
                .totalAbonado(new BigDecimal("4250.00"))
                .saldoPendiente(new BigDecimal("4250.00"))
                .build();

        CotizacionResponseDTO cotFueraRango = CotizacionResponseDTO.builder()
                .idCotizacion(2)
                .codigoCotizacion("COT-2026-0002")
                .regimenAduanero("EXPORTACION_DEFINITIVA")
                .estado(EstadoCotizacion.PENDIENTE)
                .fechaEmision(LocalDate.of(2026, 10, 1))
                .totalCotizado(new BigDecimal("1200.00"))
                .build();

        Cliente clEfectivo = Cliente.builder().idCliente(1).estadoCliente("CLIENTE").build();
        Cliente clProspecto = Cliente.builder().idCliente(2).estadoCliente("PROSPECTO").build();

        when(cotizacionService.listar(false, null, null, 8, asesor)).thenReturn(List.of(cot1, cotFueraRango));
        when(clienteRepository.findAll()).thenReturn(List.of(clEfectivo, clProspecto));
        when(cotizacionService.listarSinAsignar()).thenReturn(List.of());

        assertValidPdf(service.exportarReporteComercialPdf(
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 30),
                8,
                "IMPORTACION_DEFINITIVA",
                asesor
        ));

        // Escenario sin cotizaciones y con asesor consultado por repositorio
        Usuario gerente = Usuario.builder()
                .idUsuario(1)
                .username("gerente")
                .nombres("Marco")
                .apellidos("Díaz")
                .rol(RolUsuario.GERENTE_GENERAL)
                .build();
        when(cotizacionService.listar(false, null, null, 8, gerente)).thenReturn(List.of());
        when(usuarioRepository.findById(8)).thenReturn(Optional.of(asesor));

        assertValidPdf(service.exportarReporteComercialPdf(null, null, 8, "ALL", gerente));
    }

    @Test
    @DisplayName("exportarUsuariosPdf y exportarUsuariosPortalPdf generan PDFs TI válidos en memoria")
    void exportarUsuariosYPortalTiPdf_activosYTodos_generanPdfValido() {
        Sede sede = Sede.builder().idSede(1).nombre("Sede Callao").build();
        Usuario u1 = Usuario.builder()
                .idUsuario(1)
                .username("admin")
                .nombres("Admin")
                .apellidos("SGA")
                .correoInstitucional("admin@sga.pe")
                .telefono("999888777")
                .rol(RolUsuario.ADMINISTRADOR_TI)
                .sede(sede)
                .estadoActivo(true)
                .build();
        when(usuarioRepository.findByEstadoActivoTrue()).thenReturn(List.of(u1));
        when(usuarioRepository.findAll()).thenReturn(List.of(u1));
        when(usuarioRepository.count()).thenReturn(1L);

        assertValidPdf(service.exportarUsuariosPdf());
        assertValidPdf(service.exportarUsuariosPdf(false));

        Cliente cl = Cliente.builder()
                .idCliente(10)
                .razonSocial("Cliente B2B S.A.C.")
                .numeroDocumento("20609998887")
                .contactoRepresentante("Rosa Flores")
                .correoContacto("rosa@b2b.pe")
                .build();
        UsuarioCliente uc = UsuarioCliente.builder()
                .idUsuarioCliente(20)
                .username("20609998887")
                .cliente(cl)
                .estadoActivo(true)
                .build();
        when(usuarioClienteRepository.findByEstadoActivoTrueWithCliente()).thenReturn(List.of(uc));
        when(usuarioClienteRepository.findAllWithCliente()).thenReturn(List.of(uc));
        when(usuarioClienteRepository.count()).thenReturn(1L);

        assertValidPdf(service.exportarUsuariosPortalPdf());
        assertValidPdf(service.exportarUsuariosPortalPdf(false));
    }

    @Test
    @DisplayName("exportarAuditoriaTiPdf y exportarSistemaTiPdf generan PDFs TI válidos con y sin servicios opcionales")
    void exportarAuditoriaYSistemaTiPdf_conYSinDependenciasOpcionales_generanPdfValido() {
        AuditoriaEvento evOk = AuditoriaEvento.builder()
                .idEvento(1L)
                .fecha(LocalDateTime.of(2026, 11, 25, 10, 0))
                .usuarioActor("admin")
                .rolActor("ADMINISTRADOR_TI")
                .modulo("SEGURIDAD")
                .entidad("USUARIO")
                .accion("LOGIN_EXITOSO")
                .detalle("Acceso concedido")
                .ipOrigen("127.0.0.1")
                .resultado("EXITO")
                .build();
        AuditoriaEvento evFail = AuditoriaEvento.builder()
                .idEvento(2L)
                .fecha(LocalDateTime.of(2026, 11, 25, 10, 5))
                .usuarioActor("desconocido")
                .accion("LOGIN_FALLIDO")
                .resultado("FALLO")
                .build();

        when(auditoriaRepository.buscarConFiltros(any(), any(), any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(evOk, evFail)));

        assertValidPdf(service.exportarAuditoriaTiPdf(
                "login",
                "SEGURIDAD",
                "EXITO",
                LocalDateTime.of(2026, 11, 1, 0, 0),
                LocalDateTime.of(2026, 11, 28, 23, 59)
        ));

        AdminSistemaEstadoDTO sys = AdminSistemaEstadoDTO.builder()
                .bdConectada(true)
                .bdMotor("MySQL")
                .bdVersion("8.0")
                .bdLatenciaMs(3)
                .jvmHeapUsadoMb(128)
                .jvmHeapMaximoMb(512)
                .jvmHeapPorcentaje(25)
                .javaVersion("21")
                .osNombre("Linux")
                .appVersion("0.5.5")
                .perfilActivo("prod")
                .build();
        AdminDashboardResponseDTO dash = AdminDashboardResponseDTO.builder()
                .sistema(sys)
                .usuariosActivos(12)
                .usuariosInactivos(2)
                .usuariosTotal(14)
                .portalUsuariosActivos(30)
                .portalUsuariosInactivos(3)
                .portalUsuariosTotal(33)
                .auditoriaExitosPeriodo(120)
                .auditoriaFallosPeriodo(4)
                .loginsFallidosPeriodo(2)
                .auditoriaTotalPeriodo(124)
                .build();
        AdminAlmacenamientoDTO storage = AdminAlmacenamientoDTO.builder()
                .discoOcupacionPct(40)
                .discoUsadoMb(4096)
                .discoTotalMb(10240)
                .discoLibreMb(6144)
                .storageTamanoBytes(2_048_000L)
                .archivosSincronizados(50)
                .archivosEnDisco(50)
                .registrosBdActivos(50)
                .porEntidad(List.of(AdminAlmacenamientoDTO.GrupoStorageDTO.builder()
                        .clave("EXPEDIENTE")
                        .etiqueta("Expedientes")
                        .cantidad(50)
                        .tamanoBytes(2_048_000L)
                        .build()))
                .build();

        when(adminSistemaService.obtenerDashboard(90, "TODOS")).thenReturn(dash);
        when(adminSistemaService.obtenerDiagnosticoAlmacenamiento(null, null, null, null, 0, 1))
                .thenReturn(storage);

        assertValidPdf(service.exportarSistemaTiPdf(120));

        // Sin repositorios/servicios opcionales
        service.setAuditoriaRepository(null);
        service.setAdminSistemaService(null);
        assertValidPdf(service.exportarAuditoriaTiPdf(null, null, null, null, null));
        assertValidPdf(service.exportarSistemaTiPdf(0));

        // Con BuildProperties inyectado
        Properties buildProps = new Properties();
        buildProps.setProperty("version", "0.5.5-test");
        service.setBuildProperties(new BuildProperties(buildProps));
        assertValidPdf(service.exportarSistemaTiPdf(0));
    }

    @Test
    @DisplayName("exportarInformeConformidadPdf genera PDF válido y renderHtmlToPdf envuelve errores de plantilla")
    void exportarInformeConformidadPdfYErrorPlantilla_comportamientoEsperado() {
        ExpedienteResponseDTO exp = ExpedienteResponseDTO.builder()
                .codigoExpediente("EXP-2026-0050")
                .numeroDam("118-2026-10-005566")
                .clienteRazonSocial("Tech Peru S.A.C.")
                .clienteNumeroDocumento("20601112223")
                .mercanciaNombre("Servidores Rack")
                .canalSunat(CanalSunat.VERDE)
                .agenteAduaneroNombre("Carlos Mendoza")
                .receptorConformidadNombre("Jorge Quispe")
                .receptorConformidadDni("40112233")
                .informeConformidadTexto("Entrega en almacén central sin observaciones.")
                .fechaInformeConformidad(LocalDateTime.of(2026, 11, 26, 15, 0))
                .build();

        assertValidPdf(service.exportarInformeConformidadPdf(exp));

        ClassLoaderTemplateResolver missingResolver = new ClassLoaderTemplateResolver();
        missingResolver.setPrefix("/nonexistent-templates/");
        missingResolver.setSuffix(".html");
        SpringTemplateEngine brokenEngine = new SpringTemplateEngine();
        brokenEngine.setTemplateResolver(missingResolver);
        ReporteJasperServiceImpl brokenService = new ReporteJasperServiceImpl(
                usuarioRepository, usuarioClienteRepository, sedeRepository, puertoRepository,
                tipoCargaRepository, mercanciaRepository, clienteRepository, cotizacionService, brokenEngine
        );

        assertThatThrownBy(() -> brokenService.exportarInformeConformidadPdf(exp))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Error al generar PDF corporativo");
    }
}
