package pe.sga.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.sga.dto.request.CatalogoPuertoDTO;
import pe.sga.dto.response.CatalogoPuertoResponseDTO;
import pe.sga.entity.CatalogoPuerto;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.CatalogoPuertoRepository;
import pe.sga.service.impl.CatalogoPuertoServiceImpl;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de CatalogoPuertoServiceImpl")
class CatalogoPuertoServiceImplTest {

    @Mock
    private CatalogoPuertoRepository puertoRepository;

    @Mock
    private IAuditoriaService auditoriaService;

    @InjectMocks
    private CatalogoPuertoServiceImpl puertoService;

    private CatalogoPuerto puertoCallao;

    @BeforeEach
    void setUp() {
        puertoService.setAuditoriaService(auditoriaService);

        puertoCallao = CatalogoPuerto.builder()
                .idPuerto(1)
                .codigoPuerto("PECLL")
                .nombre("Puerto del Callao")
                .pais("PERU")
                .tipo("MARITIMO")
                .estado("ACTIVO")
                .build();
    }

    @Test
    @DisplayName("listarTodos retorna todos los puertos mapeados")
    void listarTodos_conRegistros_retornaListaMapeada() {
        when(puertoRepository.findAll()).thenReturn(List.of(puertoCallao));

        List<CatalogoPuertoResponseDTO> result = puertoService.listarTodos();

        assertEquals(1, result.size());
        assertEquals("PECLL", result.get(0).getCodigoPuerto());
        assertEquals("MARITIMO", result.get(0).getTipo());
    }

    @Test
    @DisplayName("listarTodos retorna lista vacía cuando no hay puertos")
    void listarTodos_sinRegistros_retornaListaVacia() {
        when(puertoRepository.findAll()).thenReturn(Collections.emptyList());

        assertTrue(puertoService.listarTodos().isEmpty());
    }

    @Test
    @DisplayName("listarActivos consulta solo puertos con estado ACTIVO")
    void listarActivos_conActivos_retornaListaActivos() {
        when(puertoRepository.findByEstado("ACTIVO")).thenReturn(List.of(puertoCallao));

        List<CatalogoPuertoResponseDTO> result = puertoService.listarActivos();

        assertEquals(1, result.size());
        assertEquals("ACTIVO", result.get(0).getEstado());
        verify(puertoRepository).findByEstado("ACTIVO");
    }

    @Test
    @DisplayName("buscarPorId existente retorna DTO")
    void buscarPorId_existente_retornaDto() {
        when(puertoRepository.findById(1)).thenReturn(Optional.of(puertoCallao));

        CatalogoPuertoResponseDTO dto = puertoService.buscarPorId(1);

        assertEquals(1, dto.getIdPuerto());
        assertEquals("Puerto del Callao", dto.getNombre());
    }

    @Test
    @DisplayName("buscarPorId inexistente lanza ResourceNotFoundException")
    void buscarPorId_inexistente_lanzaResourceNotFoundException() {
        when(puertoRepository.findById(99)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> puertoService.buscarPorId(99));
    }

    @Test
    @DisplayName("crear con datos completos guarda puerto y registra auditoría")
    void crear_datosCompletos_retornaPuertoCreado() {
        CatalogoPuertoDTO req = CatalogoPuertoDTO.builder()
                .codigoPuerto("USMIA")
                .nombre("Aeropuerto Internacional de Miami")
                .pais("ESTADOS UNIDOS")
                .tipo("AEREO")
                .estado("ACTIVO")
                .build();

        when(puertoRepository.existsByCodigoPuerto("USMIA")).thenReturn(false);
        when(puertoRepository.save(any(CatalogoPuerto.class))).thenAnswer(inv -> {
            CatalogoPuerto p = inv.getArgument(0);
            p.setIdPuerto(10);
            return p;
        });

        CatalogoPuertoResponseDTO resp = puertoService.crear(req);

        assertEquals(10, resp.getIdPuerto());
        assertEquals("USMIA", resp.getCodigoPuerto());
        assertEquals("AEREO", resp.getTipo());
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("CREAR_PUERTO"),
                eq("CATALOGO_PUERTO"), eq("10"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("crear con tipo y estado nulos asigna valores por defecto y tolera auditoría nula")
    void crear_camposPorDefectoSinAuditoria_aplicaDefaults() {
        puertoService.setAuditoriaService(null);
        CatalogoPuertoDTO req = CatalogoPuertoDTO.builder()
                .codigoPuerto("CNSHA")
                .nombre("Puerto de Shanghái")
                .pais("CHINA")
                .tipo(null)
                .estado(null)
                .build();

        when(puertoRepository.existsByCodigoPuerto("CNSHA")).thenReturn(false);
        when(puertoRepository.save(any(CatalogoPuerto.class))).thenAnswer(inv -> {
            CatalogoPuerto p = inv.getArgument(0);
            p.setIdPuerto(11);
            return p;
        });

        CatalogoPuertoResponseDTO resp = puertoService.crear(req);

        assertEquals("MARITIMO", resp.getTipo());
        assertEquals("ACTIVO", resp.getEstado());
    }

    @Test
    @DisplayName("crear con código duplicado lanza BadRequestException")
    void crear_codigoDuplicado_lanzaBadRequestException() {
        CatalogoPuertoDTO req = CatalogoPuertoDTO.builder()
                .codigoPuerto("PECLL")
                .nombre("Callao")
                .pais("PERU")
                .build();

        when(puertoRepository.existsByCodigoPuerto("PECLL")).thenReturn(true);

        assertThrows(BadRequestException.class, () -> puertoService.crear(req));
        verify(puertoRepository, never()).save(any());
    }

    @Test
    @DisplayName("actualizar completo modifica campos y audita")
    void actualizar_datosCompletos_actualizaPuerto() {
        CatalogoPuertoDTO req = CatalogoPuertoDTO.builder()
                .nombre("Terminal Portuario Callao")
                .pais("PERÚ")
                .tipo("MULTIMODAL")
                .estado("ACTIVO")
                .build();

        when(puertoRepository.findById(1)).thenReturn(Optional.of(puertoCallao));
        when(puertoRepository.save(any(CatalogoPuerto.class))).thenAnswer(inv -> inv.getArgument(0));

        CatalogoPuertoResponseDTO resp = puertoService.actualizar(1, req);

        assertEquals("Terminal Portuario Callao", resp.getNombre());
        assertEquals("MULTIMODAL", resp.getTipo());
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("ACTUALIZAR_PUERTO"),
                eq("CATALOGO_PUERTO"), eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("actualizar parcial conserva campos nulos previos")
    void actualizar_camposNulos_conservaValoresPrevios() {
        CatalogoPuertoDTO req = CatalogoPuertoDTO.builder()
                .nombre("Callao Norte")
                .pais(null)
                .tipo(null)
                .estado(null)
                .build();

        when(puertoRepository.findById(1)).thenReturn(Optional.of(puertoCallao));
        when(puertoRepository.save(any(CatalogoPuerto.class))).thenAnswer(inv -> inv.getArgument(0));

        CatalogoPuertoResponseDTO resp = puertoService.actualizar(1, req);

        assertEquals("Callao Norte", resp.getNombre());
        assertEquals("PERU", resp.getPais());
        assertEquals("MARITIMO", resp.getTipo());
        assertEquals("ACTIVO", resp.getEstado());
    }

    @Test
    @DisplayName("actualizar puerto inexistente lanza ResourceNotFoundException")
    void actualizar_inexistente_lanzaResourceNotFoundException() {
        when(puertoRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> puertoService.actualizar(404, new CatalogoPuertoDTO()));
    }

    @Test
    @DisplayName("eliminarPorEstado cambia estado a INACTIVO y audita")
    void eliminarPorEstado_existente_desactivaPuerto() {
        when(puertoRepository.findById(1)).thenReturn(Optional.of(puertoCallao));
        when(puertoRepository.save(any(CatalogoPuerto.class))).thenAnswer(inv -> inv.getArgument(0));

        puertoService.eliminarPorEstado(1);

        assertEquals("INACTIVO", puertoCallao.getEstado());
        verify(puertoRepository).save(puertoCallao);
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("DESACTIVAR_PUERTO"),
                eq("CATALOGO_PUERTO"), eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("eliminarPorEstado inexistente lanza ResourceNotFoundException")
    void eliminarPorEstado_inexistente_lanzaResourceNotFoundException() {
        when(puertoRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> puertoService.eliminarPorEstado(404));
    }

    @Test
    @DisplayName("reactivar cambia estado a ACTIVO y audita")
    void reactivar_existente_activaPuerto() {
        puertoCallao.setEstado("INACTIVO");
        when(puertoRepository.findById(1)).thenReturn(Optional.of(puertoCallao));
        when(puertoRepository.save(any(CatalogoPuerto.class))).thenAnswer(inv -> inv.getArgument(0));

        puertoService.reactivar(1);

        assertEquals("ACTIVO", puertoCallao.getEstado());
        verify(puertoRepository).save(puertoCallao);
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("REACTIVAR_PUERTO"),
                eq("CATALOGO_PUERTO"), eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("reactivar inexistente lanza ResourceNotFoundException")
    void reactivar_inexistente_lanzaResourceNotFoundException() {
        when(puertoRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> puertoService.reactivar(404));
    }
}
