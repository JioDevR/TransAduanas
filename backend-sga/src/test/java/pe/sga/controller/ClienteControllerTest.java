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
import pe.sga.dto.request.ClienteRequestDTO;
import pe.sga.dto.response.ApiResponseDTO;
import pe.sga.dto.response.ClienteResponseDTO;
import pe.sga.service.IClienteService;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de ClienteController")
class ClienteControllerTest {

    @Mock
    private IClienteService clienteService;

    @InjectMocks
    private ClienteController clienteController;

    @Test
    @DisplayName("listar debe priorizar búsqueda por término cuando buscar no está vacío")
    void listarPorTerminoDeBusqueda() {
        List<ClienteResponseDTO> expected = List.of(new ClienteResponseDTO());
        when(clienteService.buscarPorTermino("ACME", true)).thenReturn(expected);

        ResponseEntity<ApiResponseDTO<List<ClienteResponseDTO>>> response =
                clienteController.listar(true, false, "CLIENTE", "ACME");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().isSuccess());
        assertEquals("Lista de clientes recuperada exitosamente", response.getBody().getMessage());
        assertSame(expected, response.getBody().getData());
        verify(clienteService).buscarPorTermino("ACME", true);
        verifyNoMoreInteractions(clienteService);
    }

    @Test
    @DisplayName("listar debe filtrar como prospecto cuando estadoCliente es PROSPECTO")
    void listarPorEstadoClienteProspecto() {
        List<ClienteResponseDTO> expected = List.of(new ClienteResponseDTO());
        when(clienteService.listarPorTipoProspecto(true, false)).thenReturn(expected);

        ResponseEntity<ApiResponseDTO<List<ClienteResponseDTO>>> response =
                clienteController.listar(false, null, " prospecto ", "   ");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(expected, response.getBody().getData());
        verify(clienteService).listarPorTipoProspecto(true, false);
    }

    @Test
    @DisplayName("listar debe filtrar como cliente regular cuando estadoCliente es CLIENTE")
    void listarPorEstadoClienteRegular() {
        List<ClienteResponseDTO> expected = List.of(new ClienteResponseDTO());
        when(clienteService.listarPorTipoProspecto(false, true)).thenReturn(expected);

        ResponseEntity<ApiResponseDTO<List<ClienteResponseDTO>>> response =
                clienteController.listar(true, null, "CLIENTE", null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(expected, response.getBody().getData());
        verify(clienteService).listarPorTipoProspecto(false, true);
    }

    @Test
    @DisplayName("listar debe usar parámetro prospecto cuando estadoCliente es TODOS")
    void listarConEstadoTodosYProspectoExplicitado() {
        List<ClienteResponseDTO> expected = List.of(new ClienteResponseDTO());
        when(clienteService.listarPorTipoProspecto(true, false)).thenReturn(expected);

        ResponseEntity<ApiResponseDTO<List<ClienteResponseDTO>>> response =
                clienteController.listar(false, true, "TODOS", null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(expected, response.getBody().getData());
        verify(clienteService).listarPorTipoProspecto(true, false);
    }

    @Test
    @DisplayName("listar debe retornar solo activos cuando soloActivos es true sin otros filtros")
    void listarSoloActivos() {
        List<ClienteResponseDTO> expected = List.of(new ClienteResponseDTO());
        when(clienteService.listarActivos()).thenReturn(expected);

        ResponseEntity<ApiResponseDTO<List<ClienteResponseDTO>>> response =
                clienteController.listar(true, null, null, null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(expected, response.getBody().getData());
        verify(clienteService).listarActivos();
    }

    @Test
    @DisplayName("listar debe retornar todos los clientes cuando no hay filtros activos")
    void listarTodos() {
        List<ClienteResponseDTO> expected = List.of(new ClienteResponseDTO());
        when(clienteService.listarTodos()).thenReturn(expected);

        ResponseEntity<ApiResponseDTO<List<ClienteResponseDTO>>> response =
                clienteController.listar(false, null, "TODOS", null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(expected, response.getBody().getData());
        verify(clienteService).listarTodos();
    }

    @Test
    @DisplayName("buscarPorId debe retornar el cliente encontrado con 200 OK")
    void buscarPorIdDebeRetornarCliente() {
        ClienteResponseDTO expected = new ClienteResponseDTO();
        when(clienteService.buscarPorId(10)).thenReturn(expected);

        ResponseEntity<ApiResponseDTO<ClienteResponseDTO>> response = clienteController.buscarPorId(10);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().isSuccess());
        assertSame(expected, response.getBody().getData());
        verify(clienteService).buscarPorId(10);
    }

    @Test
    @DisplayName("buscarPorNumeroDocumento debe retornar el cliente encontrado con 200 OK")
    void buscarPorNumeroDocumentoDebeRetornarCliente() {
        ClienteResponseDTO expected = new ClienteResponseDTO();
        when(clienteService.buscarPorNumeroDocumento("20123456789")).thenReturn(expected);

        ResponseEntity<ApiResponseDTO<ClienteResponseDTO>> response =
                clienteController.buscarPorNumeroDocumento("20123456789");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(expected, response.getBody().getData());
        verify(clienteService).buscarPorNumeroDocumento("20123456789");
    }

    @Test
    @DisplayName("crear debe registrar cliente y retornar 201 CREATED")
    void crearDebeRetornarCreated() {
        ClienteRequestDTO request = new ClienteRequestDTO();
        ClienteResponseDTO created = new ClienteResponseDTO();
        when(clienteService.crear(request)).thenReturn(created);

        ResponseEntity<ApiResponseDTO<ClienteResponseDTO>> response = clienteController.crear(request);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().isSuccess());
        assertEquals("Cliente registrado exitosamente", response.getBody().getMessage());
        assertSame(created, response.getBody().getData());
        verify(clienteService).crear(request);
    }

    @Test
    @DisplayName("actualizar debe modificar cliente y retornar 200 OK")
    void actualizarDebeRetornarOk() {
        ClienteRequestDTO request = new ClienteRequestDTO();
        ClienteResponseDTO updated = new ClienteResponseDTO();
        when(clienteService.actualizar(7, request)).thenReturn(updated);

        ResponseEntity<ApiResponseDTO<ClienteResponseDTO>> response = clienteController.actualizar(7, request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("Cliente actualizado exitosamente", response.getBody().getMessage());
        assertSame(updated, response.getBody().getData());
        verify(clienteService).actualizar(7, request);
    }

    @Test
    @DisplayName("eliminar debe ejecutar borrado lógico y retornar 200 OK")
    void eliminarDebeRetornarOk() {
        ResponseEntity<ApiResponseDTO<Void>> response = clienteController.eliminar(7);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().isSuccess());
        assertEquals("Cliente desactivado exitosamente (borrado lógico por estado)", response.getBody().getMessage());
        assertNull(response.getBody().getData());
        verify(clienteService).eliminar(7);
    }

    @Test
    @DisplayName("reactivar debe activar el cliente y retornar 200 OK")
    void reactivarDebeRetornarOk() {
        ResponseEntity<ApiResponseDTO<Void>> response = clienteController.reactivar(7);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("Cliente reactivado exitosamente", response.getBody().getMessage());
        assertNull(response.getBody().getData());
        verify(clienteService).reactivar(7);
    }

    @Test
    @DisplayName("convertirEnCliente debe formalizar prospecto y retornar 200 OK")
    void convertirEnClienteDebeRetornarOk() {
        ClienteResponseDTO formalizado = new ClienteResponseDTO();
        when(clienteService.convertirEnCliente(12)).thenReturn(formalizado);

        ResponseEntity<ApiResponseDTO<ClienteResponseDTO>> response = clienteController.convertirEnCliente(12);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("Prospecto formalizado como cliente regular", response.getBody().getMessage());
        assertSame(formalizado, response.getBody().getData());
        verify(clienteService).convertirEnCliente(12);
    }
}
