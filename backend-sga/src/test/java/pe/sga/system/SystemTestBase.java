package pe.sga.system;

import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import pe.sga.entity.CatalogoPuerto;
import pe.sga.entity.Sede;
import pe.sga.entity.Usuario;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.integration.IntegrationTestBase;
import pe.sga.repository.CatalogoPuertoRepository;
import pe.sga.repository.SedeRepository;
import pe.sga.repository.UsuarioRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

@Tag("sistema")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("integration")
public abstract class SystemTestBase {

    private static final AtomicInteger SYS_SEQ = new AtomicInteger(5000);

    @DynamicPropertySource
    static void registerDynamicProperties(DynamicPropertyRegistry registry) {
        registry.add("app.storage.upload-dir",
                () -> IntegrationTestBase.SHARED_STORAGE_DIR.toAbsolutePath().toString());
    }

    protected final HttpClient http = HttpClient.newHttpClient();

    @Value("${local.server.port}")
    protected int serverPort;

    @Value("${local.management.port}")
    protected int managementPort;

    @Autowired protected JsonMapper jsonMapper;
    @Autowired protected UsuarioRepository usuarioRepository;
    @Autowired protected SedeRepository sedeRepository;
    @Autowired protected CatalogoPuertoRepository puertoRepository;
    @Autowired protected PasswordEncoder passwordEncoder;

    protected Path storageRoot() {
        return IntegrationTestBase.SHARED_STORAGE_DIR;
    }

    protected String baseUrl() {
        return "http://127.0.0.1:" + serverPort;
    }

    protected String managementUrl() {
        return "http://127.0.0.1:" + managementPort;
    }

    protected int nextSeq() {
        return SYS_SEQ.incrementAndGet();
    }

    protected String uniqueRuc() {
        return "2070" + String.format("%07d", nextSeq());
    }

    protected HttpResponse<String> call(String method, String path, Object body, String token) throws Exception {
        return call(method, path, body, token, Map.of());
    }

    protected HttpResponse<String> call(
            String method,
            String path,
            Object body,
            String token,
            Map<String, String> extraHeaders
    ) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl() + path));
        if (token != null && !token.isBlank()) {
            builder.header("Authorization", "Bearer " + token);
        }
        for (Map.Entry<String, String> header : extraHeaders.entrySet()) {
            builder.header(header.getKey(), header.getValue());
        }
        if (body != null) {
            String json = body instanceof String raw ? raw : jsonMapper.writeValueAsString(body);
            builder.header("Content-Type", "application/json");
            builder.method(method, HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    protected HttpResponse<byte[]> callBytes(String method, String path, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl() + path))
                .method(method, HttpRequest.BodyPublishers.noBody());
        if (token != null && !token.isBlank()) {
            builder.header("Authorization", "Bearer " + token);
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    protected HttpResponse<String> callManagement(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(managementUrl() + path)).GET().build();
        return http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    protected JsonNode parseJson(String raw) {
        return jsonMapper.readTree(raw);
    }

    protected Usuario ensureUsuario(String username, RolUsuario rol) {
        return usuarioRepository.findByUsername(username).orElseGet(() -> {
            Sede sede = sedeRepository.findAll().stream().findFirst().orElse(null);
            int seq = nextSeq();
            return usuarioRepository.save(Usuario.builder()
                    .rol(rol)
                    .sede(sede)
                    .username(username)
                    .passwordHash(passwordEncoder.encode("Password123!"))
                    .nombres("Sistema")
                    .apellidos(rol.name())
                    .correoInstitucional(username + "." + seq + "@sga.pe")
                    .tipoDocumento("DNI")
                    .numeroDocumento(String.format("%08d", 70000000 + seq))
                    .telefono("+51 911 222 333")
                    .cargoTitulo(rol.getEtiqueta())
                    .codigoSunat("SYS-" + seq)
                    .estadoActivo(true)
                    .build());
        });
    }

    protected String loginInterno(String username, String password) throws Exception {
        HttpResponse<String> res = call("POST", "/api/v1/auth/login",
                Map.of("username", username, "password", password), null);
        if (res.statusCode() != 200) {
            throw new AssertionError("Login interno falló (" + res.statusCode() + "): " + res.body());
        }
        return parseJson(res.body()).path("data").path("token").asString();
    }

    protected String loginPortal(String username, String password) throws Exception {
        HttpResponse<String> res = call("POST", "/api/v1/portal/auth/login",
                Map.of("username", username, "password", password), null);
        if (res.statusCode() != 200) {
            throw new AssertionError("Login portal falló (" + res.statusCode() + "): " + res.body());
        }
        return parseJson(res.body()).path("data").path("token").asString();
    }

    protected List<CatalogoPuerto> puertosDisponibles() {
        return puertoRepository.findAll();
    }
}
