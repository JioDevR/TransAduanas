package pe.sga.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.sga.dto.response.RolResponseDTO;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.service.impl.RolServiceImpl;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de RolServiceImpl")
class RolServiceImplTest {

    @InjectMocks
    private RolServiceImpl rolService;

    @Test
    @DisplayName("listarTodos retorna todos los roles del enum RolUsuario con ID secuencial")
    void listarTodos_siempre_retornaTodosLosRolesDelEnum() {
        List<RolResponseDTO> roles = rolService.listarTodos();

        assertEquals(RolUsuario.values().length, roles.size());
        RolResponseDTO primero = roles.get(0);
        assertEquals(1, primero.getIdRol());
        assertEquals(RolUsuario.ADMINISTRADOR_TI, primero.getNombreRol());
        assertEquals("ADMINISTRADOR_TI", primero.getRol());
        assertEquals(RolUsuario.ADMINISTRADOR_TI.getEtiqueta(), primero.getDescripcion());
        assertTrue(primero.getEstadoActivo());
    }

    @Test
    @DisplayName("listarActivos retorna la misma lista completa de roles activos")
    void listarActivos_siempre_retornaTodosActivos() {
        List<RolResponseDTO> activos = rolService.listarActivos();

        assertEquals(RolUsuario.values().length, activos.size());
        assertTrue(activos.stream().allMatch(RolResponseDTO::getEstadoActivo));
    }

    @Test
    @DisplayName("buscarPorId con ID dentro de rango retorna el rol correspondiente")
    void buscarPorId_idValido_retornaRolCorrespondiente() {
        int ultimoId = RolUsuario.values().length;

        RolResponseDTO primero = rolService.buscarPorId(1);
        RolResponseDTO ultimo = rolService.buscarPorId(ultimoId);

        assertEquals(RolUsuario.ADMINISTRADOR_TI, primero.getNombreRol());
        assertEquals(RolUsuario.CONTADOR, ultimo.getNombreRol());
        assertEquals(ultimoId, ultimo.getIdRol());
    }

    @Test
    @DisplayName("buscarPorId con ID nulo lanza ResourceNotFoundException")
    void buscarPorId_idNulo_lanzaResourceNotFoundException() {
        assertThrows(ResourceNotFoundException.class, () -> rolService.buscarPorId(null));
    }

    @Test
    @DisplayName("buscarPorId con ID menor a 1 lanza ResourceNotFoundException")
    void buscarPorId_idMenorAUno_lanzaResourceNotFoundException() {
        assertThrows(ResourceNotFoundException.class, () -> rolService.buscarPorId(0));
        assertThrows(ResourceNotFoundException.class, () -> rolService.buscarPorId(-3));
    }

    @Test
    @DisplayName("buscarPorId con ID fuera de rango superior lanza ResourceNotFoundException")
    void buscarPorId_idFueraDeRango_lanzaResourceNotFoundException() {
        int fueraDeRango = RolUsuario.values().length + 1;

        assertThrows(ResourceNotFoundException.class, () -> rolService.buscarPorId(fueraDeRango));
    }
}
