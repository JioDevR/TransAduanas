package pe.sga.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import pe.sga.entity.Cliente;
import pe.sga.entity.Usuario;
import pe.sga.entity.UsuarioCliente;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.repository.UsuarioClienteRepository;
import pe.sga.repository.UsuarioRepository;

import java.io.IOException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de JwtAuthenticationFilter")
class JwtAuthenticationFilterTest {

    @Mock
    private JwtTokenProvider tokenProvider;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private UsuarioClienteRepository usuarioClienteRepository;

    @Mock
    private FilterChain filterChain;

    @InjectMocks
    private JwtAuthenticationFilter filter;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Debe continuar la cadena sin autenticar cuando no existe cabecera Authorization")
    void debeContinuarSinCabeceraAuthorization() throws ServletException, IOException {
        filter.doFilter(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(tokenProvider, usuarioRepository, usuarioClienteRepository);
    }

    @Test
    @DisplayName("Debe ignorar cabeceras Authorization que no usen esquema Bearer")
    void debeIgnorarCabeceraNoBearer() throws ServletException, IOException {
        request.addHeader("Authorization", "Basic dXNlcjpwYXNz");

        filter.doFilter(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(tokenProvider, usuarioRepository, usuarioClienteRepository);
    }

    @Test
    @DisplayName("Debe continuar sin autenticar cuando el token Bearer es inválido")
    void debeContinuarCuandoTokenEsInvalido() throws ServletException, IOException {
        request.addHeader("Authorization", "Bearer token-invalido");
        when(tokenProvider.validateToken("token-invalido")).thenReturn(false);

        filter.doFilter(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(tokenProvider).validateToken("token-invalido");
        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(usuarioRepository, usuarioClienteRepository);
    }

    @Test
    @DisplayName("Debe autenticar en SecurityContext a un usuario interno activo con su rol")
    void debeAutenticarUsuarioInternoActivo() throws ServletException, IOException {
        String jwt = "jwt-interno-valido";
        request.addHeader("Authorization", "Bearer " + jwt);
        Claims claims = Jwts.claims().add("tipoUsuario", "PERSONAL_INTERNO").build();
        Usuario usuario = Usuario.builder()
                .idUsuario(5)
                .username("supervisor")
                .rol(RolUsuario.SUPERVISOR_ADUANERO)
                .estadoActivo(true)
                .build();

        when(tokenProvider.validateToken(jwt)).thenReturn(true);
        when(tokenProvider.getUsernameFromToken(jwt)).thenReturn("supervisor");
        when(tokenProvider.getClaimsFromToken(jwt)).thenReturn(claims);
        when(usuarioRepository.findByUsername("supervisor")).thenReturn(Optional.of(usuario));

        filter.doFilter(request, response, filterChain);

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isNotNull();
        assertThat(auth.getPrincipal()).isSameAs(usuario);
        assertThat(auth.getCredentials()).isNull();
        assertThat(auth.getAuthorities())
                .extracting("authority")
                .containsExactly("ROLE_SUPERVISOR_ADUANERO");
        assertThat(auth.getDetails()).isNotNull();
        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(usuarioClienteRepository);
    }

    @Test
    @DisplayName("No debe autenticar a un usuario interno cuando su estadoActivo es false")
    void noDebeAutenticarUsuarioInternoInactivo() throws ServletException, IOException {
        String jwt = "jwt-interno-inactivo";
        request.addHeader("Authorization", "Bearer " + jwt);
        Claims claims = Jwts.claims().add("tipoUsuario", "PERSONAL_INTERNO").build();
        Usuario usuario = Usuario.builder()
                .idUsuario(6)
                .username("inactivo")
                .rol(RolUsuario.CONTADOR)
                .estadoActivo(false)
                .build();

        when(tokenProvider.validateToken(jwt)).thenReturn(true);
        when(tokenProvider.getUsernameFromToken(jwt)).thenReturn("inactivo");
        when(tokenProvider.getClaimsFromToken(jwt)).thenReturn(claims);
        when(usuarioRepository.findByUsername("inactivo")).thenReturn(Optional.of(usuario));

        filter.doFilter(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(filterChain).doFilter(request, response);
    }

    @Test
    @DisplayName("Debe autenticar en SecurityContext a un cliente del portal activo con ROLE_CLIENTE_PORTAL")
    void debeAutenticarClientePortalActivo() throws ServletException, IOException {
        String jwt = "jwt-portal-valido";
        request.addHeader("Authorization", "Bearer " + jwt);
        Claims claims = Jwts.claims().add("tipoUsuario", "CLIENTE_PORTAL").build();
        Cliente cliente = Cliente.builder()
                .idCliente(12)
                .numeroDocumento("20511894520")
                .razonSocial("LG Electronics Peru S.A.")
                .estadoActivo(true)
                .build();
        UsuarioCliente usuarioCliente = UsuarioCliente.builder()
                .idUsuarioCliente(33)
                .username("20511894520")
                .cliente(cliente)
                .estadoActivo(true)
                .build();

        when(tokenProvider.validateToken(jwt)).thenReturn(true);
        when(tokenProvider.getUsernameFromToken(jwt)).thenReturn("20511894520");
        when(tokenProvider.getClaimsFromToken(jwt)).thenReturn(claims);
        when(usuarioClienteRepository.findByUsername("20511894520")).thenReturn(Optional.of(usuarioCliente));

        filter.doFilter(request, response, filterChain);

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isNotNull();
        assertThat(auth.getPrincipal()).isSameAs(usuarioCliente);
        assertThat(auth.getAuthorities())
                .extracting("authority")
                .containsExactly("ROLE_CLIENTE_PORTAL");
        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(usuarioRepository);
    }

    @Test
    @DisplayName("No debe autenticar cliente del portal si el usuario o su empresa cliente están inactivos")
    void noDebeAutenticarClientePortalInactivo() throws ServletException, IOException {
        String jwt = "jwt-portal-inactivo";
        request.addHeader("Authorization", "Bearer " + jwt);
        Claims claims = Jwts.claims().add("tipoUsuario", "CLIENTE_PORTAL").build();
        Cliente clienteInactivo = Cliente.builder()
                .idCliente(15)
                .estadoActivo(false)
                .build();
        UsuarioCliente usuarioCliente = UsuarioCliente.builder()
                .idUsuarioCliente(44)
                .username("20100000001")
                .cliente(clienteInactivo)
                .estadoActivo(true)
                .build();

        when(tokenProvider.validateToken(jwt)).thenReturn(true);
        when(tokenProvider.getUsernameFromToken(jwt)).thenReturn("20100000001");
        when(tokenProvider.getClaimsFromToken(jwt)).thenReturn(claims);
        when(usuarioClienteRepository.findByUsername("20100000001")).thenReturn(Optional.of(usuarioCliente));

        filter.doFilter(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(filterChain).doFilter(request, response);
    }

    @Test
    @DisplayName("No debe autenticar cuando el usuario del token no existe en el repositorio")
    void noDebeAutenticarSiUsuarioNoExiste() throws ServletException, IOException {
        String jwt = "jwt-inexistente";
        request.addHeader("Authorization", "Bearer " + jwt);
        Claims claims = Jwts.claims().build();

        when(tokenProvider.validateToken(jwt)).thenReturn(true);
        when(tokenProvider.getUsernameFromToken(jwt)).thenReturn("fantasma");
        when(tokenProvider.getClaimsFromToken(jwt)).thenReturn(claims);
        when(usuarioRepository.findByUsername("fantasma")).thenReturn(Optional.empty());

        filter.doFilter(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(filterChain).doFilter(request, response);
    }
}
