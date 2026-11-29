package pe.sga.integration;

import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import pe.sga.config.JwtTokenProvider;
import pe.sga.entity.Sede;
import pe.sga.entity.Usuario;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.repository.SedeRepository;
import pe.sga.repository.UsuarioRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

@Tag("integracion")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("integration")
public abstract class IntegrationTestBase {

    public static final Path SHARED_STORAGE_DIR = createSharedStorageDir();

    private static final AtomicInteger SEQUENCE = new AtomicInteger(1000);

    private static Path createSharedStorageDir() {
        try {
            Path dir = Files.createTempDirectory("sga-integration-storage-");
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try (var walk = Files.walk(dir)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (Exception ignored) {
                        }
                    });
                } catch (Exception ignored) {
                }
            }));
            return dir;
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo crear el directorio temporal de integración", e);
        }
    }

    @DynamicPropertySource
    static void registerDynamicProperties(DynamicPropertyRegistry registry) {
        registry.add("app.storage.upload-dir", () -> SHARED_STORAGE_DIR.toAbsolutePath().toString());
    }

    protected final HttpClient http = HttpClient.newHttpClient();

    @Value("${local.server.port}")
    protected int serverPort;

    @Value("${local.management.port}")
    protected int managementPort;

    @Autowired
    protected JsonMapper jsonMapper;

    @Autowired
    protected JwtTokenProvider jwtTokenProvider;

    @Autowired
    protected UsuarioRepository usuarioRepository;

    @Autowired
    protected SedeRepository sedeRepository;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    protected String baseUrl() {
        return "http://127.0.0.1:" + serverPort;
    }

    protected String managementUrl() {
        return "http://127.0.0.1:" + managementPort;
    }

    protected int nextSeq() {
        return SEQUENCE.incrementAndGet();
    }

    protected String uniqueRuc() {
        return "2060" + String.format("%07d", nextSeq());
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
                    .nombres("Usuario")
                    .apellidos(rol.name())
                    .correoInstitucional(username + "." + seq + "@sga.pe")
                    .tipoDocumento("DNI")
                    .numeroDocumento(String.format("%08d", 40000000 + seq))
                    .telefono("+51 900 000 000")
                    .cargoTitulo(rol.getEtiqueta())
                    .codigoSunat("USR-" + seq)
                    .estadoActivo(true)
                    .build());
        });
    }

    protected String tokenFor(Usuario usuario) {
        return jwtTokenProvider.generateToken(usuario);
    }

    protected String loginInterno(String username, String password) throws Exception {
        HttpResponse<String> res = call("POST", "/api/v1/auth/login",
                Map.of("username", username, "password", password), null);
        return parseJson(res.body()).path("data").path("token").asString();
    }

    protected String loginPortal(String rucOUsername, String password) throws Exception {
        HttpResponse<String> res = call("POST", "/api/v1/portal/auth/login",
                Map.of("username", rucOUsername, "password", password), null);
        return parseJson(res.body()).path("data").path("token").asString();
    }
}
