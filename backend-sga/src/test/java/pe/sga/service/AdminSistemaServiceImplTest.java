package pe.sga.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.info.BuildProperties;
import org.springframework.core.env.Environment;
import org.springframework.test.util.ReflectionTestUtils;
import pe.sga.dto.response.AdminAlmacenamientoDTO;
import pe.sga.dto.response.AdminDashboardResponseDTO;
import pe.sga.dto.response.AdminSistemaEstadoDTO;
import pe.sga.dto.response.AuditoriaEventoDTO;
import pe.sga.dto.response.RolMatrizDTO;
import pe.sga.entity.AuditoriaEvento;
import pe.sga.entity.Cliente;
import pe.sga.entity.DocumentoAdjunto;
import pe.sga.entity.Usuario;
import pe.sga.entity.UsuarioCliente;
import pe.sga.entity.enums.CategoriaDocumento;
import pe.sga.entity.enums.EntidadDocumento;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.repository.AuditoriaEventoRepository;
import pe.sga.repository.IDocumentoAdjuntoRepository;
import pe.sga.repository.UsuarioClienteRepository;
import pe.sga.repository.UsuarioRepository;
import pe.sga.service.impl.AdminSistemaServiceImpl;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de AdminSistemaServiceImpl")
class AdminSistemaServiceImplTest {

    @Mock
    private DataSource dataSource;

    @Mock
    private Environment environment;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private UsuarioClienteRepository usuarioClienteRepository;

    @Mock
    private IDocumentoAdjuntoRepository documentoRepository;

    @Mock
    private AuditoriaEventoRepository auditoriaRepository;

    @Mock
    private IAuditoriaService auditoriaService;

    @InjectMocks
    private AdminSistemaServiceImpl adminSistemaService;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(adminSistemaService, "uploadDir", tempDir.toString());
    }

    private void mockConexionBdExitosa() throws SQLException {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.execute("SELECT 1")).thenReturn(true);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("MySQL");
        when(metaData.getDatabaseProductVersion()).thenReturn("8.0.36");
    }

    @Test
    @DisplayName("obtenerEstadoSistema con BD conectada y directorio válido retorna métricas completas")
    void obtenerEstadoSistema_bdYStorageDisponibles_retornaEstadoSaludable() throws Exception {
        mockConexionBdExitosa();
        Path subDir = tempDir.resolve("cotizaciones");
        Files.createDirectories(subDir);
        Files.writeString(subDir.resolve("doc1.pdf"), "contenido-pdf");

        when(documentoRepository.countByActivoTrue()).thenReturn(1L);
        when(environment.getActiveProfiles()).thenReturn(new String[]{"prod"});
        when(environment.getProperty("spring.application.name", "sga-backend")).thenReturn("sga-backend");

        AdminSistemaEstadoDTO estado = adminSistemaService.obtenerEstadoSistema();

        assertTrue(estado.isBdConectada());
        assertEquals("MySQL", estado.getBdMotor());
        assertEquals("8.0.36", estado.getBdVersion());
        assertTrue(estado.getBdLatenciaMs() >= 1);
        assertEquals("prod", estado.getPerfilActivo());
        assertEquals("0.5.5", estado.getAppVersion());
        assertTrue(estado.isStorageDisponible());
        assertEquals(1, estado.getStorageArchivosDisco());
        assertTrue(estado.getStorageTamanoBytes() > 0);
        assertEquals(1, estado.getStorageDocumentosRegistradosBd());
        verify(documentoRepository).countByActivoTrue();
        verify(documentoRepository, never()).findByActivoTrueOrderByFechaCreacionDesc();
    }

    @Test
    @DisplayName("obtenerEstadoSistema usa BuildProperties cuando está disponible")
    void obtenerEstadoSistema_conBuildProperties_retornaVersionDinamica() throws Exception {
        mockConexionBdExitosa();
        when(documentoRepository.countByActivoTrue()).thenReturn(0L);
        when(environment.getActiveProfiles()).thenReturn(new String[]{"staging"});
        when(environment.getProperty("spring.application.name", "sga-backend")).thenReturn("sga-backend");

        Properties props = new Properties();
        props.setProperty("version", "0.5.5-rc1");
        adminSistemaService.setBuildProperties(new BuildProperties(props));

        AdminSistemaEstadoDTO estado = adminSistemaService.obtenerEstadoSistema();

        assertEquals("0.5.5-rc1", estado.getAppVersion());
    }

    @Test
    @DisplayName("obtenerEstadoSistema cuando falla BD y no existe storage responde de forma resiliente")
    void obtenerEstadoSistema_errorBdYStorageInexistente_retornaDegradadoSinExcepcion() throws Exception {
        ReflectionTestUtils.setField(adminSistemaService, "uploadDir", tempDir.resolve("no-existe").toString());
        when(dataSource.getConnection()).thenThrow(new SQLException("Connection refused"));
        when(documentoRepository.countByActivoTrue())
                .thenThrow(new RuntimeException("BD caída"));
        when(environment.getActiveProfiles()).thenReturn(new String[0]);
        when(environment.getProperty("spring.application.name", "sga-backend")).thenReturn("sga-backend");

        AdminSistemaEstadoDTO estado = adminSistemaService.obtenerEstadoSistema();

        assertFalse(estado.isBdConectada());
        assertEquals("Desconocido", estado.getBdMotor());
        assertEquals(-1, estado.getBdLatenciaMs());
        assertEquals("default", estado.getPerfilActivo());
        assertFalse(estado.isStorageDisponible());
        assertEquals(0, estado.getStorageArchivosDisco());
        assertEquals(0, estado.getStorageDocumentosRegistradosBd());
    }

    @Test
    @DisplayName("obtenerDashboard consolida usuarios internos, portal B2B y auditoría acotando días")
    void obtenerDashboard_conDatosYModuloFiltro_retornaResumenConsolidado() throws Exception {
        mockConexionBdExitosa();
        when(documentoRepository.countByActivoTrue()).thenReturn(0L);
        when(environment.getActiveProfiles()).thenReturn(new String[]{"dev"});
        when(environment.getProperty("spring.application.name", "sga-backend")).thenReturn("sga-backend");

        Usuario u1 = Usuario.builder().idUsuario(1).rol(RolUsuario.ADMINISTRADOR_TI).estadoActivo(true).build();
        Usuario u2 = Usuario.builder().idUsuario(2).rol(null).estadoActivo(false).build();
        when(usuarioRepository.findAll()).thenReturn(List.of(u1, u2));

        Cliente c1 = Cliente.builder().idCliente(100).build();
        UsuarioCliente uc1 = UsuarioCliente.builder().idUsuarioCliente(1).cliente(c1).estadoActivo(true).debeCambiarPassword(true).build();
        UsuarioCliente uc2 = UsuarioCliente.builder().idUsuarioCliente(2).cliente(c1).estadoActivo(false).debeCambiarPassword(false).build();
        when(usuarioClienteRepository.findAllWithCliente()).thenReturn(List.of(uc1, uc2));

        AuditoriaEvento evOk = AuditoriaEvento.builder().modulo("SEGURIDAD_TI").accion("LOGIN_EXITOSO").resultado("EXITO").build();
        AuditoriaEvento evFail = AuditoriaEvento.builder().modulo("SEGURIDAD_TI").accion("LOGIN_FALLIDO").resultado("FALLO").build();
        AuditoriaEvento evOtroModulo = AuditoriaEvento.builder().modulo("MAESTROS").accion("CREAR_SEDE").resultado("EXITO").build();
        when(auditoriaRepository.findByFechaGreaterThanEqualOrderByFechaDescIdEventoDesc(any(LocalDateTime.class)))
                .thenReturn(List.of(evOk, evFail, evOtroModulo));

        List<AdminDashboardResponseDTO.SerieDiariaDTO> serie = List.of(
                AdminDashboardResponseDTO.SerieDiariaDTO.builder().fecha("2026-11-28").exitos(1).fallos(1).build()
        );
        List<AuditoriaEventoDTO> recientes = List.of(AuditoriaEventoDTO.builder().idEvento(1L).build());
        when(auditoriaService.obtenerSerieDiaria(90, "SEGURIDAD_TI")).thenReturn(serie);
        when(auditoriaService.listarRecientes(8)).thenReturn(recientes);

        AdminDashboardResponseDTO dash = adminSistemaService.obtenerDashboard(150, "SEGURIDAD_TI");

        assertEquals(90, dash.getDiasPeriodo());
        assertEquals(2, dash.getUsuariosTotal());
        assertEquals(1, dash.getUsuariosActivos());
        assertEquals(1, dash.getUsuariosInactivos());
        assertEquals(1L, dash.getDistribucionRoles().get("ADMINISTRADOR_TI"));
        assertEquals(1L, dash.getDistribucionRoles().get("SIN_ROL"));

        assertEquals(2, dash.getPortalUsuariosTotal());
        assertEquals(1, dash.getPortalUsuariosActivos());
        assertEquals(1, dash.getPortalUsuariosInactivos());
        assertEquals(1, dash.getPortalCambioPendiente());
        assertEquals(1, dash.getPortalEmpresasVinculadas());

        assertEquals(2, dash.getAuditoriaTotalPeriodo());
        assertEquals(1, dash.getAuditoriaExitosPeriodo());
        assertEquals(1, dash.getAuditoriaFallosPeriodo());
        assertEquals(1, dash.getLoginsFallidosPeriodo());
        assertEquals(1, dash.getActividadDiaria().size());
        assertEquals(1, dash.getEventosRecientes().size());
    }

    @Test
    @DisplayName("obtenerMatrizRoles devuelve todos los roles del enum con conteos de activos e inactivos")
    void obtenerMatrizRoles_conUsuarios_retornaMatrizCompleta() {
        Usuario uAdmin = Usuario.builder().rol(RolUsuario.ADMINISTRADOR_TI).estadoActivo(true).build();
        Usuario uAgente = Usuario.builder().rol(RolUsuario.AGENTE_ADUANERO).estadoActivo(false).build();
        when(usuarioRepository.findAll()).thenReturn(List.of(uAdmin, uAgente));

        List<RolMatrizDTO> matriz = adminSistemaService.obtenerMatrizRoles();

        assertEquals(RolUsuario.values().length, matriz.size());
        RolMatrizDTO admin = matriz.stream()
                .filter(r -> "ADMINISTRADOR_TI".equals(r.getCodigo()))
                .findFirst()
                .orElseThrow();
        assertEquals(1, admin.getUsuariosActivos());
        assertEquals(0, admin.getUsuariosInactivos());
        assertTrue(admin.isConmutaModulos());

        RolMatrizDTO agente = matriz.stream()
                .filter(r -> "AGENTE_ADUANERO".equals(r.getCodigo()))
                .findFirst()
                .orElseThrow();
        assertEquals(0, agente.getUsuariosActivos());
        assertEquals(1, agente.getUsuariosInactivos());
        assertFalse(agente.isConmutaModulos());
    }

    @Test
    @DisplayName("obtenerDiagnosticoAlmacenamiento concilia sincronizados, baja lógica, faltantes y huérfanos")
    void obtenerDiagnosticoAlmacenamiento_conciliaEstadosYFiltraPaginacion() throws IOException {
        Files.writeString(tempDir.resolve("sync.pdf"), "123456");
        Files.writeString(tempDir.resolve("baja.jpg"), "1234");
        Files.writeString(tempDir.resolve("huerfano.txt"), "123456789");

        Usuario creador = Usuario.builder().username("admin").build();
        DocumentoAdjunto docSync = DocumentoAdjunto.builder()
                .idDocumento(1)
                .nombreOriginal("factura.pdf")
                .rutaAlmacenamiento("/sync.pdf")
                .extension("pdf")
                .formatoMime("application/pdf")
                .entidadTipo(EntidadDocumento.COTIZACION)
                .categoria(CategoriaDocumento.FACTURA)
                .tamanoBytes(6L)
                .activo(true)
                .usuarioCreador(creador)
                .fechaCreacion(LocalDateTime.now())
                .build();

        DocumentoAdjunto docBaja = DocumentoAdjunto.builder()
                .idDocumento(2)
                .nombreOriginal("foto.jpg")
                .rutaAlmacenamiento("baja.jpg")
                .extension("")
                .formatoMime("image/jpeg")
                .entidadTipo(EntidadDocumento.EXPEDIENTE)
                .categoria(CategoriaDocumento.FOTO_ALMACEN)
                .tamanoBytes(4L)
                .activo(false)
                .usuarioCreador(creador)
                .fechaCreacion(LocalDateTime.now().minusHours(1))
                .build();

        DocumentoAdjunto docFaltante = DocumentoAdjunto.builder()
                .idDocumento(3)
                .nombreOriginal("perdido.docx")
                .rutaAlmacenamiento("no-esta.docx")
                .extension(null)
                .formatoMime("application/octet-stream")
                .entidadTipo(EntidadDocumento.GENERAL)
                .categoria(CategoriaDocumento.GENERAL)
                .tamanoBytes(100L)
                .activo(true)
                .usuarioCreador(null)
                .fechaCreacion(LocalDateTime.now().minusHours(2))
                .build();

        when(documentoRepository.findAll()).thenReturn(List.of(docSync, docBaja, docFaltante));

        AdminAlmacenamientoDTO diag = adminSistemaService.obtenerDiagnosticoAlmacenamiento(
                null, "ALL", "ALL", "ALL", -1, 10);

        assertTrue(diag.isDisponible());
        assertEquals(3, diag.getArchivosEnDisco());
        assertEquals(3, diag.getRegistrosBdTotales());
        assertEquals(2, diag.getRegistrosBdActivos());
        assertEquals(1, diag.getRegistrosBdInactivos());
        assertEquals(1, diag.getArchivosSincronizados());
        assertEquals(1, diag.getArchivosFaltantesEnDisco());
        assertEquals(1, diag.getArchivosHuerfanosEnDisco());
        assertEquals(9L, diag.getBytesHuerfanosEnDisco());
        assertEquals(4, diag.getTotalElements());
        assertEquals(0, diag.getPage());
        assertEquals(10, diag.getSize());

        AdminAlmacenamientoDTO soloHuerfanos = adminSistemaService.obtenerDiagnosticoAlmacenamiento(
                "huerfano", null, null, "HUERFANO", 0, 5);
        assertEquals(1, soloHuerfanos.getTotalElements());
        assertEquals("HUERFANO", soloHuerfanos.getItems().get(0).getEstadoIntegridad());
    }

    @Test
    @DisplayName("depurarArchivosHuerfanos elimina solo archivos sin registro BD y limpia carpetas vacías")
    void depurarArchivosHuerfanos_eliminaHuerfanosYConservaRegistrados() throws IOException {
        Path subDirHuerfano = tempDir.resolve("2026/temp");
        Files.createDirectories(subDirHuerfano);
        Path archivoHuerfano = subDirHuerfano.resolve("basura.bin");
        Files.writeString(archivoHuerfano, "12345");

        Path archivoValido = tempDir.resolve("valido.pdf");
        Files.writeString(archivoValido, "pdf-ok");

        DocumentoAdjunto docValido = DocumentoAdjunto.builder()
                .idDocumento(1)
                .rutaAlmacenamiento("valido.pdf")
                .build();
        when(documentoRepository.findAll()).thenReturn(List.of(docValido));

        Map<String, Object> res = adminSistemaService.depurarArchivosHuerfanos();

        assertEquals(1L, res.get("archivosEliminados"));
        assertEquals(5L, res.get("bytesLiberados"));
        assertNotNull(res.get("timestamp"));
        assertFalse(Files.exists(archivoHuerfano));
        assertFalse(Files.exists(subDirHuerfano));
        assertTrue(Files.exists(archivoValido));

        verify(auditoriaService).registrar(eq("DOCUMENTOS"), eq("DEPURAR_ARCHIVOS_HUERFANOS"),
                eq("ALMACENAMIENTO"), isNull(), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("depurarArchivosHuerfanos cuando directorio no existe retorna cero eliminados y audita")
    void depurarArchivosHuerfanos_directorioInexistente_retornaCero() {
        ReflectionTestUtils.setField(adminSistemaService, "uploadDir", tempDir.resolve("inexistente").toString());

        Map<String, Object> res = adminSistemaService.depurarArchivosHuerfanos();

        assertEquals(0L, res.get("archivosEliminados"));
        assertEquals(0L, res.get("bytesLiberados"));
        verifyNoInteractions(documentoRepository);
        verify(auditoriaService).registrar(eq("DOCUMENTOS"), eq("DEPURAR_ARCHIVOS_HUERFANOS"),
                eq("ALMACENAMIENTO"), isNull(), anyString(), eq("EXITO"));
    }
}
