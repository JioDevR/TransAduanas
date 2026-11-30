package pe.sga.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import pe.sga.dto.request.LoginRequestDTO;
import pe.sga.dto.response.ApiResponseDTO;
import pe.sga.dto.response.AuthResponseDTO;
import pe.sga.dto.response.UsuarioResponseDTO;
import pe.sga.entity.Usuario;
import pe.sga.service.IUsuarioService;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de AuthController")
class AuthControllerTest {

    @Mock
    private IUsuarioService usuarioService;

    @InjectMocks
    private AuthController authController;

    @Test
    @DisplayName("login debe autenticar credenciales y retornar 200 OK con AuthResponseDTO")
    void loginDebeRetornarAuthResponse() {
        LoginRequestDTO request = new LoginRequestDTO();
        AuthResponseDTO expected = new AuthResponseDTO();
        when(usuarioService.autenticar(request)).thenReturn(expected);

        ResponseEntity<ApiResponseDTO<AuthResponseDTO>> response = authController.login(request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().isSuccess());
        assertEquals("Autenticación exitosa", response.getBody().getMessage());
        assertSame(expected, response.getBody().getData());
        verify(usuarioService).autenticar(request);
    }

    @Test
    @DisplayName("me debe retornar datos del usuario autenticado cuando tiene idUsuario válido")
    void meConUsuarioValidoDebeRetornarUsuario() {
        Usuario usuario = Usuario.builder().idUsuario(15).username("jgarcia").build();
        UsuarioResponseDTO expected = new UsuarioResponseDTO();
        when(usuarioService.buscarPorId(15)).thenReturn(expected);

        ResponseEntity<ApiResponseDTO<UsuarioResponseDTO>> response = authController.me(usuario);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().isSuccess());
        assertEquals("Usuario autenticado obtenido", response.getBody().getMessage());
        assertSame(expected, response.getBody().getData());
        verify(usuarioService).buscarPorId(15);
    }

    @Test
    @DisplayName("me debe lanzar AccessDeniedException cuando el usuario principal es null")
    void meConUsuarioNullDebeLanzarAccessDenied() {
        AccessDeniedException ex = assertThrows(AccessDeniedException.class, () -> authController.me(null));

        assertEquals("No autenticado como usuario interno", ex.getMessage());
        verifyNoInteractions(usuarioService);
    }

    @Test
    @DisplayName("me debe lanzar AccessDeniedException cuando el usuario principal tiene idUsuario null")
    void meConIdUsuarioNullDebeLanzarAccessDenied() {
        Usuario usuario = new Usuario();

        AccessDeniedException ex = assertThrows(AccessDeniedException.class, () -> authController.me(usuario));

        assertEquals("No autenticado como usuario interno", ex.getMessage());
        verifyNoInteractions(usuarioService);
    }
}
