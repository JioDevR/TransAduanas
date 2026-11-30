package pe.sga.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import pe.sga.entity.Cliente;
import pe.sga.entity.Usuario;
import pe.sga.entity.UsuarioCliente;
import pe.sga.entity.enums.RolUsuario;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unitaria")
@DisplayName("Pruebas unitarias de JwtTokenProvider")
class JwtTokenProviderTest {

    private static final String SECRET_256_BITS = "clave-secreta-super-segura-sga-transaduanas-2026-jwt";
    private static final long EXPIRATION_MS = 3_600_000L;

    private JwtTokenProvider jwtTokenProvider;

    @BeforeEach
    void setUp() {
        jwtTokenProvider = new JwtTokenProvider();
        ReflectionTestUtils.setField(jwtTokenProvider, "jwtSecret", SECRET_256_BITS);
        ReflectionTestUtils.setField(jwtTokenProvider, "jwtExpirationMs", EXPIRATION_MS);
    }

    @Test
    @DisplayName("Debe generar un token JWT válido con los claims del personal interno")
    void debeGenerarTokenParaPersonalInterno() {
        Usuario usuario = Usuario.builder()
                .idUsuario(10)
                .username("jgarcia")
                .rol(RolUsuario.AGENTE_ADUANERO)
                .correoInstitucional("jgarcia@sga.pe")
                .build();

        String token = jwtTokenProvider.generateToken(usuario);

        assertThat(token).isNotBlank();
        assertThat(jwtTokenProvider.validateToken(token)).isTrue();
        assertThat(jwtTokenProvider.getUsernameFromToken(token)).isEqualTo("jgarcia");

        Claims claims = jwtTokenProvider.getClaimsFromToken(token);
        assertThat(claims.getSubject()).isEqualTo("jgarcia");
        assertThat(claims.get("tipoUsuario", String.class)).isEqualTo("PERSONAL_INTERNO");
        assertThat(claims.get("idUsuario", Integer.class)).isEqualTo(10);
        assertThat(claims.get("rol", String.class)).isEqualTo("AGENTE_ADUANERO");
        assertThat(claims.get("correo", String.class)).isEqualTo("jgarcia@sga.pe");
        assertThat(claims.getIssuedAt()).isNotNull();
        assertThat(claims.getExpiration()).isAfter(claims.getIssuedAt());
    }

    @Test
    @DisplayName("Debe generar un token JWT válido con los claims del cliente del portal B2B")
    void debeGenerarTokenParaClientePortal() {
        Cliente cliente = Cliente.builder()
                .idCliente(25)
                .numeroDocumento("20370146994")
                .razonSocial("Camposol S.A.")
                .correoContacto("import.export@camposol.com.pe")
                .build();

        UsuarioCliente usuarioCliente = UsuarioCliente.builder()
                .idUsuarioCliente(77)
                .username("20370146994")
                .cliente(cliente)
                .build();

        String token = jwtTokenProvider.generateTokenForPortal(usuarioCliente);

        assertThat(token).isNotBlank();
        assertThat(jwtTokenProvider.validateToken(token)).isTrue();
        assertThat(jwtTokenProvider.getUsernameFromToken(token)).isEqualTo("20370146994");

        Claims claims = jwtTokenProvider.getClaimsFromToken(token);
        assertThat(claims.getSubject()).isEqualTo("20370146994");
        assertThat(claims.get("tipoUsuario", String.class)).isEqualTo("CLIENTE_PORTAL");
        assertThat(claims.get("idUsuarioCliente", Integer.class)).isEqualTo(77);
        assertThat(claims.get("idCliente", Integer.class)).isEqualTo(25);
        assertThat(claims.get("ruc", String.class)).isEqualTo("20370146994");
        assertThat(claims.get("razonSocial", String.class)).isEqualTo("Camposol S.A.");
        assertThat(claims.get("correo", String.class)).isEqualTo("import.export@camposol.com.pe");
    }

    @Test
    @DisplayName("Debe completar con padding a 256 bits cuando el secreto configurado es corto")
    void debeSoportarSecretoMenorDe256Bits() {
        ReflectionTestUtils.setField(jwtTokenProvider, "jwtSecret", "secreto-corto");
        Usuario usuario = Usuario.builder()
                .idUsuario(1)
                .username("admin")
                .rol(RolUsuario.ADMINISTRADOR_TI)
                .correoInstitucional("admin@sga.pe")
                .build();

        String token = jwtTokenProvider.generateToken(usuario);

        assertThat(jwtTokenProvider.validateToken(token)).isTrue();
        assertThat(jwtTokenProvider.getUsernameFromToken(token)).isEqualTo("admin");
    }

    @Test
    @DisplayName("Debe retornar false cuando el token es nulo, vacío o malformado")
    void debeRechazarTokensNulosVaciosOMalformados() {
        assertThat(jwtTokenProvider.validateToken(null)).isFalse();
        assertThat(jwtTokenProvider.validateToken("")).isFalse();
        assertThat(jwtTokenProvider.validateToken("   ")).isFalse();
        assertThat(jwtTokenProvider.validateToken("no.es.un.jwt")).isFalse();
    }

    @Test
    @DisplayName("Debe retornar false cuando el token está firmado con otra clave")
    void debeRechazarTokenConFirmaInvalida() {
        String otraClave = "otra-clave-completamente-distinta-de-mas-de-32-bytes";
        String tokenAjeno = Jwts.builder()
                .subject("usuario")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000L))
                .signWith(Keys.hmacShaKeyFor(otraClave.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThat(jwtTokenProvider.validateToken(tokenAjeno)).isFalse();
        assertThatThrownBy(() -> jwtTokenProvider.getClaimsFromToken(tokenAjeno))
                .isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("Debe retornar false y lanzar ExpiredJwtException cuando el token ha expirado")
    void debeRechazarTokenExpirado() {
        ReflectionTestUtils.setField(jwtTokenProvider, "jwtExpirationMs", -5_000L);
        Usuario usuario = Usuario.builder()
                .idUsuario(2)
                .username("expirado")
                .rol(RolUsuario.CONTADOR)
                .correoInstitucional("contador@sga.pe")
                .build();

        String tokenExpirado = jwtTokenProvider.generateToken(usuario);

        assertThat(jwtTokenProvider.validateToken(tokenExpirado)).isFalse();
        assertThatThrownBy(() -> jwtTokenProvider.getUsernameFromToken(tokenExpirado))
                .isInstanceOf(ExpiredJwtException.class);
    }
}
