package pe.sga.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import pe.sga.config.JwtTokenProvider;
import pe.sga.dto.request.LoginRequestDTO;
import pe.sga.dto.request.UsuarioCreateDTO;
import pe.sga.dto.request.UsuarioUpdateDTO;
import pe.sga.dto.response.AuthResponseDTO;
import pe.sga.dto.response.UsuarioResponseDTO;
import pe.sga.entity.Sede;
import pe.sga.entity.Usuario;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.SedeRepository;
import pe.sga.repository.UsuarioRepository;
import pe.sga.service.impl.UsuarioServiceImpl;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de UsuarioServiceImpl")
class UsuarioServiceImplTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private SedeRepository sedeRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtTokenProvider tokenProvider;

    @Mock
    private IAuditoriaService auditoriaService;

    @InjectMocks
    private UsuarioServiceImpl usuarioService;

    private Sede sedeCallao;
    private Usuario usuarioActivo;

    @BeforeEach
    void setUp() {
        usuarioService.setAuditoriaService(auditoriaService);

        sedeCallao = Sede.builder()
                .idSede(1)
                .codigoSede("CAL-01")
                .nombre("Sede Callao")
                .tipo("SEDE_CENTRAL")
                .direccion("Av. Manco Capac 123")
                .distrito("Callao")
                .estado("OPERATIVO")
                .build();

        usuarioActivo = Usuario.builder()
                .idUsuario(10)
                .rol(RolUsuario.ADMINISTRADOR_TI)
                .sede(sedeCallao)
                .username("jdoe")
                .passwordHash("hashed-pass")
                .nombres("Juan")
                .apellidos("Doe")
                .correoInstitucional("jdoe@transaduanas.pe")
                .tipoDocumento("DNI")
                .numeroDocumento("12345678")
                .telefono("999888777")
                .cargoTitulo("Jefe de TI")
                .codigoSunat("SUNAT01")
                .estadoActivo(true)
                .ultimoAcceso(LocalDateTime.now().minusDays(1))
                .build();
    }

    @Test
    @DisplayName("autenticar con username válido retorna token y actualiza último acceso")
    void autenticar_conUsernameValido_retornaAuthResponseYAudita() {
        LoginRequestDTO req = LoginRequestDTO.builder()
                .username("  jdoe  ")
                .password("secret123")
                .build();

        when(usuarioRepository.findByUsername("jdoe")).thenReturn(Optional.of(usuarioActivo));
        when(passwordEncoder.matches("secret123", "hashed-pass")).thenReturn(true);
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
        when(tokenProvider.generateToken(usuarioActivo)).thenReturn("jwt-token-123");

        AuthResponseDTO resp = usuarioService.autenticar(req);

        assertNotNull(resp);
        assertEquals("jwt-token-123", resp.getToken());
        assertEquals("Bearer", resp.getTokenType());
        assertEquals(10, resp.getIdUsuario());
        assertEquals("jdoe", resp.getUsername());
        assertEquals("ADMINISTRADOR_TI", resp.getRol());
        assertEquals(1, resp.getIdSede());
        assertEquals("CAL-01", resp.getCodigoSede());
        assertEquals("Sede Callao", resp.getNombreSede());
        assertNotNull(usuarioActivo.getUltimoAcceso());

        verify(usuarioRepository).save(usuarioActivo);
        verify(auditoriaService).registrarConActor(
                eq("jdoe"), eq("ADMINISTRADOR_TI"), eq("SEGURIDAD_TI"),
                eq("LOGIN_EXITOSO"), eq("USUARIO"), eq("10"), anyString(), eq("EXITO")
        );
    }

    @Test
    @DisplayName("autenticar con correo institucional y sin sede asignada retorna respuesta válida")
    void autenticar_conCorreoYSinSede_retornaAuthResponseSinSede() {
        usuarioActivo.setSede(null);
        usuarioActivo.setRol(null);
        LoginRequestDTO req = LoginRequestDTO.builder()
                .username("jdoe@transaduanas.pe")
                .password("secret123")
                .build();

        when(usuarioRepository.findByUsername("jdoe@transaduanas.pe")).thenReturn(Optional.empty());
        when(usuarioRepository.findByCorreoInstitucional("jdoe@transaduanas.pe"))
                .thenReturn(Optional.of(usuarioActivo));
        when(passwordEncoder.matches("secret123", "hashed-pass")).thenReturn(true);
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
        when(tokenProvider.generateToken(usuarioActivo)).thenReturn("jwt-mail");

        AuthResponseDTO resp = usuarioService.autenticar(req);

        assertEquals("jwt-mail", resp.getToken());
        assertNull(resp.getRol());
        assertNull(resp.getIdSede());
        assertNull(resp.getCodigoSede());
        assertNull(resp.getNombreSede());
    }

    @Test
    @DisplayName("autenticar con usuario inexistente lanza BadCredentialsException y audita fallo")
    void autenticar_usuarioInexistente_lanzaBadCredentialsException() {
        LoginRequestDTO req = LoginRequestDTO.builder()
                .username(null)
                .password("123456")
                .build();

        when(usuarioRepository.findByUsername("")).thenReturn(Optional.empty());
        when(usuarioRepository.findByCorreoInstitucional("")).thenReturn(Optional.empty());

        BadCredentialsException ex = assertThrows(BadCredentialsException.class,
                () -> usuarioService.autenticar(req));

        assertEquals("Credenciales incorrectas", ex.getMessage());
        verify(auditoriaService).registrarConActor(
                eq(""), isNull(), eq("SEGURIDAD_TI"), eq("LOGIN_FALLIDO"),
                eq("USUARIO"), isNull(), anyString(), eq("FALLO")
        );
        verifyNoInteractions(tokenProvider);
    }

    @Test
    @DisplayName("autenticar con usuario inactivo lanza BadCredentialsException")
    void autenticar_usuarioInactivo_lanzaBadCredentialsException() {
        usuarioActivo.setEstadoActivo(false);
        LoginRequestDTO req = new LoginRequestDTO("jdoe", "secret123");

        when(usuarioRepository.findByUsername("jdoe")).thenReturn(Optional.of(usuarioActivo));

        BadCredentialsException ex = assertThrows(BadCredentialsException.class,
                () -> usuarioService.autenticar(req));

        assertEquals("El usuario se encuentra inactivo en el sistema", ex.getMessage());
        verify(auditoriaService).registrarConActor(
                eq("jdoe"), eq("ADMINISTRADOR_TI"), eq("SEGURIDAD_TI"),
                eq("LOGIN_FALLIDO"), eq("USUARIO"), eq("10"), anyString(), eq("FALLO")
        );
        verify(passwordEncoder, never()).matches(anyString(), anyString());
        verifyNoInteractions(tokenProvider);
    }

    @Test
    @DisplayName("autenticar con contraseña incorrecta lanza BadCredentialsException")
    void autenticar_passwordIncorrecta_lanzaBadCredentialsException() {
        LoginRequestDTO req = new LoginRequestDTO("jdoe", "wrongpass");

        when(usuarioRepository.findByUsername("jdoe")).thenReturn(Optional.of(usuarioActivo));
        when(passwordEncoder.matches("wrongpass", "hashed-pass")).thenReturn(false);

        BadCredentialsException ex = assertThrows(BadCredentialsException.class,
                () -> usuarioService.autenticar(req));

        assertEquals("Credenciales incorrectas", ex.getMessage());
        verify(auditoriaService).registrarConActor(
                eq("jdoe"), eq("ADMINISTRADOR_TI"), eq("SEGURIDAD_TI"),
                eq("LOGIN_FALLIDO"), eq("USUARIO"), eq("10"), anyString(), eq("FALLO")
        );
        verifyNoInteractions(tokenProvider);
    }

    @Test
    @DisplayName("listarTodos retorna lista mapeada de usuarios")
    void listarTodos_conUsuarios_retornaListaMapeada() {
        when(usuarioRepository.findAll()).thenReturn(List.of(usuarioActivo));

        List<UsuarioResponseDTO> result = usuarioService.listarTodos();

        assertEquals(1, result.size());
        UsuarioResponseDTO dto = result.get(0);
        assertEquals(10, dto.getIdUsuario());
        assertEquals("ADMINISTRADOR_TI", dto.getRol());
        assertEquals(1, dto.getIdRol());
        assertEquals("CAL-01", dto.getCodigoSede());
    }

    @Test
    @DisplayName("listarTodos retorna lista vacía cuando no hay registros")
    void listarTodos_sinUsuarios_retornaListaVacia() {
        when(usuarioRepository.findAll()).thenReturn(Collections.emptyList());

        List<UsuarioResponseDTO> result = usuarioService.listarTodos();

        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("listarActivos retorna solo usuarios activos mapeados")
    void listarActivos_conActivos_retornaListaActivos() {
        when(usuarioRepository.findByEstadoActivoTrue()).thenReturn(List.of(usuarioActivo));

        List<UsuarioResponseDTO> result = usuarioService.listarActivos();

        assertEquals(1, result.size());
        assertTrue(result.get(0).getEstadoActivo());
        verify(usuarioRepository).findByEstadoActivoTrue();
    }

    @Test
    @DisplayName("buscarPorId existente retorna UsuarioResponseDTO")
    void buscarPorId_existente_retornaUsuario() {
        when(usuarioRepository.findById(10)).thenReturn(Optional.of(usuarioActivo));

        UsuarioResponseDTO resp = usuarioService.buscarPorId(10);

        assertEquals("jdoe", resp.getUsername());
        assertEquals("Juan", resp.getNombres());
    }

    @Test
    @DisplayName("buscarPorId inexistente lanza ResourceNotFoundException")
    void buscarPorId_inexistente_lanzaResourceNotFoundException() {
        when(usuarioRepository.findById(999)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> usuarioService.buscarPorId(999));
    }

    @Test
    @DisplayName("buscarPorUsername existente retorna UsuarioResponseDTO")
    void buscarPorUsername_existente_retornaUsuario() {
        when(usuarioRepository.findByUsername("jdoe")).thenReturn(Optional.of(usuarioActivo));

        UsuarioResponseDTO resp = usuarioService.buscarPorUsername("jdoe");

        assertEquals(10, resp.getIdUsuario());
    }

    @Test
    @DisplayName("buscarPorUsername inexistente lanza ResourceNotFoundException")
    void buscarPorUsername_inexistente_lanzaResourceNotFoundException() {
        when(usuarioRepository.findByUsername("desconocido")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> usuarioService.buscarPorUsername("desconocido"));
    }

    @Test
    @DisplayName("crear con datos válidos y sede existente crea usuario activo y audita")
    void crear_datosValidosConSede_retornaUsuarioCreado() {
        UsuarioCreateDTO dto = UsuarioCreateDTO.builder()
                .rol(RolUsuario.AGENTE_ADUANERO)
                .idSede(1)
                .username("mperez")
                .password("clave123")
                .nombres("Maria")
                .apellidos("Perez")
                .correoInstitucional("mperez@transaduanas.pe")
                .tipoDocumento(null)
                .numeroDocumento("87654321")
                .build();

        when(usuarioRepository.existsByUsername("mperez")).thenReturn(false);
        when(usuarioRepository.existsByCorreoInstitucional("mperez@transaduanas.pe")).thenReturn(false);
        when(sedeRepository.findById(1)).thenReturn(Optional.of(sedeCallao));
        when(passwordEncoder.encode("clave123")).thenReturn("hash-clave123");
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> {
            Usuario u = inv.getArgument(0);
            u.setIdUsuario(25);
            return u;
        });

        UsuarioResponseDTO resp = usuarioService.crear(dto);

        assertEquals(25, resp.getIdUsuario());
        assertEquals("mperez", resp.getUsername());
        assertEquals("DNI", resp.getTipoDocumento());
        assertTrue(resp.getEstadoActivo());

        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarioRepository).save(captor.capture());
        assertEquals("hash-clave123", captor.getValue().getPasswordHash());
        verify(auditoriaService).registrar(eq("SEGURIDAD_TI"), eq("CREAR_USUARIO"),
                eq("USUARIO"), eq("25"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("crear sin sede ni servicio de auditoría crea usuario sin errores")
    void crear_sinSedeYSinAuditoria_creaUsuarioCorrectamente() {
        usuarioService.setAuditoriaService(null);
        UsuarioCreateDTO dto = UsuarioCreateDTO.builder()
                .rol(RolUsuario.CONTADOR)
                .username("contador1")
                .password("clave123")
                .nombres("Luis")
                .apellidos("Gomez")
                .correoInstitucional("lgomez@transaduanas.pe")
                .tipoDocumento("CE")
                .build();

        when(usuarioRepository.existsByUsername("contador1")).thenReturn(false);
        when(usuarioRepository.existsByCorreoInstitucional("lgomez@transaduanas.pe")).thenReturn(false);
        when(passwordEncoder.encode("clave123")).thenReturn("hash-ce");
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> {
            Usuario u = inv.getArgument(0);
            u.setIdUsuario(30);
            return u;
        });

        UsuarioResponseDTO resp = usuarioService.crear(dto);

        assertEquals("CE", resp.getTipoDocumento());
        assertNull(resp.getIdSede());
        verifyNoInteractions(sedeRepository);
    }

    @Test
    @DisplayName("crear con username duplicado lanza BadRequestException")
    void crear_usernameDuplicado_lanzaBadRequestException() {
        UsuarioCreateDTO dto = UsuarioCreateDTO.builder()
                .username("jdoe")
                .correoInstitucional("nuevo@transaduanas.pe")
                .build();

        when(usuarioRepository.existsByUsername("jdoe")).thenReturn(true);

        assertThrows(BadRequestException.class, () -> usuarioService.crear(dto));
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    @DisplayName("crear con correo institucional duplicado lanza BadRequestException")
    void crear_correoDuplicado_lanzaBadRequestException() {
        UsuarioCreateDTO dto = UsuarioCreateDTO.builder()
                .username("nuevo")
                .correoInstitucional("jdoe@transaduanas.pe")
                .build();

        when(usuarioRepository.existsByUsername("nuevo")).thenReturn(false);
        when(usuarioRepository.existsByCorreoInstitucional("jdoe@transaduanas.pe")).thenReturn(true);

        assertThrows(BadRequestException.class, () -> usuarioService.crear(dto));
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    @DisplayName("crear con sede inexistente lanza ResourceNotFoundException")
    void crear_sedeInexistente_lanzaResourceNotFoundException() {
        UsuarioCreateDTO dto = UsuarioCreateDTO.builder()
                .username("nuevo")
                .correoInstitucional("nuevo@transaduanas.pe")
                .idSede(99)
                .build();

        when(usuarioRepository.existsByUsername("nuevo")).thenReturn(false);
        when(usuarioRepository.existsByCorreoInstitucional("nuevo@transaduanas.pe")).thenReturn(false);
        when(sedeRepository.findById(99)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> usuarioService.crear(dto));
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    @DisplayName("actualizar completo modifica todos los campos y codifica nueva contraseña")
    void actualizar_datosCompletos_actualizaCamposYAudita() {
        Sede sedeLima = Sede.builder().idSede(2).codigoSede("LIM-01").nombre("Sede Lima").build();
        UsuarioUpdateDTO dto = UsuarioUpdateDTO.builder()
                .rol(RolUsuario.GERENTE_GENERAL)
                .idSede(2)
                .password("nuevaClave99")
                .nombres("Juan Carlos")
                .apellidos("Doe Perez")
                .correoInstitucional("jcdoe@transaduanas.pe")
                .tipoDocumento("PASAPORTE")
                .numeroDocumento("P998877")
                .telefono("911222333")
                .cargoTitulo("Gerente")
                .codigoSunat("SUNAT99")
                .estadoActivo(false)
                .build();

        when(usuarioRepository.findById(10)).thenReturn(Optional.of(usuarioActivo));
        when(sedeRepository.findById(2)).thenReturn(Optional.of(sedeLima));
        when(passwordEncoder.encode("nuevaClave99")).thenReturn("hash-nueva");
        when(usuarioRepository.existsByCorreoInstitucional("jcdoe@transaduanas.pe")).thenReturn(false);
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        UsuarioResponseDTO resp = usuarioService.actualizar(10, dto);

        assertEquals("GERENTE_GENERAL", resp.getRol());
        assertEquals(2, resp.getIdSede());
        assertEquals("jcdoe@transaduanas.pe", resp.getCorreoInstitucional());
        assertEquals("Juan Carlos", resp.getNombres());
        assertFalse(resp.getEstadoActivo());
        verify(passwordEncoder).encode("nuevaClave99");
        verify(auditoriaService).registrar(eq("SEGURIDAD_TI"), eq("ACTUALIZAR_USUARIO"),
                eq("USUARIO"), eq("10"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("actualizar con contraseña en blanco y mismo correo conserva password y no valida correo")
    void actualizar_passwordBlancoYMismoCorreo_noReencodaNiValidaDuplicado() {
        UsuarioUpdateDTO dto = UsuarioUpdateDTO.builder()
                .password("   ")
                .correoInstitucional("jdoe@transaduanas.pe")
                .telefono("900000000")
                .build();

        when(usuarioRepository.findById(10)).thenReturn(Optional.of(usuarioActivo));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        UsuarioResponseDTO resp = usuarioService.actualizar(10, dto);

        assertEquals("900000000", resp.getTelefono());
        assertEquals("hashed-pass", usuarioActivo.getPasswordHash());
        verify(passwordEncoder, never()).encode(anyString());
        verify(usuarioRepository, never()).existsByCorreoInstitucional(anyString());
    }

    @Test
    @DisplayName("actualizar usuario inexistente lanza ResourceNotFoundException")
    void actualizar_usuarioInexistente_lanzaResourceNotFoundException() {
        when(usuarioRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> usuarioService.actualizar(404, new UsuarioUpdateDTO()));
    }

    @Test
    @DisplayName("actualizar con sede inexistente lanza ResourceNotFoundException")
    void actualizar_sedeInexistente_lanzaResourceNotFoundException() {
        UsuarioUpdateDTO dto = UsuarioUpdateDTO.builder().idSede(77).build();
        when(usuarioRepository.findById(10)).thenReturn(Optional.of(usuarioActivo));
        when(sedeRepository.findById(77)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> usuarioService.actualizar(10, dto));
    }

    @Test
    @DisplayName("actualizar con correo ya usado por otro usuario lanza BadRequestException")
    void actualizar_correoDuplicado_lanzaBadRequestException() {
        UsuarioUpdateDTO dto = UsuarioUpdateDTO.builder()
                .correoInstitucional("otro@transaduanas.pe")
                .build();

        when(usuarioRepository.findById(10)).thenReturn(Optional.of(usuarioActivo));
        when(usuarioRepository.existsByCorreoInstitucional("otro@transaduanas.pe")).thenReturn(true);

        assertThrows(BadRequestException.class, () -> usuarioService.actualizar(10, dto));
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    @DisplayName("eliminarPorEstado desactiva lógicamente al usuario y audita")
    void eliminarPorEstado_existente_desactivaUsuario() {
        when(usuarioRepository.findById(10)).thenReturn(Optional.of(usuarioActivo));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        usuarioService.eliminarPorEstado(10);

        assertFalse(usuarioActivo.getEstadoActivo());
        verify(usuarioRepository).save(usuarioActivo);
        verify(auditoriaService).registrar(eq("SEGURIDAD_TI"), eq("DESACTIVAR_USUARIO"),
                eq("USUARIO"), eq("10"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("eliminarPorEstado con ID inexistente lanza ResourceNotFoundException")
    void eliminarPorEstado_inexistente_lanzaResourceNotFoundException() {
        when(usuarioRepository.findById(99)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> usuarioService.eliminarPorEstado(99));
    }

    @Test
    @DisplayName("reactivar habilita al usuario inactivo y audita")
    void reactivar_existente_activaUsuario() {
        usuarioActivo.setEstadoActivo(false);
        when(usuarioRepository.findById(10)).thenReturn(Optional.of(usuarioActivo));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        usuarioService.reactivar(10);

        assertTrue(usuarioActivo.getEstadoActivo());
        verify(usuarioRepository).save(usuarioActivo);
        verify(auditoriaService).registrar(eq("SEGURIDAD_TI"), eq("REACTIVAR_USUARIO"),
                eq("USUARIO"), eq("10"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("reactivar con ID inexistente lanza ResourceNotFoundException")
    void reactivar_inexistente_lanzaResourceNotFoundException() {
        when(usuarioRepository.findById(99)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> usuarioService.reactivar(99));
    }

    @Test
    @DisplayName("resetearPassword con contraseña válida actualiza hash y audita")
    void resetearPassword_passwordValida_actualizaHash() {
        when(usuarioRepository.findById(10)).thenReturn(Optional.of(usuarioActivo));
        when(passwordEncoder.encode("Nueva123")).thenReturn("hash-reset");
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        usuarioService.resetearPassword(10, "Nueva123");

        assertEquals("hash-reset", usuarioActivo.getPasswordHash());
        verify(usuarioRepository).save(usuarioActivo);
        verify(auditoriaService).registrar(eq("SEGURIDAD_TI"), eq("RESET_PASSWORD_INTERNO"),
                eq("USUARIO"), eq("10"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("resetearPassword con contraseña nula o menor a 6 caracteres lanza BadRequestException")
    void resetearPassword_passwordInvalida_lanzaBadRequestException() {
        assertThrows(BadRequestException.class, () -> usuarioService.resetearPassword(10, null));
        assertThrows(BadRequestException.class, () -> usuarioService.resetearPassword(10, "  123  "));
        assertThrows(BadRequestException.class, () -> usuarioService.resetearPassword(10, "12345"));
        verifyNoInteractions(usuarioRepository);
    }

    @Test
    @DisplayName("resetearPassword con usuario inexistente lanza ResourceNotFoundException")
    void resetearPassword_usuarioInexistente_lanzaResourceNotFoundException() {
        when(usuarioRepository.findById(999)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> usuarioService.resetearPassword(999, "Valida123"));
    }
}
