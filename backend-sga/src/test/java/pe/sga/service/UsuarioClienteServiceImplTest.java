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
import org.springframework.security.crypto.password.PasswordEncoder;
import pe.sga.dto.portal.admin.UsuarioClienteCreateDTO;
import pe.sga.dto.portal.admin.UsuarioClienteResetPasswordDTO;
import pe.sga.dto.portal.admin.UsuarioClienteResponseDTO;
import pe.sga.dto.portal.admin.UsuarioClienteUpdateDTO;
import pe.sga.entity.Cliente;
import pe.sga.entity.UsuarioCliente;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.ClienteRepository;
import pe.sga.repository.UsuarioClienteRepository;
import pe.sga.service.impl.UsuarioClienteServiceImpl;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de UsuarioClienteServiceImpl")
class UsuarioClienteServiceImplTest {

    @Mock
    private UsuarioClienteRepository usuarioClienteRepository;

    @Mock
    private ClienteRepository clienteRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private IAuditoriaService auditoriaService;

    @InjectMocks
    private UsuarioClienteServiceImpl usuarioClienteService;

    private Cliente clienteActivo;
    private Cliente clienteSecundario;
    private UsuarioCliente usuarioPortalActivo;
    private UsuarioCliente usuarioPortalInactivo;

    @BeforeEach
    void setUp() {
        usuarioClienteService.setAuditoriaService(auditoriaService);

        clienteActivo = Cliente.builder()
                .idCliente(1)
                .tipoDocumento("RUC")
                .numeroDocumento("20100000001")
                .razonSocial("Importaciones Pacifico SAC")
                .contactoRepresentante("Carlos Ruiz")
                .direccionFiscal("Av. Elmer Faucett 500")
                .correoContacto("cruiz@pacifico.pe")
                .telefonoContacto("999111222")
                .estadoCliente("CLIENTE")
                .estadoActivo(true)
                .build();

        clienteSecundario = Cliente.builder()
                .idCliente(2)
                .tipoDocumento("RUC")
                .numeroDocumento("20200000002")
                .razonSocial("Comercial Andes EIRL")
                .contactoRepresentante("Ana Torres")
                .correoContacto("atorres@andes.pe")
                .telefonoContacto("988777666")
                .estadoActivo(true)
                .build();

        usuarioPortalActivo = UsuarioCliente.builder()
                .idUsuarioCliente(10)
                .cliente(clienteActivo)
                .username("pacifico.b2b")
                .passwordHash("hash-1")
                .estadoActivo(true)
                .debeCambiarPassword(false)
                .fechaCreacion(LocalDateTime.now().minusDays(5))
                .fechaActualizacion(LocalDateTime.now().minusDays(1))
                .build();

        usuarioPortalInactivo = UsuarioCliente.builder()
                .idUsuarioCliente(11)
                .cliente(clienteSecundario)
                .username("andes.b2b")
                .passwordHash("hash-2")
                .estadoActivo(false)
                .debeCambiarPassword(true)
                .build();
    }

    @Test
    @DisplayName("listar sin filtros retorna todos los usuarios del portal mapeados")
    void listar_sinFiltros_retornaTodos() {
        when(usuarioClienteRepository.findAllWithCliente())
                .thenReturn(List.of(usuarioPortalActivo, usuarioPortalInactivo));

        List<UsuarioClienteResponseDTO> result = usuarioClienteService.listar(null, null, "   ");

        assertEquals(2, result.size());
        assertEquals("pacifico.b2b", result.get(0).getUsername());
        assertEquals("20100000001", result.get(0).getRucCliente());
    }

    @Test
    @DisplayName("listar con filtros idCliente, soloActivos y búsqueda filtra correctamente")
    void listar_conFiltrosCombinados_filtraCoincidencias() {
        when(usuarioClienteRepository.findAllWithCliente())
                .thenReturn(List.of(usuarioPortalActivo, usuarioPortalInactivo));

        List<UsuarioClienteResponseDTO> porCliente = usuarioClienteService.listar(1, true, "PACIFICO");
        List<UsuarioClienteResponseDTO> porTelefono = usuarioClienteService.listar(null, false, "999111222");
        List<UsuarioClienteResponseDTO> sinCoincidencia = usuarioClienteService.listar(2, true, null);

        assertEquals(1, porCliente.size());
        assertEquals(10, porCliente.get(0).getIdUsuarioCliente());
        assertEquals(1, porTelefono.size());
        assertTrue(sinCoincidencia.isEmpty());
    }

    @Test
    @DisplayName("buscarPorId existente retorna UsuarioClienteResponseDTO")
    void buscarPorId_existente_retornaDto() {
        when(usuarioClienteRepository.findByIdWithCliente(10)).thenReturn(Optional.of(usuarioPortalActivo));

        UsuarioClienteResponseDTO resp = usuarioClienteService.buscarPorId(10);

        assertEquals(10, resp.getIdUsuarioCliente());
        assertEquals("Importaciones Pacifico SAC", resp.getRazonSocialCliente());
        assertEquals("Carlos Ruiz", resp.getContactoRepresentante());
    }

    @Test
    @DisplayName("buscarPorId inexistente lanza ResourceNotFoundException")
    void buscarPorId_inexistente_lanzaResourceNotFoundException() {
        when(usuarioClienteRepository.findByIdWithCliente(404)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> usuarioClienteService.buscarPorId(404));
    }

    @Test
    @DisplayName("crear con datos válidos normaliza username, actualiza contacto cliente y audita")
    void crear_datosValidos_creaUsuarioYActualizaCliente() {
        UsuarioClienteCreateDTO dto = UsuarioClienteCreateDTO.builder()
                .idCliente(1)
                .username("  Nuevo.User  ")
                .password("Temp1234")
                .contactoRepresentante("  Rosa Mendoza ")
                .correoElectronico("  ROSA@PACIFICO.PE ")
                .telefonoContacto(" 955444333 ")
                .debeCambiarPassword(null)
                .build();

        when(usuarioClienteRepository.existsByUsername("nuevo.user")).thenReturn(false);
        when(clienteRepository.findById(1)).thenReturn(Optional.of(clienteActivo));
        when(usuarioClienteRepository.findByCliente_IdCliente(1)).thenReturn(Optional.empty());
        when(passwordEncoder.encode("Temp1234")).thenReturn("hash-temp");
        when(usuarioClienteRepository.save(any(UsuarioCliente.class))).thenAnswer(inv -> {
            UsuarioCliente uc = inv.getArgument(0);
            uc.setIdUsuarioCliente(50);
            return uc;
        });

        UsuarioClienteResponseDTO resp = usuarioClienteService.crear(dto);

        assertEquals(50, resp.getIdUsuarioCliente());
        assertEquals("nuevo.user", resp.getUsername());
        assertTrue(resp.getEstadoActivo());
        assertTrue(resp.getDebeCambiarPassword());
        assertEquals("Rosa Mendoza", clienteActivo.getContactoRepresentante());
        assertEquals("rosa@pacifico.pe", clienteActivo.getCorreoContacto());
        assertEquals("955444333", clienteActivo.getTelefonoContacto());

        verify(clienteRepository).save(clienteActivo);
        verify(auditoriaService).registrar(eq("PORTAL_B2B"), eq("CREAR_USUARIO_PORTAL"),
                eq("USUARIO_CLIENTE"), eq("50"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("crear usando nombres y apellidos sin contactoRepresentante arma contacto completo")
    void crear_conNombresYApellidosSinContacto_armaContactoEnCliente() {
        usuarioClienteService.setAuditoriaService(null);
        UsuarioClienteCreateDTO dto = UsuarioClienteCreateDTO.builder()
                .idCliente(1)
                .username("user.b2b")
                .password("Temp1234")
                .nombres("Luis")
                .apellidos("Vega")
                .debeCambiarPassword(false)
                .build();

        when(usuarioClienteRepository.existsByUsername("user.b2b")).thenReturn(false);
        when(clienteRepository.findById(1)).thenReturn(Optional.of(clienteActivo));
        when(usuarioClienteRepository.findByCliente_IdCliente(1)).thenReturn(Optional.empty());
        when(passwordEncoder.encode("Temp1234")).thenReturn("hash-temp");
        when(usuarioClienteRepository.save(any(UsuarioCliente.class))).thenAnswer(inv -> {
            UsuarioCliente uc = inv.getArgument(0);
            uc.setIdUsuarioCliente(51);
            return uc;
        });

        UsuarioClienteResponseDTO resp = usuarioClienteService.crear(dto);

        assertFalse(resp.getDebeCambiarPassword());
        assertEquals("Luis Vega", clienteActivo.getContactoRepresentante());
        verify(clienteRepository).save(clienteActivo);
    }

    @Test
    @DisplayName("crear con username ya existente lanza BadRequestException")
    void crear_usernameDuplicado_lanzaBadRequestException() {
        UsuarioClienteCreateDTO dto = UsuarioClienteCreateDTO.builder()
                .idCliente(1)
                .username("PACIFICO.B2B")
                .password("Temp1234")
                .build();

        when(usuarioClienteRepository.existsByUsername("pacifico.b2b")).thenReturn(true);

        assertThrows(BadRequestException.class, () -> usuarioClienteService.crear(dto));
        verify(usuarioClienteRepository, never()).save(any());
    }

    @Test
    @DisplayName("crear con cliente inexistente lanza ResourceNotFoundException")
    void crear_clienteInexistente_lanzaResourceNotFoundException() {
        UsuarioClienteCreateDTO dto = UsuarioClienteCreateDTO.builder()
                .idCliente(99)
                .username("nuevo.b2b")
                .password("Temp1234")
                .build();

        when(usuarioClienteRepository.existsByUsername("nuevo.b2b")).thenReturn(false);
        when(clienteRepository.findById(99)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> usuarioClienteService.crear(dto));
    }

    @Test
    @DisplayName("crear para empresa cliente inactiva lanza BadRequestException")
    void crear_clienteInactivo_lanzaBadRequestException() {
        clienteActivo.setEstadoActivo(false);
        UsuarioClienteCreateDTO dto = UsuarioClienteCreateDTO.builder()
                .idCliente(1)
                .username("nuevo.b2b")
                .password("Temp1234")
                .build();

        when(usuarioClienteRepository.existsByUsername("nuevo.b2b")).thenReturn(false);
        when(clienteRepository.findById(1)).thenReturn(Optional.of(clienteActivo));

        assertThrows(BadRequestException.class, () -> usuarioClienteService.crear(dto));
        verify(usuarioClienteRepository, never()).save(any());
    }

    @Test
    @DisplayName("crear cuando la empresa cliente ya tiene cuenta asignada lanza BadRequestException")
    void crear_clienteYaTieneUsuario_lanzaBadRequestException() {
        UsuarioClienteCreateDTO dto = UsuarioClienteCreateDTO.builder()
                .idCliente(1)
                .username("segundo.b2b")
                .password("Temp1234")
                .build();

        when(usuarioClienteRepository.existsByUsername("segundo.b2b")).thenReturn(false);
        when(clienteRepository.findById(1)).thenReturn(Optional.of(clienteActivo));
        when(usuarioClienteRepository.findByCliente_IdCliente(1)).thenReturn(Optional.of(usuarioPortalActivo));

        assertThrows(BadRequestException.class, () -> usuarioClienteService.crear(dto));
        verify(usuarioClienteRepository, never()).save(any());
    }

    @Test
    @DisplayName("actualizar modifica username, contacto cliente y estados correctamente")
    void actualizar_datosValidos_actualizaUsuarioYCliente() {
        UsuarioClienteUpdateDTO dto = UsuarioClienteUpdateDTO.builder()
                .username("  Pacifico.Nuevo ")
                .contactoRepresentante("Elena Gomez")
                .correoElectronico("ELENA@PACIFICO.PE")
                .telefonoContacto("911000111")
                .estadoActivo(false)
                .debeCambiarPassword(true)
                .build();

        when(usuarioClienteRepository.findByIdWithCliente(10)).thenReturn(Optional.of(usuarioPortalActivo));
        when(usuarioClienteRepository.existsByUsername("pacifico.nuevo")).thenReturn(false);
        when(usuarioClienteRepository.save(any(UsuarioCliente.class))).thenAnswer(inv -> inv.getArgument(0));

        UsuarioClienteResponseDTO resp = usuarioClienteService.actualizar(10, dto);

        assertEquals("pacifico.nuevo", resp.getUsername());
        assertFalse(resp.getEstadoActivo());
        assertTrue(resp.getDebeCambiarPassword());
        assertEquals("Elena Gomez", clienteActivo.getContactoRepresentante());
        assertEquals("elena@pacifico.pe", clienteActivo.getCorreoContacto());
        assertEquals("911000111", clienteActivo.getTelefonoContacto());
        verify(clienteRepository).save(clienteActivo);
        verify(auditoriaService).registrar(eq("PORTAL_B2B"), eq("ACTUALIZAR_USUARIO_PORTAL"),
                eq("USUARIO_CLIENTE"), eq("10"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("actualizar con username duplicado lanza BadRequestException")
    void actualizar_usernameDuplicado_lanzaBadRequestException() {
        UsuarioClienteUpdateDTO dto = UsuarioClienteUpdateDTO.builder()
                .username("andes.b2b")
                .estadoActivo(true)
                .build();

        when(usuarioClienteRepository.findByIdWithCliente(10)).thenReturn(Optional.of(usuarioPortalActivo));
        when(usuarioClienteRepository.existsByUsername("andes.b2b")).thenReturn(true);

        assertThrows(BadRequestException.class, () -> usuarioClienteService.actualizar(10, dto));
        verify(usuarioClienteRepository, never()).save(any());
    }

    @Test
    @DisplayName("actualizar con ID inexistente lanza ResourceNotFoundException")
    void actualizar_idInexistente_lanzaResourceNotFoundException() {
        when(usuarioClienteRepository.findByIdWithCliente(999)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> usuarioClienteService.actualizar(999, new UsuarioClienteUpdateDTO()));
    }

    @Test
    @DisplayName("eliminarPorEstado desactiva cuenta B2B y audita")
    void eliminarPorEstado_existente_desactivaCuenta() {
        when(usuarioClienteRepository.findById(10)).thenReturn(Optional.of(usuarioPortalActivo));
        when(usuarioClienteRepository.save(any(UsuarioCliente.class))).thenAnswer(inv -> inv.getArgument(0));

        usuarioClienteService.eliminarPorEstado(10);

        assertFalse(usuarioPortalActivo.getEstadoActivo());
        verify(usuarioClienteRepository).save(usuarioPortalActivo);
        verify(auditoriaService).registrar(eq("PORTAL_B2B"), eq("DESACTIVAR_USUARIO_PORTAL"),
                eq("USUARIO_CLIENTE"), eq("10"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("eliminarPorEstado inexistente lanza ResourceNotFoundException")
    void eliminarPorEstado_inexistente_lanzaResourceNotFoundException() {
        when(usuarioClienteRepository.findById(777)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> usuarioClienteService.eliminarPorEstado(777));
    }

    @Test
    @DisplayName("reactivar habilita cuenta B2B y audita")
    void reactivar_existente_activaCuenta() {
        when(usuarioClienteRepository.findById(11)).thenReturn(Optional.of(usuarioPortalInactivo));
        when(usuarioClienteRepository.save(any(UsuarioCliente.class))).thenAnswer(inv -> inv.getArgument(0));

        usuarioClienteService.reactivar(11);

        assertTrue(usuarioPortalInactivo.getEstadoActivo());
        verify(usuarioClienteRepository).save(usuarioPortalInactivo);
        verify(auditoriaService).registrar(eq("PORTAL_B2B"), eq("REACTIVAR_USUARIO_PORTAL"),
                eq("USUARIO_CLIENTE"), eq("11"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("reactivar inexistente lanza ResourceNotFoundException")
    void reactivar_inexistente_lanzaResourceNotFoundException() {
        when(usuarioClienteRepository.findById(777)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> usuarioClienteService.reactivar(777));
    }

    @Test
    @DisplayName("resetearPassword actualiza hash y flag de cambio obligatorio")
    void resetearPassword_existente_actualizaPasswordYFlag() {
        UsuarioClienteResetPasswordDTO dto = UsuarioClienteResetPasswordDTO.builder()
                .nuevaPassword("Reset123")
                .forzarCambioPrimerInicio(null)
                .build();

        when(usuarioClienteRepository.findById(10)).thenReturn(Optional.of(usuarioPortalActivo));
        when(passwordEncoder.encode("Reset123")).thenReturn("hash-reset-b2b");
        when(usuarioClienteRepository.save(any(UsuarioCliente.class))).thenAnswer(inv -> inv.getArgument(0));

        usuarioClienteService.resetearPassword(10, dto);

        ArgumentCaptor<UsuarioCliente> captor = ArgumentCaptor.forClass(UsuarioCliente.class);
        verify(usuarioClienteRepository).save(captor.capture());
        assertEquals("hash-reset-b2b", captor.getValue().getPasswordHash());
        assertTrue(captor.getValue().getDebeCambiarPassword());
        verify(auditoriaService).registrar(eq("PORTAL_B2B"), eq("RESET_PASSWORD_PORTAL"),
                eq("USUARIO_CLIENTE"), eq("10"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("resetearPassword inexistente lanza ResourceNotFoundException")
    void resetearPassword_inexistente_lanzaResourceNotFoundException() {
        UsuarioClienteResetPasswordDTO dto = new UsuarioClienteResetPasswordDTO("Reset123", true);
        when(usuarioClienteRepository.findById(999)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> usuarioClienteService.resetearPassword(999, dto));
    }
}
