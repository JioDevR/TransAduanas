package pe.sga.service;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import pe.sga.dto.response.AdminDashboardResponseDTO;
import pe.sga.dto.response.AuditoriaEventoDTO;
import pe.sga.entity.AuditoriaEvento;
import pe.sga.entity.Usuario;
import pe.sga.entity.UsuarioCliente;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.repository.AuditoriaEventoRepository;
import pe.sga.service.impl.AuditoriaServiceImpl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de AuditoriaServiceImpl")
class AuditoriaServiceImplTest {

    @Mock
    private AuditoriaEventoRepository auditoriaRepository;

    @InjectMocks
    private AuditoriaServiceImpl auditoriaService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("registrar con Usuario autenticado en SecurityContext guarda actor y rol")
    void registrar_conUsuarioInternoAutenticado_guardaActorYRol() {
        Usuario usuario = Usuario.builder()
                .username("admin.ti")
                .rol(RolUsuario.ADMINISTRADOR_TI)
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(usuario, null, List.of())
        );

        auditoriaService.registrar("SEGURIDAD_TI", "CREAR", "USUARIO", "1", "Detalle", "EXITO");

        ArgumentCaptor<AuditoriaEvento> captor = ArgumentCaptor.forClass(AuditoriaEvento.class);
        verify(auditoriaRepository).save(captor.capture());
        assertEquals("admin.ti", captor.getValue().getUsuarioActor());
        assertEquals("ADMINISTRADOR_TI", captor.getValue().getRolActor());
        assertEquals("local", captor.getValue().getIpOrigen());
    }

    @Test
    @DisplayName("registrar con UsuarioCliente autenticado asigna rol CLIENTE_PORTAL")
    void registrar_conUsuarioClienteAutenticado_asignaRolClientePortal() {
        UsuarioCliente clientePortal = UsuarioCliente.builder()
                .username("empresa.b2b")
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(clientePortal, null, List.of())
        );

        auditoriaService.registrar("PORTAL_B2B", "LOGIN", "USUARIO_CLIENTE", "5", "Acceso B2B", "EXITO");

        ArgumentCaptor<AuditoriaEvento> captor = ArgumentCaptor.forClass(AuditoriaEvento.class);
        verify(auditoriaRepository).save(captor.capture());
        assertEquals("empresa.b2b", captor.getValue().getUsuarioActor());
        assertEquals("CLIENTE_PORTAL", captor.getValue().getRolActor());
    }

    @Test
    @DisplayName("registrar con principal genérico no anónimo extrae nombre y autoridad")
    void registrar_conPrincipalGenerico_extraeNombreYAutoridad() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "operador", null, List.of(new SimpleGrantedAuthority("ROLE_AGENTE")))
        );

        auditoriaService.registrar("EXPEDIENTES", "VER", "EXPEDIENTE", "10", "Consulta", "EXITO");

        ArgumentCaptor<AuditoriaEvento> captor = ArgumentCaptor.forClass(AuditoriaEvento.class);
        verify(auditoriaRepository).save(captor.capture());
        assertEquals("operador", captor.getValue().getUsuarioActor());
        assertEquals("ROLE_AGENTE", captor.getValue().getRolActor());
    }

    @Test
    @DisplayName("registrar sin autenticación o como anonymousUser usa actor SISTEMA")
    void registrar_sinAutenticacion_usaActorSistema() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("anonymousUser", null, List.of())
        );

        auditoriaService.registrar("SISTEMA", "PING", "HEALTH", null, "Ok", "EXITO");

        ArgumentCaptor<AuditoriaEvento> captor = ArgumentCaptor.forClass(AuditoriaEvento.class);
        verify(auditoriaRepository).save(captor.capture());
        assertEquals("SISTEMA", captor.getValue().getUsuarioActor());
        assertNull(captor.getValue().getRolActor());
    }

    @Test
    @DisplayName("registrarConActor resuelve IP desde X-Forwarded-For y trunca campos extensos")
    void registrarConActor_conHeaderForwardedYTextosLargos_truncaYExtraeIp() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getHeader("X-Forwarded-For")).thenReturn("200.10.20.30, 10.0.0.1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));

        String actorLargo = "a".repeat(120);
        String detalleLargo = "d".repeat(600);

        auditoriaService.registrarConActor(actorLargo, null, null, null, "ENT", "1", detalleLargo, null);

        ArgumentCaptor<AuditoriaEvento> captor = ArgumentCaptor.forClass(AuditoriaEvento.class);
        verify(auditoriaRepository).save(captor.capture());
        AuditoriaEvento saved = captor.getValue();
        assertEquals(80, saved.getUsuarioActor().length());
        assertEquals(500, saved.getDetalle().length());
        assertEquals("SISTEMA", saved.getModulo());
        assertEquals("EVENTO", saved.getAccion());
        assertEquals("EXITO", saved.getResultado());
        assertEquals("200.10.20.30", saved.getIpOrigen());
    }

    @Test
    @DisplayName("registrarConActor cuando no hay X-Forwarded-For usa remoteAddr y tolera error de BD")
    void registrarConActor_sinHeaderYErrorRepositorio_noPropagaExcepcion() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getHeader("X-Forwarded-For")).thenReturn("  ");
        when(req.getRemoteAddr()).thenReturn("192.168.1.50");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
        when(auditoriaRepository.save(any(AuditoriaEvento.class))).thenThrow(new RuntimeException("DB error"));

        assertDoesNotThrow(() ->
                auditoriaService.registrarConActor(" ", "ADMIN", "SEGURIDAD_TI", "LOGIN", "USUARIO", "1", "ok", "EXITO")
        );

        ArgumentCaptor<AuditoriaEvento> captor = ArgumentCaptor.forClass(AuditoriaEvento.class);
        verify(auditoriaRepository).save(captor.capture());
        assertEquals("SISTEMA", captor.getValue().getUsuarioActor());
        assertEquals("192.168.1.50", captor.getValue().getIpOrigen());
    }

    @Test
    @DisplayName("listar aplica trim a filtros, acota paginación y devuelve estructura paginada")
    void listar_conFiltrosYLimitesPaginacion_retornaMapaPaginado() {
        AuditoriaEvento ev = AuditoriaEvento.builder()
                .idEvento(7L)
                .fecha(LocalDateTime.now())
                .usuarioActor("jdoe")
                .rolActor("ADMINISTRADOR_TI")
                .modulo("SEGURIDAD_TI")
                .accion("CREAR_USUARIO")
                .resultado("EXITO")
                .build();
        Page<AuditoriaEvento> page = new PageImpl<>(List.of(ev), PageRequest.of(0, 100), 1);

        when(auditoriaRepository.buscarConFiltros(
                eq("jdoe"), eq("SEGURIDAD_TI"), eq("EXITO"),
                isNull(), isNull(), eq(PageRequest.of(0, 100))
        )).thenReturn(page);

        Map<String, Object> result = auditoriaService.listar(
                " jdoe ", " SEGURIDAD_TI ", " EXITO ", null, null, -5, 500);

        assertEquals(1L, result.get("totalElements"));
        assertEquals(1, result.get("totalPages"));
        assertEquals(0, result.get("page"));
        assertEquals(100, result.get("size"));
        @SuppressWarnings("unchecked")
        List<AuditoriaEventoDTO> items = (List<AuditoriaEventoDTO>) result.get("items");
        assertEquals(1, items.size());
        assertEquals(7L, items.get(0).getIdEvento());
    }

    @Test
    @DisplayName("listarRecientes acota el límite entre 1 y 50")
    void listarRecientes_acotaLimite_retornaListaMapeada() {
        AuditoriaEvento ev = AuditoriaEvento.builder().idEvento(1L).accion("LOGIN").build();
        when(auditoriaRepository.buscarConFiltros(null, null, null, null, null, PageRequest.of(0, 50)))
                .thenReturn(new PageImpl<>(List.of(ev)));

        List<AuditoriaEventoDTO> result = auditoriaService.listarRecientes(120);

        assertEquals(1, result.size());
        assertEquals("LOGIN", result.get(0).getAccion());
        verify(auditoriaRepository).buscarConFiltros(null, null, null, null, null, PageRequest.of(0, 50));
    }

    @Test
    @DisplayName("obtenerSerieDiaria agrupa éxitos y fallos filtrando por módulo")
    void obtenerSerieDiaria_conModuloFiltro_agrupaPorFecha() {
        LocalDate hoy = LocalDate.now();
        AuditoriaEvento e1 = AuditoriaEvento.builder()
                .fecha(hoy.atTime(10, 0))
                .modulo("SEGURIDAD_TI")
                .resultado("EXITO")
                .build();
        AuditoriaEvento e2 = AuditoriaEvento.builder()
                .fecha(hoy.atTime(11, 0))
                .modulo("SEGURIDAD_TI")
                .resultado("FALLO")
                .build();
        AuditoriaEvento e3 = AuditoriaEvento.builder()
                .fecha(hoy.atTime(12, 0))
                .modulo("MAESTROS")
                .resultado("ERROR")
                .build();

        when(auditoriaRepository.findByFechaGreaterThanEqualOrderByFechaDescIdEventoDesc(any(LocalDateTime.class)))
                .thenReturn(List.of(e1, e2, e3));

        List<AdminDashboardResponseDTO.SerieDiariaDTO> serie = auditoriaService.obtenerSerieDiaria(3, "SEGURIDAD_TI");

        assertEquals(3, serie.size());
        AdminDashboardResponseDTO.SerieDiariaDTO ultimoDia = serie.get(2);
        assertEquals(hoy.toString(), ultimoDia.getFecha());
        assertEquals(1L, ultimoDia.getExitos());
        assertEquals(1L, ultimoDia.getFallos());
    }

    @Test
    @DisplayName("obtenerSerieDiaria con filtro TODOS incluye todos los módulos y acota días mínimos")
    void obtenerSerieDiaria_filtroTodos_incluyeTodosModulos() {
        LocalDate hoy = LocalDate.now();
        AuditoriaEvento e1 = AuditoriaEvento.builder()
                .fecha(hoy.atTime(9, 0))
                .modulo("MAESTROS")
                .resultado("ERROR")
                .build();
        when(auditoriaRepository.findByFechaGreaterThanEqualOrderByFechaDescIdEventoDesc(any(LocalDateTime.class)))
                .thenReturn(List.of(e1));

        List<AdminDashboardResponseDTO.SerieDiariaDTO> serie = auditoriaService.obtenerSerieDiaria(0, "TODOS");

        assertEquals(1, serie.size());
        assertEquals(0L, serie.get(0).getExitos());
        assertEquals(1L, serie.get(0).getFallos());
    }
}
