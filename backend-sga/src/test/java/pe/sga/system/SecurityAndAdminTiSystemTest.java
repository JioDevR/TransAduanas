package pe.sga.system;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.sga.entity.Usuario;
import pe.sga.entity.enums.RolUsuario;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Pruebas de Sistema — Matriz RBAC (7 Actores), Usuarios, Auditoría y Gobierno TI")
class SecurityAndAdminTiSystemTest extends SystemTestBase {

    @Test
    @DisplayName("PS-04: Matriz RBAC completa sobre los 7 actores (6 roles internos + Portal B2B)")
    void matrizRbacCompleta_verificaAccesoAutorizadoYDenegadoPorRol() throws Exception {
        Usuario gerente = ensureUsuario("sys_gerente_rbac", RolUsuario.GERENTE_GENERAL);
        Usuario comercial = ensureUsuario("sys_comercial_rbac", RolUsuario.AGENTE_COMERCIAL);
        Usuario supervisor = ensureUsuario("sys_supervisor_rbac", RolUsuario.SUPERVISOR_ADUANERO);
        Usuario agente = ensureUsuario("sys_agente_rbac", RolUsuario.AGENTE_ADUANERO);
        Usuario contador = ensureUsuario("sys_contador_rbac", RolUsuario.CONTADOR);

        String adminToken = loginInterno("admin", "Password123!");
        String gerenteToken = loginInterno(gerente.getUsername(), "Password123!");
        String comercialToken = loginInterno(comercial.getUsername(), "Password123!");
        String supervisorToken = loginInterno(supervisor.getUsername(), "Password123!");
        String agenteToken = loginInterno(agente.getUsername(), "Password123!");
        String contadorToken = loginInterno(contador.getUsername(), "Password123!");
        String portalToken = loginPortal("20370146994", "Password123!");

        // Auditoría y Dashboard TI -> exclusivo ADMINISTRADOR_TI
        assertEquals(200, call("GET", "/api/v1/admin/auditoria", null, adminToken).statusCode());
        assertEquals(403, call("GET", "/api/v1/admin/auditoria", null, gerenteToken).statusCode());
        assertEquals(403, call("GET", "/api/v1/admin/auditoria", null, comercialToken).statusCode());
        assertEquals(403, call("GET", "/api/v1/admin/auditoria", null, supervisorToken).statusCode());
        assertEquals(403, call("GET", "/api/v1/admin/auditoria", null, agenteToken).statusCode());
        assertEquals(403, call("GET", "/api/v1/admin/auditoria", null, contadorToken).statusCode());
        assertEquals(403, call("GET", "/api/v1/admin/auditoria", null, portalToken).statusCode());

        // Finanzas / Liquidaciones (lectura) -> ADMIN_TI, GERENTE, CONTADOR
        assertEquals(200, call("GET", "/api/v1/finanzas/liquidaciones/metricas", null, contadorToken).statusCode());
        assertEquals(200, call("GET", "/api/v1/finanzas/liquidaciones/metricas", null, gerenteToken).statusCode());
        assertEquals(403, call("GET", "/api/v1/finanzas/liquidaciones/metricas", null, comercialToken).statusCode());
        assertEquals(403, call("GET", "/api/v1/finanzas/liquidaciones/metricas", null, portalToken).statusCode());

        // Almacén (lectura) -> NO permitido a AGENTE_COMERCIAL ni CLIENTE_PORTAL
        assertEquals(200, call("GET", "/api/v1/almacen", null, agenteToken).statusCode());
        assertEquals(200, call("GET", "/api/v1/almacen", null, supervisorToken).statusCode());
        assertEquals(403, call("GET", "/api/v1/almacen", null, comercialToken).statusCode());
        assertEquals(403, call("GET", "/api/v1/almacen", null, portalToken).statusCode());

        // Portal B2B -> exclusivo CLIENTE_PORTAL
        assertEquals(200, call("GET", "/api/v1/portal/perfil", null, portalToken).statusCode());
        assertEquals(403, call("GET", "/api/v1/portal/perfil", null, adminToken).statusCode());
        assertEquals(403, call("GET", "/api/v1/portal/perfil", null, comercialToken).statusCode());

        // Staff interno en /auth/me -> los 6 internos pasan, Portal B2B es rechazado (403)
        assertEquals(200, call("GET", "/api/v1/auth/me", null, comercialToken).statusCode());
        assertEquals(403, call("GET", "/api/v1/auth/me", null, portalToken).statusCode());
    }

    @Test
    @DisplayName("PS-05: Ciclo de vida de usuario interno (alta -> baja lógica bloquea login -> reactivación -> reseteo de clave)")
    void cicloVidaUsuarioInternoYResetPassword_funcionaE2e() throws Exception {
        String adminToken = loginInterno("admin", "Password123!");
        int seq = nextSeq();
        String username = "sys_user_" + seq;
        String claveInicial = "Inicial2026!";
        String claveNueva = "NuevaClave2026!";

        // 1. Crear usuario interno
        HttpResponse<String> crearRes = call("POST", "/api/v1/usuarios", Map.of(
                "rol", RolUsuario.AGENTE_COMERCIAL.name(),
                "username", username,
                "password", claveInicial,
                "nombres", "Luis",
                "apellidos", "Torres",
                "correoInstitucional", username + "@sga.pe",
                "tipoDocumento", "DNI",
                "numeroDocumento", String.format("%08d", 80000000 + seq)
        ), adminToken);
        assertEquals(201, crearRes.statusCode(), crearRes.body());
        int idUsuario = parseJson(crearRes.body()).path("data").path("idUsuario").asInt();

        // Login inicial exitoso
        assertNotNull(loginInterno(username, claveInicial));

        // 2. Baja lógica bloquea autenticación
        assertEquals(200, call("DELETE", "/api/v1/usuarios/" + idUsuario, null, adminToken).statusCode());
        HttpResponse<String> loginInactivo = call("POST", "/api/v1/auth/login",
                Map.of("username", username, "password", claveInicial), null);
        assertTrue(loginInactivo.statusCode() == 401 || loginInactivo.statusCode() == 403, loginInactivo.body());

        // 3. Reactivar y resetear contraseña
        assertEquals(200, call("PATCH", "/api/v1/usuarios/" + idUsuario + "/reactivar", null, adminToken).statusCode());
        assertEquals(200, call("PATCH", "/api/v1/usuarios/" + idUsuario + "/reset-password",
                Map.of("nuevaPassword", claveNueva), adminToken).statusCode());

        // Clave antigua falla, clave nueva autentica
        HttpResponse<String> loginAntigua = call("POST", "/api/v1/auth/login",
                Map.of("username", username, "password", claveInicial), null);
        assertEquals(401, loginAntigua.statusCode(), loginAntigua.body());
        assertNotNull(loginInterno(username, claveNueva));
    }

    @Test
    @DisplayName("PS-06: Auditoría TI end-to-end registra acciones reales y exporta reporte PDF válido")
    void auditoriaEndToEndYExportacionPdf_registranYGeneranReporte() throws Exception {
        String adminToken = loginInterno("admin", "Password123!");
        String ruc = uniqueRuc();

        // Generar eventos reales (login + creación de cliente)
        assertEquals(201, call("POST", "/api/v1/clientes", Map.of(
                "tipoDocumento", "RUC",
                "numeroDocumento", ruc,
                "razonSocial", "Cliente Auditoria " + ruc,
                "correoContacto", "aud" + nextSeq() + "@empresa.pe"
        ), adminToken).statusCode());

        HttpResponse<String> audRes = call("GET", "/api/v1/admin/auditoria?buscar=" + ruc, null, adminToken);
        assertEquals(200, audRes.statusCode(), audRes.body());
        JsonNode data = parseJson(audRes.body()).path("data");
        assertTrue(data.path("totalElements").asInt() >= 1 || data.path("items").size() >= 1, audRes.body());

        HttpResponse<byte[]> pdfRes = callBytes("GET", "/api/v1/admin/auditoria/exportar-pdf", adminToken);
        assertEquals(200, pdfRes.statusCode());
        assertTrue(pdfRes.headers().firstValue("Content-Type").orElse("").contains("application/pdf"));
        assertTrue(new String(pdfRes.body(), 0, Math.min(5, pdfRes.body().length), StandardCharsets.US_ASCII)
                .startsWith("%PDF-"));
    }

    @Test
    @DisplayName("PS-07: Dashboard TI, matriz de roles, PDF sistema y depuración real de archivos huérfanos")
    void adminSistemaDashboardYDepuracionHuerfanos_funcionaE2e() throws Exception {
        String adminToken = loginInterno("admin", "Password123!");

        assertEquals(200, call("GET", "/api/v1/admin/sistema/dashboard?dias=7", null, adminToken).statusCode());
        assertEquals(200, call("GET", "/api/v1/admin/sistema/estado", null, adminToken).statusCode());

        HttpResponse<String> matrizRes = call("GET", "/api/v1/admin/sistema/roles-matriz", null, adminToken);
        assertEquals(200, matrizRes.statusCode(), matrizRes.body());
        assertEquals(6, parseJson(matrizRes.body()).path("data").size());

        HttpResponse<byte[]> sysPdf = callBytes("GET", "/api/v1/admin/sistema/exportar-pdf?dias=7", adminToken);
        assertEquals(200, sysPdf.statusCode());
        assertTrue(new String(sysPdf.body(), 0, Math.min(5, sysPdf.body().length), StandardCharsets.US_ASCII)
                .startsWith("%PDF-"));

        // Crear archivo huérfano controlado en almacenamiento temporal y verificar diagnóstico + depuración
        Files.createDirectories(storageRoot());
        Path huerfano = storageRoot().resolve("huerfano-sistema-" + nextSeq() + ".tmp");
        Files.writeString(huerfano, "contenido huerfano de prueba");
        assertTrue(Files.exists(huerfano));

        assertEquals(200, call("GET", "/api/v1/admin/sistema/almacenamiento", null, adminToken).statusCode());

        HttpResponse<String> depurarRes = call("POST", "/api/v1/admin/sistema/almacenamiento/depurar-huerfanos",
                null, adminToken);
        assertEquals(200, depurarRes.statusCode(), depurarRes.body());
        assertTrue(parseJson(depurarRes.body()).path("data").path("archivosEliminados").asInt() >= 1);
        assertFalse(Files.exists(huerfano));
    }
}
