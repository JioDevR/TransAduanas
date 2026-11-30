package pe.sga.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.sga.dto.request.CatalogoTipoCargaDTO;
import pe.sga.dto.response.CatalogoTipoCargaResponseDTO;
import pe.sga.entity.CatalogoTipoCarga;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.CatalogoTipoCargaRepository;
import pe.sga.service.impl.CatalogoTipoCargaServiceImpl;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de CatalogoTipoCargaServiceImpl")
class CatalogoTipoCargaServiceImplTest {

    @Mock
    private CatalogoTipoCargaRepository tipoCargaRepository;

    @Mock
    private IAuditoriaService auditoriaService;

    @InjectMocks
    private CatalogoTipoCargaServiceImpl tipoCargaService;

    private CatalogoTipoCarga tipoFcl;

    @BeforeEach
    void setUp() {
        tipoCargaService.setAuditoriaService(auditoriaService);

        tipoFcl = CatalogoTipoCarga.builder()
                .idTipoCarga(1)
                .codigo("FCL")
                .nombre("Contenedor Completo")
                .descripcion("Carga exclusiva en contenedor")
                .estado("ACTIVO")
                .build();
    }

    @Test
    @DisplayName("listarTodos retorna todos los tipos de carga mapeados")
    void listarTodos_conRegistros_retornaListaMapeada() {
        when(tipoCargaRepository.findAll()).thenReturn(List.of(tipoFcl));

        List<CatalogoTipoCargaResponseDTO> result = tipoCargaService.listarTodos();

        assertEquals(1, result.size());
        assertEquals("FCL", result.get(0).getCodigo());
        assertEquals("Contenedor Completo", result.get(0).getNombre());
    }

    @Test
    @DisplayName("listarTodos retorna lista vacía cuando no existen registros")
    void listarTodos_sinRegistros_retornaListaVacia() {
        when(tipoCargaRepository.findAll()).thenReturn(Collections.emptyList());

        assertTrue(tipoCargaService.listarTodos().isEmpty());
    }

    @Test
    @DisplayName("listarActivos consulta solo tipos de carga con estado ACTIVO")
    void listarActivos_conActivos_retornaListaActivos() {
        when(tipoCargaRepository.findByEstado("ACTIVO")).thenReturn(List.of(tipoFcl));

        List<CatalogoTipoCargaResponseDTO> result = tipoCargaService.listarActivos();

        assertEquals(1, result.size());
        assertEquals("ACTIVO", result.get(0).getEstado());
        verify(tipoCargaRepository).findByEstado("ACTIVO");
    }

    @Test
    @DisplayName("buscarPorId existente retorna DTO")
    void buscarPorId_existente_retornaDto() {
        when(tipoCargaRepository.findById(1)).thenReturn(Optional.of(tipoFcl));

        CatalogoTipoCargaResponseDTO resp = tipoCargaService.buscarPorId(1);

        assertEquals(1, resp.getIdTipoCarga());
        assertEquals("FCL", resp.getCodigo());
    }

    @Test
    @DisplayName("buscarPorId inexistente lanza ResourceNotFoundException")
    void buscarPorId_inexistente_lanzaResourceNotFoundException() {
        when(tipoCargaRepository.findById(99)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> tipoCargaService.buscarPorId(99));
    }

    @Test
    @DisplayName("crear con datos válidos normaliza campos, guarda y audita")
    void crear_datosValidos_normalizaYGuarda() {
        CatalogoTipoCargaDTO req = CatalogoTipoCargaDTO.builder()
                .codigo("  lcl ")
                .nombre("  Carga Consolidada ")
                .descripcion("  Carga compartida en contenedor ")
                .estado(" activo ")
                .build();

        when(tipoCargaRepository.existsByCodigo("  lcl ")).thenReturn(false);
        when(tipoCargaRepository.save(any(CatalogoTipoCarga.class))).thenAnswer(inv -> {
            CatalogoTipoCarga tc = inv.getArgument(0);
            tc.setIdTipoCarga(15);
            return tc;
        });

        CatalogoTipoCargaResponseDTO resp = tipoCargaService.crear(req);

        assertEquals(15, resp.getIdTipoCarga());
        assertEquals("LCL", resp.getCodigo());
        assertEquals("Carga Consolidada", resp.getNombre());
        assertEquals("Carga compartida en contenedor", resp.getDescripcion());
        assertEquals("ACTIVO", resp.getEstado());
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("CREAR_TIPO_CARGA"),
                eq("CATALOGO_TIPO_CARGA"), eq("15"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("crear con descripción y estado nulos aplica defaults y tolera auditoría nula")
    void crear_camposOpcionalesNulosYSinAuditoria_aplicaDefaults() {
        tipoCargaService.setAuditoriaService(null);
        CatalogoTipoCargaDTO req = CatalogoTipoCargaDTO.builder()
                .codigo("GRANEL")
                .nombre("Carga a Granel")
                .descripcion(null)
                .estado(null)
                .build();

        when(tipoCargaRepository.existsByCodigo("GRANEL")).thenReturn(false);
        when(tipoCargaRepository.save(any(CatalogoTipoCarga.class))).thenAnswer(inv -> {
            CatalogoTipoCarga tc = inv.getArgument(0);
            tc.setIdTipoCarga(16);
            return tc;
        });

        CatalogoTipoCargaResponseDTO resp = tipoCargaService.crear(req);

        assertNull(resp.getDescripcion());
        assertEquals("ACTIVO", resp.getEstado());
    }

    @Test
    @DisplayName("crear con código duplicado lanza BadRequestException")
    void crear_codigoDuplicado_lanzaBadRequestException() {
        CatalogoTipoCargaDTO req = CatalogoTipoCargaDTO.builder()
                .codigo("FCL")
                .nombre("Duplicado")
                .build();

        when(tipoCargaRepository.existsByCodigo("FCL")).thenReturn(true);

        assertThrows(BadRequestException.class, () -> tipoCargaService.crear(req));
        verify(tipoCargaRepository, never()).save(any());
    }

    @Test
    @DisplayName("actualizar completo normaliza textos, guarda y audita")
    void actualizar_datosCompletos_actualizaTipoCarga() {
        CatalogoTipoCargaDTO req = CatalogoTipoCargaDTO.builder()
                .nombre(" Contenedor FCL 40HC ")
                .descripcion(" Contenedor High Cube ")
                .estado(" inactivo ")
                .build();

        when(tipoCargaRepository.findById(1)).thenReturn(Optional.of(tipoFcl));
        when(tipoCargaRepository.save(any(CatalogoTipoCarga.class))).thenAnswer(inv -> inv.getArgument(0));

        CatalogoTipoCargaResponseDTO resp = tipoCargaService.actualizar(1, req);

        assertEquals("Contenedor FCL 40HC", resp.getNombre());
        assertEquals("Contenedor High Cube", resp.getDescripcion());
        assertEquals("INACTIVO", resp.getEstado());
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("ACTUALIZAR_TIPO_CARGA"),
                eq("CATALOGO_TIPO_CARGA"), eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("actualizar parcial con campos nulos conserva valores previos")
    void actualizar_camposNulos_conservaValoresPrevios() {
        CatalogoTipoCargaDTO req = CatalogoTipoCargaDTO.builder()
                .nombre(null)
                .descripcion("Nueva descripción")
                .estado(null)
                .build();

        when(tipoCargaRepository.findById(1)).thenReturn(Optional.of(tipoFcl));
        when(tipoCargaRepository.save(any(CatalogoTipoCarga.class))).thenAnswer(inv -> inv.getArgument(0));

        CatalogoTipoCargaResponseDTO resp = tipoCargaService.actualizar(1, req);

        assertEquals("Contenedor Completo", resp.getNombre());
        assertEquals("Nueva descripción", resp.getDescripcion());
        assertEquals("ACTIVO", resp.getEstado());
    }

    @Test
    @DisplayName("actualizar inexistente lanza ResourceNotFoundException")
    void actualizar_inexistente_lanzaResourceNotFoundException() {
        when(tipoCargaRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> tipoCargaService.actualizar(404, new CatalogoTipoCargaDTO()));
    }

    @Test
    @DisplayName("eliminarPorEstado marca estado INACTIVO y audita")
    void eliminarPorEstado_existente_marcaInactivo() {
        when(tipoCargaRepository.findById(1)).thenReturn(Optional.of(tipoFcl));
        when(tipoCargaRepository.save(any(CatalogoTipoCarga.class))).thenAnswer(inv -> inv.getArgument(0));

        tipoCargaService.eliminarPorEstado(1);

        assertEquals("INACTIVO", tipoFcl.getEstado());
        verify(tipoCargaRepository).save(tipoFcl);
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("DESACTIVAR_TIPO_CARGA"),
                eq("CATALOGO_TIPO_CARGA"), eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("eliminarPorEstado inexistente lanza ResourceNotFoundException")
    void eliminarPorEstado_inexistente_lanzaResourceNotFoundException() {
        when(tipoCargaRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> tipoCargaService.eliminarPorEstado(404));
    }

    @Test
    @DisplayName("reactivar marca estado ACTIVO y audita")
    void reactivar_existente_marcaActivo() {
        tipoFcl.setEstado("INACTIVO");
        when(tipoCargaRepository.findById(1)).thenReturn(Optional.of(tipoFcl));
        when(tipoCargaRepository.save(any(CatalogoTipoCarga.class))).thenAnswer(inv -> inv.getArgument(0));

        tipoCargaService.reactivar(1);

        assertEquals("ACTIVO", tipoFcl.getEstado());
        verify(tipoCargaRepository).save(tipoFcl);
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("REACTIVAR_TIPO_CARGA"),
                eq("CATALOGO_TIPO_CARGA"), eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("reactivar inexistente lanza ResourceNotFoundException")
    void reactivar_inexistente_lanzaResourceNotFoundException() {
        when(tipoCargaRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> tipoCargaService.reactivar(404));
    }
}
