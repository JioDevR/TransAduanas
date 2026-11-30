package pe.sga.integration;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import pe.sga.config.DataInitializer;
import pe.sga.config.JdbcRequestTracing;
import pe.sga.entity.Usuario;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.repository.ClienteRepository;
import pe.sga.repository.CotizacionRepository;
import pe.sga.repository.ExpedienteRepository;
import pe.sga.repository.UsuarioClienteRepository;
import tools.jackson.databind.JsonNode;

import javax.sql.DataSource;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Pruebas de Integración — Seguridad HTTP, Filtros, Actuator y DataInitializer")
class SecurityAndWebIntegrationTest extends IntegrationTestBase {

    @Autowired private DataInitializer dataInitializer;
    @Autowired private DataSource dataSource;
    @Autowired private CotizacionRepository cotizacionRepository;
    @Autowired private ExpedienteRepository expedienteRepository;
    @Autowired private UsuarioClienteRepository usuarioClienteRepository;
    @Autowired private ClienteRepository clienteRepository;

    @Test
    @DisplayName("PI-06: DataInitializer es idempotente y no duplica registros en segunda ejecución")
    void dataInitializer_segundaEjecucion_noDuplicaRegistros() {
        long usuariosAntes = usuarioRepository.count();
        long portalAntes = usuarioClienteRepository.count();
        long cotizacionesAntes = cotizacionRepository.count();
        long expedientesAntes = expedienteRepository.count();

        assertTrue(usuariosAntes >= 1);
        assertTrue(portalAntes >= 2);
        assertTrue(cotizacionesAntes >= 4);
        assertTrue(expedientesAntes >= 4);

        dataInitializer.run();

        assertEquals(usuariosAntes, usuarioRepository.count());
        assertEquals(portalAntes, usuarioClienteRepository.count());
        assertEquals(cotizacionesAntes, cotizacionRepository.count());
        assertEquals(expedientesAntes, expedienteRepository.count());
    }

    @Test
    @DisplayName("PI-07: JdbcRequestTracing con DataSource Hikari real traza con MDC y protege valores")
    void jdbcRequestTracing_conDataSourceReal_trazaSinFiltrarDatos() throws Exception {
        Logger logger = (Logger) LoggerFactory.getLogger(JdbcRequestTracing.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        try (Connection conn = dataSource.getConnection()) {
            MDC.put("requestId", "0123456789abcdef0123456789abcdef");
            try (PreparedStatement ps = conn.prepareStatement("SELECT CAST(? AS VARCHAR)")) {
                ps.setString(1, "SECRETO_INTEGRACION_SQL");
                try (ResultSet rs = ps.executeQuery()) {
                    assertTrue(rs.next());
                    assertEquals("SECRETO_INTEGRACION_SQL", rs.getString(1));
                }
            }
            assertEquals(1, appender.list.size());
            String msg = appender.list.getFirst().getFormattedMessage();
            assertTrue(msg.contains("db_system=h2"));
            assertTrue(msg.contains("outcome=SUCCESS"));
            assertFalse(msg.contains("SELECT"));
            assertFalse(msg.contains("SECRETO_INTEGRACION_SQL"));

            MDC.clear();
            try (PreparedStatement ps2 = conn.prepareStatement("SELECT 1");
                 ResultSet rs2 = ps2.executeQuery()) {
                assertTrue(rs2.next());
            }
            assertEquals(1, appender.list.size());
        } finally {
            MDC.clear();
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    @DisplayName("PI-08: Rutas públicas responden 200 y rutas protegidas sin token o con token inválido devuelven 401 JSON")
    void rutasPublicasYProtegidas_aplicanSecurityFilterChainCorrectamente() throws Exception {
        HttpResponse<String> health = call("GET", "/api/v1/health", null, null);
        assertEquals(200, health.statusCode());
        assertTrue(parseJson(health.body()).path("success").asBoolean());

        HttpResponse<String> catalogos = call("GET", "/api/v1/catalogos/puertos", null, null);
        assertEquals(200, catalogos.statusCode());

        HttpResponse<String> sinToken = call("GET", "/api/v1/clientes", null, null);
        assertEquals(401, sinToken.statusCode());
        assertFalse(parseJson(sinToken.body()).path("success").asBoolean());

        HttpResponse<String> tokenInvalido = call("GET", "/api/v1/clientes", null, "token.invalido.jwt");
        assertEquals(401, tokenInvalido.statusCode());
        assertFalse(parseJson(tokenInvalido.body()).path("success").asBoolean());
    }

    @Test
    @DisplayName("PI-09: Aislamiento RBAC y Portal B2B devuelve 403 JSON ante permisos insuficientes")
    void aislamientoRolesYPortal_retorna403Json() throws Exception {
        String portalToken = loginPortal("20370146994", "Password123!");
        HttpResponse<String> portalEnInterno = call("GET", "/api/v1/auth/me", null, portalToken);
        assertEquals(403, portalEnInterno.statusCode());
        assertFalse(parseJson(portalEnInterno.body()).path("success").asBoolean());

        Usuario comercial = ensureUsuario("comercial_sec_" + nextSeq(), RolUsuario.AGENTE_COMERCIAL);
        String comercialToken = tokenFor(comercial);
        HttpResponse<String> comercialEnAdminTi = call("GET", "/api/v1/admin/auditoria", null, comercialToken);
        assertEquals(403, comercialEnAdminTi.statusCode());
        assertFalse(parseJson(comercialEnAdminTi.body()).path("success").asBoolean());

        String adminToken = loginInterno("admin", "Password123!");
        HttpResponse<String> adminMe = call("GET", "/api/v1/auth/me", null, adminToken);
        assertEquals(200, adminMe.statusCode());
        assertEquals("admin", parseJson(adminMe.body()).path("data").path("username").asString());
    }

    @Test
    @DisplayName("PI-10: MonitoringSecurityConfig expone /actuator/prometheus en puerto management y bloquea /actuator/env")
    void monitoringActuator_exponeMetricasYProtegeConfiguracion() throws Exception {
        assertEquals(200, call("GET", "/api/v1/catalogos/puertos", null, null).statusCode());

        HttpResponse<String> prom = callManagement("/actuator/prometheus");
        assertEquals(200, prom.statusCode());
        assertTrue(prom.body().contains("jvm_memory_used_bytes"));
        assertTrue(prom.body().contains("http_server_requests_seconds_count"));
        assertTrue(prom.body().contains("service=\"sga-backend\""));

        HttpResponse<String> env = callManagement("/actuator/env");
        assertTrue(env.statusCode() == 403 || env.statusCode() == 404);
        assertFalse(env.body().contains("JWT_SECRET"));

        HttpResponse<String> promPuertoApp = call("GET", "/actuator/prometheus", null, null);
        assertEquals(401, promPuertoApp.statusCode());
    }

    @Test
    @DisplayName("PI-11: GlobalExceptionHandler + @Valid rechazan DTO inválido con HTTP 400 y sin persistir en BD")
    void dtoInvalido_retorna400ConCamposYNoInsertaEnBd() throws Exception {
        long clientesAntes = clienteRepository.count();
        String adminToken = loginInterno("admin", "Password123!");

        HttpResponse<String> res = call("POST", "/api/v1/clientes", Map.of(
                "tipoDocumento", "RUC",
                "numeroDocumento", "",
                "razonSocial", "",
                "correoContacto", "correo-invalido"
        ), adminToken);

        assertEquals(400, res.statusCode());
        JsonNode json = parseJson(res.body());
        assertFalse(json.path("success").asBoolean());
        assertTrue(json.path("data").has("numeroDocumento"));
        assertTrue(json.path("data").has("razonSocial"));
        assertTrue(json.path("data").has("correoContacto"));
        assertEquals(clientesAntes, clienteRepository.count());
    }

    @Test
    @DisplayName("PI-12: HttpRequestLoggingFilter propaga X-Request-ID válido y regenera IDs no confiables")
    void httpRequestLoggingFilter_propagaYNormalizaXRequestId() throws Exception {
        String validId = "abcdef0123456789abcdef0123456789";
        HttpResponse<String> conValido = call("GET", "/api/v1/health", null, null,
                Map.of("X-Request-ID", validId));
        assertEquals(200, conValido.statusCode());
        assertEquals(validId, conValido.headers().firstValue("X-Request-ID").orElse(null));

        HttpResponse<String> conInvalido = call("GET", "/api/v1/health", null, null,
                Map.of("X-Request-ID", "invalid-request-id-!@#"));
        assertEquals(200, conInvalido.statusCode());
        String generado = conInvalido.headers().firstValue("X-Request-ID").orElse("");
        assertTrue(generado.matches("[a-f0-9]{32}"));
        assertNotEquals("invalid-request-id-!@#", generado);
    }
}
