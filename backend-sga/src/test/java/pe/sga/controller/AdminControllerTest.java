package pe.sga.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.info.BuildProperties;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import pe.sga.dto.portal.admin.UsuarioClienteCreateDTO;
import pe.sga.dto.portal.admin.UsuarioClienteResetPasswordDTO;
import pe.sga.dto.portal.admin.UsuarioClienteResponseDTO;
import pe.sga.dto.portal.admin.UsuarioClienteUpdateDTO;
import pe.sga.dto.request.UsuarioCreateDTO;
import pe.sga.dto.request.UsuarioResetPasswordDTO;
import pe.sga.dto.request.UsuarioUpdateDTO;
import pe.sga.dto.response.*;
import pe.sga.service.*;

import javax.sql.DataSource;
import java.io.ByteArrayInputStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de Administración TI, Usuarios y Health")
class AdminControllerTest {

    @Mock private IUsuarioService usuarioService;
    @Mock private IUsuarioClienteService usuarioClienteService;
    @Mock private IAuditoriaService auditoriaService;
    @Mock private IAdminSistemaService adminSistemaService;
    @Mock private IReporteJasperService reporteJasperService;

    private UsuarioController usuarioController;
    private UsuarioClienteAdminController usuarioClienteAdminController;
    private AdminAuditoriaController adminAuditoriaController;
    private AdminSistemaController adminSistemaController;
    private HealthController healthController;

    @BeforeEach
    void setUp() {
        usuarioController = new UsuarioController(usuarioService, reporteJasperService);
        usuarioClienteAdminController = new UsuarioClienteAdminController(usuarioClienteService, reporteJasperService);
        adminAuditoriaController = new AdminAuditoriaController(auditoriaService, reporteJasperService);
        adminSistemaController = new AdminSistemaController(adminSistemaService, reporteJasperService);
        healthController = new HealthController();
    }

    @Nested
    @DisplayName("UsuarioController")
    class UsuarioEndpoints {

        @Test
        @DisplayName("listar y listarOperadoresActivos deben consultar los listados correspondientes")
        void listarYOperadores() {
            List<UsuarioResponseDTO> activos = List.of(new UsuarioResponseDTO());
            List<UsuarioResponseDTO> todos = List.of(new UsuarioResponseDTO());
            when(usuarioService.listarActivos()).thenReturn(activos);
            when(usuarioService.listarTodos()).thenReturn(todos);

            assertSame(activos, usuarioController.listar(true).getBody().getData());
            assertSame(todos, usuarioController.listar(false).getBody().getData());
            assertSame(activos, usuarioController.listarOperadoresActivos().getBody().getData());
        }

        @Test
        @DisplayName("CRUD, reactivar y resetearPassword deben delegar al servicio correctamente")
        void crudYAccionesUsuario() {
            UsuarioResponseDTO dto = new UsuarioResponseDTO();
            UsuarioCreateDTO createDto = new UsuarioCreateDTO();
            UsuarioUpdateDTO updateDto = new UsuarioUpdateDTO();
            UsuarioResetPasswordDTO resetDto = UsuarioResetPasswordDTO.builder().nuevaPassword("Nueva123!").build();

            when(usuarioService.buscarPorId(5)).thenReturn(dto);
            when(usuarioService.crear(createDto)).thenReturn(dto);
            when(usuarioService.actualizar(5, updateDto)).thenReturn(dto);

            assertSame(dto, usuarioController.buscarPorId(5).getBody().getData());
            assertEquals(HttpStatus.CREATED, usuarioController.crear(createDto).getStatusCode());
            assertSame(dto, usuarioController.actualizar(5, updateDto).getBody().getData());
            assertEquals(HttpStatus.OK, usuarioController.eliminarPorEstado(5).getStatusCode());
            assertEquals(HttpStatus.OK, usuarioController.reactivar(5).getStatusCode());
            assertEquals(HttpStatus.OK, usuarioController.resetearPassword(5, resetDto).getStatusCode());

            verify(usuarioService).eliminarPorEstado(5);
            verify(usuarioService).reactivar(5);
            verify(usuarioService).resetearPassword(5, "Nueva123!");
        }

        @Test
        @DisplayName("exportarUsuariosPdf debe ajustar el filename según soloActivos")
        void exportarUsuariosPdf() {
            when(reporteJasperService.exportarUsuariosPdf(true))
                    .thenReturn(new ByteArrayInputStream(new byte[]{1}));
            when(reporteJasperService.exportarUsuariosPdf(false))
                    .thenReturn(new ByteArrayInputStream(new byte[]{2}));

            ResponseEntity<InputStreamResource> rActivos = usuarioController.exportarUsuariosPdf(true);
            ResponseEntity<InputStreamResource> rTodos = usuarioController.exportarUsuariosPdf(false);

            assertEquals(MediaType.APPLICATION_PDF, rActivos.getHeaders().getContentType());
            assertEquals("inline; filename=reporte-usuarios-activos.pdf",
                    rActivos.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
            assertEquals("inline; filename=reporte-usuarios-listado.pdf",
                    rTodos.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
        }
    }

    @Nested
    @DisplayName("UsuarioClienteAdminController")
    class UsuarioClienteAdminEndpoints {

        @Test
        @DisplayName("listar, buscarPorId, CRUD, reactivar y resetearPassword deben delegar al servicio")
        void crudYAccionesPortalAdmin() {
            List<UsuarioClienteResponseDTO> lista = List.of(new UsuarioClienteResponseDTO());
            UsuarioClienteResponseDTO dto = new UsuarioClienteResponseDTO();
            UsuarioClienteCreateDTO createDto = UsuarioClienteCreateDTO.builder()
                    .username("portal.acme").idCliente(10).build();
            UsuarioClienteUpdateDTO updateDto = new UsuarioClienteUpdateDTO();
            UsuarioClienteResetPasswordDTO resetDto = new UsuarioClienteResetPasswordDTO();

            when(usuarioClienteService.listar(10, true, "acme")).thenReturn(lista);
            when(usuarioClienteService.buscarPorId(2)).thenReturn(dto);
            when(usuarioClienteService.crear(createDto)).thenReturn(dto);
            when(usuarioClienteService.actualizar(2, updateDto)).thenReturn(dto);

            assertSame(lista, usuarioClienteAdminController.listar(10, true, "acme").getBody().getData());
            assertSame(dto, usuarioClienteAdminController.buscarPorId(2).getBody().getData());

            ResponseEntity<ApiResponseDTO<UsuarioClienteResponseDTO>> created =
                    usuarioClienteAdminController.crear(createDto);
            assertEquals(HttpStatus.CREATED, created.getStatusCode());
            assertSame(dto, created.getBody().getData());

            assertSame(dto, usuarioClienteAdminController.actualizar(2, updateDto).getBody().getData());
            assertEquals(HttpStatus.OK, usuarioClienteAdminController.eliminarPorEstado(2).getStatusCode());
            assertEquals(HttpStatus.OK, usuarioClienteAdminController.reactivar(2).getStatusCode());
            assertEquals(HttpStatus.OK, usuarioClienteAdminController.resetearPassword(2, resetDto).getStatusCode());

            verify(usuarioClienteService).eliminarPorEstado(2);
            verify(usuarioClienteService).reactivar(2);
            verify(usuarioClienteService).resetearPassword(2, resetDto);
        }

        @Test
        @DisplayName("exportarUsuariosPortalPdf debe ajustar el filename según soloActivos")
        void exportarUsuariosPortalPdf() {
            when(reporteJasperService.exportarUsuariosPortalPdf(true))
                    .thenReturn(new ByteArrayInputStream(new byte[]{1}));
            when(reporteJasperService.exportarUsuariosPortalPdf(false))
                    .thenReturn(new ByteArrayInputStream(new byte[]{2}));

            ResponseEntity<InputStreamResource> rActivos = usuarioClienteAdminController.exportarUsuariosPortalPdf(true);
            ResponseEntity<InputStreamResource> rTodos = usuarioClienteAdminController.exportarUsuariosPortalPdf(false);

            assertEquals(MediaType.APPLICATION_PDF, rActivos.getHeaders().getContentType());
            assertEquals("inline; filename=reporte-usuarios-portal-activos.pdf",
                    rActivos.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
            assertEquals("inline; filename=reporte-usuarios-portal-listado.pdf",
                    rTodos.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
        }
    }

    @Nested
    @DisplayName("AdminAuditoriaController")
    class AdminAuditoriaEndpoints {

        @Test
        @DisplayName("listar debe convertir fechas a inicio y fin de día y manejar fechas null")
        void listarAuditoria() {
            LocalDate d1 = LocalDate.of(2026, 3, 1);
            LocalDate d2 = LocalDate.of(2026, 3, 15);
            Map<String, Object> expected = Map.of("total", 5);

            when(auditoriaService.listar("login", "AUTH", "OK", d1.atStartOfDay(), d2.atTime(LocalTime.MAX), 0, 20))
                    .thenReturn(expected);
            when(auditoriaService.listar(null, null, null, null, null, 1, 50))
                    .thenReturn(expected);

            assertSame(expected, adminAuditoriaController.listar("login", "AUTH", "OK", d1, d2, 0, 20).getBody().getData());
            assertSame(expected, adminAuditoriaController.listar(null, null, null, null, null, 1, 50).getBody().getData());
        }

        @Test
        @DisplayName("exportarPdf debe convertir fechas y retornar PDF inline")
        void exportarPdfAuditoria() {
            LocalDate d1 = LocalDate.of(2026, 4, 1);
            LocalDate d2 = LocalDate.of(2026, 4, 10);
            when(reporteJasperService.exportarAuditoriaTiPdf(
                    "err", "EXPEDIENTES", "ERROR", d1.atStartOfDay(), d2.atTime(LocalTime.MAX)))
                    .thenReturn(new ByteArrayInputStream(new byte[]{1, 2}));
            when(reporteJasperService.exportarAuditoriaTiPdf(null, null, null, null, null))
                    .thenReturn(new ByteArrayInputStream(new byte[]{3}));

            ResponseEntity<InputStreamResource> r1 =
                    adminAuditoriaController.exportarPdf("err", "EXPEDIENTES", "ERROR", d1, d2);
            ResponseEntity<InputStreamResource> r2 =
                    adminAuditoriaController.exportarPdf(null, null, null, null, null);

            assertEquals(HttpStatus.OK, r1.getStatusCode());
            assertEquals(MediaType.APPLICATION_PDF, r1.getHeaders().getContentType());
            assertEquals("inline; filename=reporte-auditoria-ti.pdf",
                    r1.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
            assertEquals(HttpStatus.OK, r2.getStatusCode());
        }
    }

    @Nested
    @DisplayName("AdminSistemaController")
    class AdminSistemaEndpoints {

        @Test
        @DisplayName("endpoints de dashboard, estado, matriz de roles, almacenamiento, depuración y PDF deben delegar")
        void endpointsSistemaTi() {
            AdminDashboardResponseDTO dashboard = new AdminDashboardResponseDTO();
            AdminSistemaEstadoDTO estado = new AdminSistemaEstadoDTO();
            List<RolMatrizDTO> matriz = List.of(new RolMatrizDTO());
            AdminAlmacenamientoDTO storage = new AdminAlmacenamientoDTO();
            Map<String, Object> depurados = Map.of("eliminados", 2);

            when(adminSistemaService.obtenerDashboard(7, "TODOS")).thenReturn(dashboard);
            when(adminSistemaService.obtenerEstadoSistema()).thenReturn(estado);
            when(adminSistemaService.obtenerMatrizRoles()).thenReturn(matriz);
            when(adminSistemaService.obtenerDiagnosticoAlmacenamiento("doc", "EXPEDIENTE", "FACTURA", "OK", 0, 20))
                    .thenReturn(storage);
            when(adminSistemaService.depurarArchivosHuerfanos()).thenReturn(depurados);
            when(reporteJasperService.exportarSistemaTiPdf(30))
                    .thenReturn(new ByteArrayInputStream(new byte[]{9}));

            assertSame(dashboard, adminSistemaController.obtenerDashboard(7, "TODOS").getBody().getData());
            assertSame(estado, adminSistemaController.obtenerEstado().getBody().getData());
            assertSame(matriz, adminSistemaController.obtenerMatrizRoles().getBody().getData());
            assertSame(storage, adminSistemaController.obtenerAlmacenamiento("doc", "EXPEDIENTE", "FACTURA", "OK", 0, 20).getBody().getData());
            assertSame(depurados, adminSistemaController.depurarHuerfanos().getBody().getData());

            ResponseEntity<InputStreamResource> pdf = adminSistemaController.exportarSistemaPdf(30);
            assertEquals(HttpStatus.OK, pdf.getStatusCode());
            assertEquals(MediaType.APPLICATION_PDF, pdf.getHeaders().getContentType());
            assertEquals("inline; filename=reporte-estado-sistema-ti.pdf",
                    pdf.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
        }
    }

    @Nested
    @DisplayName("HealthController")
    class HealthEndpoints {

        @Test
        @DisplayName("checkHealth sin DataSource debe retornar UP y dbStatus NO_VERIFICADA")
        void checkHealthSinDataSource() {
            ResponseEntity<ApiResponseDTO<Map<String, Object>>> response = healthController.checkHealth();

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Servicio operativo", response.getBody().getMessage());
            Map<String, Object> data = response.getBody().getData();
            assertEquals("UP", data.get("status"));
            assertEquals("NO_VERIFICADA", data.get("dbStatus"));
            assertEquals(0L, data.get("dbLatenciaMs"));
            assertEquals("SGA Backend API", data.get("app"));
            assertEquals("0.5.5", data.get("version"));
        }

        @Test
        @DisplayName("checkHealth con BuildProperties retorna versión dinámica")
        void checkHealthConBuildProperties() {
            Properties props = new Properties();
            props.setProperty("version", "0.5.5-build");
            healthController.setBuildProperties(new BuildProperties(props));

            ResponseEntity<ApiResponseDTO<Map<String, Object>>> response = healthController.checkHealth();

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("0.5.5-build", response.getBody().getData().get("version"));
        }

        @Test
        @DisplayName("checkHealth con DataSource operativo debe ejecutar SELECT 1 y retornar CONECTADA")
        void checkHealthConDataSourceOperativo() throws SQLException {
            DataSource ds = mock(DataSource.class);
            Connection conn = mock(Connection.class);
            Statement stmt = mock(Statement.class);
            when(ds.getConnection()).thenReturn(conn);
            when(conn.createStatement()).thenReturn(stmt);
            healthController.setDataSource(ds);

            ResponseEntity<ApiResponseDTO<Map<String, Object>>> response = healthController.checkHealth();

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Servicio operativo", response.getBody().getMessage());
            Map<String, Object> data = response.getBody().getData();
            assertEquals("UP", data.get("status"));
            assertEquals("CONECTADA", data.get("dbStatus"));
            assertTrue((Long) data.get("dbLatenciaMs") >= 1L);
            verify(stmt).execute("SELECT 1");
            verify(stmt).close();
            verify(conn).close();
        }

        @Test
        @DisplayName("checkHealth cuando DataSource falla debe retornar DEGRADED y dbStatus DESCONECTADA")
        void checkHealthConDataSourceFallido() throws SQLException {
            DataSource ds = mock(DataSource.class);
            when(ds.getConnection()).thenThrow(new SQLException("Connection refused"));
            healthController.setDataSource(ds);

            ResponseEntity<ApiResponseDTO<Map<String, Object>>> response = healthController.checkHealth();

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Servicio con base de datos degradada", response.getBody().getMessage());
            Map<String, Object> data = response.getBody().getData();
            assertEquals("DEGRADED", data.get("status"));
            assertEquals("DESCONECTADA", data.get("dbStatus"));
            assertEquals(0L, data.get("dbLatenciaMs"));
        }
    }
}
