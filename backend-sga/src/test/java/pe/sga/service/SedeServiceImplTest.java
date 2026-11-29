package pe.sga.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.sga.dto.request.SedeCreateDTO;
import pe.sga.dto.request.SedeUpdateDTO;
import pe.sga.dto.response.SedeResponseDTO;
import pe.sga.entity.Sede;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.SedeRepository;
import pe.sga.service.impl.SedeServiceImpl;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de SedeServiceImpl")
class SedeServiceImplTest {

    @Mock
    private SedeRepository sedeRepository;

    @Mock
    private IAuditoriaService auditoriaService;

    @InjectMocks
    private SedeServiceImpl sedeService;

    private Sede sedeCallao;

    @BeforeEach
    void setUp() {
        sedeService.setAuditoriaService(auditoriaService);

        sedeCallao = Sede.builder()
                .idSede(1)
                .codigoSede("SEDE-CAL")
                .nombre("Sede Central Callao")
                .tipo("SEDE_CENTRAL")
                .direccion("Av. Sáenz Peña 100")
                .distrito("Callao")
                .telefono("01-4290000")
                .estado("OPERATIVO")
                .build();
    }

    @Test
    @DisplayName("listarTodas retorna todas las sedes mapeadas")
    void listarTodas_conRegistros_retornaListaMapeada() {
        when(sedeRepository.findAll()).thenReturn(List.of(sedeCallao));

        List<SedeResponseDTO> result = sedeService.listarTodas();

        assertEquals(1, result.size());
        assertEquals("SEDE-CAL", result.get(0).getCodigoSede());
        assertEquals("OPERATIVO", result.get(0).getEstado());
    }

    @Test
    @DisplayName("listarTodas retorna lista vacía cuando no hay sedes")
    void listarTodas_sinRegistros_retornaListaVacia() {
        when(sedeRepository.findAll()).thenReturn(Collections.emptyList());

        assertTrue(sedeService.listarTodas().isEmpty());
    }

    @Test
    @DisplayName("listarOperativas consulta solo sedes con estado OPERATIVO")
    void listarOperativas_conOperativas_retornaListaOperativas() {
        when(sedeRepository.findByEstado("OPERATIVO")).thenReturn(List.of(sedeCallao));

        List<SedeResponseDTO> result = sedeService.listarOperativas();

        assertEquals(1, result.size());
        assertEquals("OPERATIVO", result.get(0).getEstado());
        verify(sedeRepository).findByEstado("OPERATIVO");
    }

    @Test
    @DisplayName("buscarPorId existente retorna SedeResponseDTO")
    void buscarPorId_existente_retornaDto() {
        when(sedeRepository.findById(1)).thenReturn(Optional.of(sedeCallao));

        SedeResponseDTO resp = sedeService.buscarPorId(1);

        assertEquals(1, resp.getIdSede());
        assertEquals("Sede Central Callao", resp.getNombre());
    }

    @Test
    @DisplayName("buscarPorId inexistente lanza ResourceNotFoundException")
    void buscarPorId_inexistente_lanzaResourceNotFoundException() {
        when(sedeRepository.findById(99)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> sedeService.buscarPorId(99));
    }

    @Test
    @DisplayName("crear con datos completos guarda sede y registra auditoría")
    void crear_datosCompletos_retornaSedeCreada() {
        SedeCreateDTO req = SedeCreateDTO.builder()
                .codigoSede("ALM-LUR")
                .nombre("Almacén Lurín")
                .tipo("ALMACEN")
                .direccion("Km 40 Panamericana Sur")
                .distrito("Lurín")
                .telefono("01-5551234")
                .estado("OPERATIVO")
                .build();

        when(sedeRepository.existsByCodigoSede("ALM-LUR")).thenReturn(false);
        when(sedeRepository.save(any(Sede.class))).thenAnswer(inv -> {
            Sede s = inv.getArgument(0);
            s.setIdSede(5);
            return s;
        });

        SedeResponseDTO resp = sedeService.crear(req);

        assertEquals(5, resp.getIdSede());
        assertEquals("ALM-LUR", resp.getCodigoSede());
        assertEquals("ALMACEN", resp.getTipo());
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("CREAR_SEDE"),
                eq("SEDE"), eq("5"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("crear con tipo y estado nulos asigna defaults y tolera auditoría nula")
    void crear_camposPorDefectoSinAuditoria_aplicaDefaults() {
        sedeService.setAuditoriaService(null);
        SedeCreateDTO req = SedeCreateDTO.builder()
                .codigoSede("OF-SUR")
                .nombre("Oficina Sur")
                .tipo(null)
                .direccion("Av. Benavides 400")
                .distrito("Miraflores")
                .estado(null)
                .build();

        when(sedeRepository.existsByCodigoSede("OF-SUR")).thenReturn(false);
        when(sedeRepository.save(any(Sede.class))).thenAnswer(inv -> {
            Sede s = inv.getArgument(0);
            s.setIdSede(6);
            return s;
        });

        SedeResponseDTO resp = sedeService.crear(req);

        assertEquals("SEDE_CENTRAL", resp.getTipo());
        assertEquals("OPERATIVO", resp.getEstado());
    }

    @Test
    @DisplayName("crear con código de sede duplicado lanza BadRequestException")
    void crear_codigoDuplicado_lanzaBadRequestException() {
        SedeCreateDTO req = SedeCreateDTO.builder()
                .codigoSede("SEDE-CAL")
                .nombre("Duplicada")
                .direccion("Dir")
                .distrito("Callao")
                .build();

        when(sedeRepository.existsByCodigoSede("SEDE-CAL")).thenReturn(true);

        assertThrows(BadRequestException.class, () -> sedeService.crear(req));
        verify(sedeRepository, never()).save(any());
    }

    @Test
    @DisplayName("actualizar completo modifica todos los campos y audita")
    void actualizar_datosCompletos_actualizaSede() {
        SedeUpdateDTO req = SedeUpdateDTO.builder()
                .nombre("Sede Callao Renovada")
                .tipo("OFICINA_ADUANERA")
                .direccion("Av. Argentina 200")
                .distrito("Bellavista")
                .telefono("01-4299999")
                .estado("MANTENIMIENTO")
                .build();

        when(sedeRepository.findById(1)).thenReturn(Optional.of(sedeCallao));
        when(sedeRepository.save(any(Sede.class))).thenAnswer(inv -> inv.getArgument(0));

        SedeResponseDTO resp = sedeService.actualizar(1, req);

        assertEquals("Sede Callao Renovada", resp.getNombre());
        assertEquals("OFICINA_ADUANERA", resp.getTipo());
        assertEquals("Bellavista", resp.getDistrito());
        assertEquals("MANTENIMIENTO", resp.getEstado());
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("ACTUALIZAR_SEDE"),
                eq("SEDE"), eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("actualizar parcial con campos nulos conserva valores previos")
    void actualizar_camposNulos_conservaValoresPrevios() {
        SedeUpdateDTO req = SedeUpdateDTO.builder()
                .telefono("01-7008000")
                .build();

        when(sedeRepository.findById(1)).thenReturn(Optional.of(sedeCallao));
        when(sedeRepository.save(any(Sede.class))).thenAnswer(inv -> inv.getArgument(0));

        SedeResponseDTO resp = sedeService.actualizar(1, req);

        assertEquals("Sede Central Callao", resp.getNombre());
        assertEquals("01-7008000", resp.getTelefono());
        assertEquals("OPERATIVO", resp.getEstado());
    }

    @Test
    @DisplayName("actualizar sede inexistente lanza ResourceNotFoundException")
    void actualizar_inexistente_lanzaResourceNotFoundException() {
        when(sedeRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> sedeService.actualizar(404, new SedeUpdateDTO()));
    }

    @Test
    @DisplayName("eliminarPorEstado marca estado INACTIVO y audita")
    void eliminarPorEstado_existente_desactivaSede() {
        when(sedeRepository.findById(1)).thenReturn(Optional.of(sedeCallao));
        when(sedeRepository.save(any(Sede.class))).thenAnswer(inv -> inv.getArgument(0));

        sedeService.eliminarPorEstado(1);

        assertEquals("INACTIVO", sedeCallao.getEstado());
        verify(sedeRepository).save(sedeCallao);
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("DESACTIVAR_SEDE"),
                eq("SEDE"), eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("eliminarPorEstado inexistente lanza ResourceNotFoundException")
    void eliminarPorEstado_inexistente_lanzaResourceNotFoundException() {
        when(sedeRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> sedeService.eliminarPorEstado(404));
    }

    @Test
    @DisplayName("reactivar marca estado OPERATIVO y audita")
    void reactivar_existente_activaSede() {
        sedeCallao.setEstado("INACTIVO");
        when(sedeRepository.findById(1)).thenReturn(Optional.of(sedeCallao));
        when(sedeRepository.save(any(Sede.class))).thenAnswer(inv -> inv.getArgument(0));

        sedeService.reactivar(1);

        assertEquals("OPERATIVO", sedeCallao.getEstado());
        verify(sedeRepository).save(sedeCallao);
        verify(auditoriaService).registrar(eq("MAESTROS"), eq("REACTIVAR_SEDE"),
                eq("SEDE"), eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("reactivar inexistente lanza ResourceNotFoundException")
    void reactivar_inexistente_lanzaResourceNotFoundException() {
        when(sedeRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> sedeService.reactivar(404));
    }
}
