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
import pe.sga.dto.request.CatalogoMercanciaRequestDTO;
import pe.sga.dto.response.CatalogoMercanciaResponseDTO;
import pe.sga.entity.CatalogoMercancia;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.CatalogoMercanciaRepository;
import pe.sga.service.impl.CatalogoMercanciaServiceImpl;
import pe.sga.service.impl.CatalogoResolucionService;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de CatalogoMercanciaServiceImpl")
class CatalogoMercanciaServiceImplTest {

    @Mock
    private CatalogoMercanciaRepository mercanciaRepository;

    @Mock
    private IAuditoriaService auditoriaService;

    @Mock
    private CatalogoResolucionService catalogoResolucionService;

    @InjectMocks
    private CatalogoMercanciaServiceImpl mercanciaService;

    private CatalogoMercancia mercanciaActiva;

    @BeforeEach
    void setUp() {
        mercanciaService.setAuditoriaService(auditoriaService);
        mercanciaService.setCatalogoResolucionService(catalogoResolucionService);

        mercanciaActiva = CatalogoMercancia.builder()
                .idMercancia(1)
                .codigo("MER-001")
                .nombre("Equipos Médicos")
                .categoria("SALUD")
                .requierePermiso(true)
                .entidadReguladora("DIGEMID")
                .arancelBasePct(new BigDecimal("6.00"))
                .estado("ACTIVO")
                .build();
    }

    @Test
    @DisplayName("listarTodos retorna todas las mercancías mapeadas")
    void listarTodos_conRegistros_retornaListaMapeada() {
        when(mercanciaRepository.findAll()).thenReturn(List.of(mercanciaActiva));

        List<CatalogoMercanciaResponseDTO> result = mercanciaService.listarTodos();

        assertEquals(1, result.size());
        assertEquals("MER-001", result.get(0).getCodigo());
        assertEquals("DIGEMID", result.get(0).getEntidadReguladora());
    }

    @Test
    @DisplayName("listarTodos retorna lista vacía cuando no hay registros")
    void listarTodos_sinRegistros_retornaListaVacia() {
        when(mercanciaRepository.findAll()).thenReturn(Collections.emptyList());

        assertTrue(mercanciaService.listarTodos().isEmpty());
    }

    @Test
    @DisplayName("listarActivos consulta mercancías con estado ACTIVO")
    void listarActivos_conActivos_retornaListaActivos() {
        when(mercanciaRepository.findByEstado("ACTIVO")).thenReturn(List.of(mercanciaActiva));

        List<CatalogoMercanciaResponseDTO> result = mercanciaService.listarActivos();

        assertEquals(1, result.size());
        assertEquals("ACTIVO", result.get(0).getEstado());
        verify(mercanciaRepository).findByEstado("ACTIVO");
    }

    @Test
    @DisplayName("listarPorCategoria retorna coincidencias ignorando mayúsculas")
    void listarPorCategoria_conCategoria_retornaCoincidencias() {
        when(mercanciaRepository.findByCategoriaIgnoreCase("salud")).thenReturn(List.of(mercanciaActiva));

        List<CatalogoMercanciaResponseDTO> result = mercanciaService.listarPorCategoria("salud");

        assertEquals(1, result.size());
        assertEquals("SALUD", result.get(0).getCategoria());
    }

    @Test
    @DisplayName("buscarPorId existente retorna DTO")
    void buscarPorId_existente_retornaDto() {
        when(mercanciaRepository.findById(1)).thenReturn(Optional.of(mercanciaActiva));

        CatalogoMercanciaResponseDTO dto = mercanciaService.buscarPorId(1);

        assertEquals(1, dto.getIdMercancia());
        assertEquals("Equipos Médicos", dto.getNombre());
    }

    @Test
    @DisplayName("buscarPorId inexistente lanza ResourceNotFoundException")
    void buscarPorId_inexistente_lanzaResourceNotFoundException() {
        when(mercanciaRepository.findById(99)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> mercanciaService.buscarPorId(99));
    }

    @Test
    @DisplayName("buscarPorCodigo existente retorna DTO")
    void buscarPorCodigo_existente_retornaDto() {
        when(mercanciaRepository.findByCodigo("MER-001")).thenReturn(Optional.of(mercanciaActiva));

        CatalogoMercanciaResponseDTO dto = mercanciaService.buscarPorCodigo("MER-001");

        assertEquals("MER-001", dto.getCodigo());
    }

    @Test
    @DisplayName("buscarPorCodigo inexistente lanza ResourceNotFoundException")
    void buscarPorCodigo_inexistente_lanzaResourceNotFoundException() {
        when(mercanciaRepository.findByCodigo("NO-EXISTE")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> mercanciaService.buscarPorCodigo("NO-EXISTE"));
    }

    @Test
    @DisplayName("crear con datos válidos normaliza textos, enriquece, guarda y audita")
    void crear_datosValidos_normalizaEnriqueceYGuarda() {
        CatalogoMercanciaRequestDTO req = CatalogoMercanciaRequestDTO.builder()
                .codigo("  mer-002 ")
                .nombre("  Fertilizante Agrícola ")
                .categoria(" quimicos ")
                .requierePermiso(true)
                .entidadReguladora(" senasa ")
                .arancelBasePct(new BigDecimal("11.50"))
                .estado(" activo ")
                .build();

        when(mercanciaRepository.existsByCodigo("MER-002")).thenReturn(false);
        when(mercanciaRepository.save(any(CatalogoMercancia.class))).thenAnswer(inv -> {
            CatalogoMercancia m = inv.getArgument(0);
            m.setIdMercancia(20);
            return m;
        });

        CatalogoMercanciaResponseDTO resp = mercanciaService.crear(req);

        assertEquals(20, resp.getIdMercancia());
        assertEquals("MER-002", resp.getCodigo());
        assertEquals("Fertilizante Agrícola", resp.getNombre());
        assertEquals("QUIMICOS", resp.getCategoria());
        assertEquals("SENASA", resp.getEntidadReguladora());
        assertEquals("ACTIVO", resp.getEstado());

        verify(catalogoResolucionService).enriquecerMercancia(any(CatalogoMercancia.class));
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("CREAR_MERCANCIA"),
                eq("CATALOGO_MERCANCIA"), eq("20"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("crear con campos opcionales nulos y sin dependencias opcionales aplica defaults")
    void crear_camposOpcionalesNulosYSinDependencias_aplicaDefaults() {
        mercanciaService.setAuditoriaService(null);
        mercanciaService.setCatalogoResolucionService(null);

        CatalogoMercanciaRequestDTO req = CatalogoMercanciaRequestDTO.builder()
                .codigo("mer-003")
                .nombre("Repuesto")
                .categoria("industrial")
                .requierePermiso(null)
                .entidadReguladora(null)
                .arancelBasePct(null)
                .estado(null)
                .build();

        when(mercanciaRepository.existsByCodigo("MER-003")).thenReturn(false);
        when(mercanciaRepository.save(any(CatalogoMercancia.class))).thenAnswer(inv -> {
            CatalogoMercancia m = inv.getArgument(0);
            m.setIdMercancia(21);
            return m;
        });

        CatalogoMercanciaResponseDTO resp = mercanciaService.crear(req);

        assertFalse(resp.getRequierePermiso());
        assertNull(resp.getEntidadReguladora());
        assertEquals(BigDecimal.ZERO, resp.getArancelBasePct());
        assertEquals("ACTIVO", resp.getEstado());
    }

    @Test
    @DisplayName("crear con código duplicado lanza BadRequestException")
    void crear_codigoDuplicado_lanzaBadRequestException() {
        CatalogoMercanciaRequestDTO req = CatalogoMercanciaRequestDTO.builder()
                .codigo(" mer-001 ")
                .nombre("Duplicado")
                .categoria("SALUD")
                .build();

        when(mercanciaRepository.existsByCodigo("MER-001")).thenReturn(true);

        assertThrows(BadRequestException.class, () -> mercanciaService.crear(req));
        verify(mercanciaRepository, never()).save(any());
    }

    @Test
    @DisplayName("actualizar cuando requierePermiso es false limpia entidadReguladora")
    void actualizar_requierePermisoFalse_limpiaEntidadReguladora() {
        CatalogoMercanciaRequestDTO req = CatalogoMercanciaRequestDTO.builder()
                .nombre("Equipos Actualizados")
                .categoria("tecnologia")
                .requierePermiso(false)
                .entidadReguladora("DIGEMID")
                .arancelBasePct(new BigDecimal("4.00"))
                .estado("activo")
                .build();

        when(mercanciaRepository.findById(1)).thenReturn(Optional.of(mercanciaActiva));
        when(mercanciaRepository.save(any(CatalogoMercancia.class))).thenAnswer(inv -> inv.getArgument(0));

        CatalogoMercanciaResponseDTO resp = mercanciaService.actualizar(1, req);

        assertFalse(resp.getRequierePermiso());
        assertNull(resp.getEntidadReguladora());
        assertEquals("TECNOLOGIA", resp.getCategoria());
        verify(catalogoResolucionService).enriquecerMercancia(mercanciaActiva);
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("ACTUALIZAR_MERCANCIA"),
                eq("CATALOGO_MERCANCIA"), eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("actualizar con requierePermiso true y entidadReguladora vacía la establece en null")
    void actualizar_entidadReguladoraVacia_asignaNull() {
        CatalogoMercanciaRequestDTO req = CatalogoMercanciaRequestDTO.builder()
                .requierePermiso(true)
                .entidadReguladora("   ")
                .build();

        when(mercanciaRepository.findById(1)).thenReturn(Optional.of(mercanciaActiva));
        when(mercanciaRepository.save(any(CatalogoMercancia.class))).thenAnswer(inv -> inv.getArgument(0));

        CatalogoMercanciaResponseDTO resp = mercanciaService.actualizar(1, req);

        assertNull(resp.getEntidadReguladora());
    }

    @Test
    @DisplayName("actualizar mercancía inexistente lanza ResourceNotFoundException")
    void actualizar_inexistente_lanzaResourceNotFoundException() {
        when(mercanciaRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> mercanciaService.actualizar(404, new CatalogoMercanciaRequestDTO()));
    }

    @Test
    @DisplayName("eliminarPorEstado marca estado INACTIVO y audita")
    void eliminarPorEstado_existente_marcaInactivo() {
        when(mercanciaRepository.findById(1)).thenReturn(Optional.of(mercanciaActiva));
        when(mercanciaRepository.save(any(CatalogoMercancia.class))).thenAnswer(inv -> inv.getArgument(0));

        mercanciaService.eliminarPorEstado(1);

        ArgumentCaptor<CatalogoMercancia> captor = ArgumentCaptor.forClass(CatalogoMercancia.class);
        verify(mercanciaRepository).save(captor.capture());
        assertEquals("INACTIVO", captor.getValue().getEstado());
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("DESACTIVAR_MERCANCIA"),
                eq("CATALOGO_MERCANCIA"), eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("eliminarPorEstado inexistente lanza ResourceNotFoundException")
    void eliminarPorEstado_inexistente_lanzaResourceNotFoundException() {
        when(mercanciaRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> mercanciaService.eliminarPorEstado(404));
    }

    @Test
    @DisplayName("reactivar marca estado ACTIVO y audita")
    void reactivar_existente_marcaActivo() {
        mercanciaActiva.setEstado("INACTIVO");
        when(mercanciaRepository.findById(1)).thenReturn(Optional.of(mercanciaActiva));
        when(mercanciaRepository.save(any(CatalogoMercancia.class))).thenAnswer(inv -> inv.getArgument(0));

        mercanciaService.reactivar(1);

        assertEquals("ACTIVO", mercanciaActiva.getEstado());
        verify(mercanciaRepository).save(mercanciaActiva);
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("REACTIVAR_MERCANCIA"),
                eq("CATALOGO_MERCANCIA"), eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("reactivar inexistente lanza ResourceNotFoundException")
    void reactivar_inexistente_lanzaResourceNotFoundException() {
        when(mercanciaRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> mercanciaService.reactivar(404));
    }
}
