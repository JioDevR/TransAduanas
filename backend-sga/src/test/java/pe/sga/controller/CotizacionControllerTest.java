package pe.sga.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import pe.sga.dto.request.CotizacionAsignarDTO;
import pe.sga.dto.request.CotizacionEstadoDTO;
import pe.sga.dto.request.CotizacionPagoRegistrarDTO;
import pe.sga.dto.request.CotizacionPagoValidarDTO;
import pe.sga.dto.request.CotizacionRequestDTO;
import pe.sga.dto.request.CotizacionRevisionDTO;
import pe.sga.dto.response.ApiResponseDTO;
import pe.sga.dto.response.CotizacionPagoResponseDTO;
import pe.sga.dto.response.CotizacionResponseDTO;
import pe.sga.entity.Usuario;
import pe.sga.entity.enums.EstadoCotizacion;
import pe.sga.entity.enums.EstadoPagoCotizacion;
import pe.sga.service.ICotizacionPagoService;
import pe.sga.service.ICotizacionService;
import pe.sga.service.IReporteJasperService;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de Cotizaciones y Pagos de Cotización")
class CotizacionControllerTest {

    @Mock
    private ICotizacionService cotizacionService;

    @Mock
    private IReporteJasperService reporteJasperService;

    @Mock
    private ICotizacionPagoService cotizacionPagoService;

    private CotizacionController cotizacionController;
    private CotizacionPagoController cotizacionPagoController;

    @BeforeEach
    void setUp() {
        cotizacionController = new CotizacionController(cotizacionService, reporteJasperService);
        cotizacionPagoController = new CotizacionPagoController(cotizacionPagoService);
    }

    @Nested
    @DisplayName("CotizacionController")
    class CotizacionEndpoints {

        @Test
        @DisplayName("listar debe delegar los filtros al servicio y retornar 200 OK")
        void listarDebeRetornarLista() {
            Usuario usuario = Usuario.builder().idUsuario(3).build();
            List<CotizacionResponseDTO> expected = List.of(new CotizacionResponseDTO());
            when(cotizacionService.listar(true, EstadoCotizacion.PENDIENTE, 10, 3, usuario))
                    .thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<CotizacionResponseDTO>>> response =
                    cotizacionController.listar(true, EstadoCotizacion.PENDIENTE, 10, 3, usuario);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Lista de cotizaciones recuperada exitosamente", response.getBody().getMessage());
            assertSame(expected, response.getBody().getData());
            verify(cotizacionService).listar(true, EstadoCotizacion.PENDIENTE, 10, 3, usuario);
        }

        @Test
        @DisplayName("listarSinAsignar debe retornar solicitudes sin asesor asignado")
        void listarSinAsignarDebeRetornarOk() {
            List<CotizacionResponseDTO> expected = List.of(new CotizacionResponseDTO());
            when(cotizacionService.listarSinAsignar()).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<CotizacionResponseDTO>>> response =
                    cotizacionController.listarSinAsignar();

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Solicitudes sin asignar recuperadas exitosamente", response.getBody().getMessage());
            assertSame(expected, response.getBody().getData());
            verify(cotizacionService).listarSinAsignar();
        }

        @Test
        @DisplayName("exportarReporteComercialPdf debe retornar PDF inline con bytes válidos")
        void exportarReporteComercialPdfDebeRetornarPdf() throws IOException {
            Usuario usuario = Usuario.builder().idUsuario(4).build();
            LocalDate desde = LocalDate.of(2026, 1, 1);
            LocalDate hasta = LocalDate.of(2026, 1, 31);
            byte[] pdfBytes = "%PDF-1.4".getBytes();
            when(reporteJasperService.exportarReporteComercialPdf(desde, hasta, 4, "IMPORTACION", usuario))
                    .thenReturn(new ByteArrayInputStream(pdfBytes));

            ResponseEntity<InputStreamResource> response =
                    cotizacionController.exportarReporteComercialPdf(desde, hasta, 4, "IMPORTACION", usuario);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals(MediaType.APPLICATION_PDF, response.getHeaders().getContentType());
            assertEquals("inline; filename=reporte-gestion-comercial.pdf",
                    response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
            assertNotNull(response.getBody());
            assertArrayEquals(pdfBytes, response.getBody().getInputStream().readAllBytes());
            verify(reporteJasperService).exportarReporteComercialPdf(desde, hasta, 4, "IMPORTACION", usuario);
        }

        @Test
        @DisplayName("buscarPorId debe retornar cotización con 200 OK")
        void buscarPorIdDebeRetornarOk() {
            Usuario usuario = Usuario.builder().idUsuario(1).build();
            CotizacionResponseDTO expected = new CotizacionResponseDTO();
            when(cotizacionService.buscarPorId(25, usuario)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<CotizacionResponseDTO>> response =
                    cotizacionController.buscarPorId(25, usuario);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(expected, response.getBody().getData());
            verify(cotizacionService).buscarPorId(25, usuario);
        }

        @Test
        @DisplayName("buscarPorCodigo debe retornar cotización con 200 OK")
        void buscarPorCodigoDebeRetornarOk() {
            Usuario usuario = Usuario.builder().idUsuario(1).build();
            CotizacionResponseDTO expected = new CotizacionResponseDTO();
            when(cotizacionService.buscarPorCodigo("COT-2026-0001", usuario)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<CotizacionResponseDTO>> response =
                    cotizacionController.buscarPorCodigo("COT-2026-0001", usuario);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(expected, response.getBody().getData());
            verify(cotizacionService).buscarPorCodigo("COT-2026-0001", usuario);
        }

        @Test
        @DisplayName("crear debe registrar cotización y retornar 201 CREATED")
        void crearDebeRetornarCreated() {
            Usuario usuario = Usuario.builder().idUsuario(2).build();
            CotizacionRequestDTO dto = new CotizacionRequestDTO();
            CotizacionResponseDTO created = new CotizacionResponseDTO();
            when(cotizacionService.crear(dto, usuario)).thenReturn(created);

            ResponseEntity<ApiResponseDTO<CotizacionResponseDTO>> response =
                    cotizacionController.crear(dto, usuario);

            assertEquals(HttpStatus.CREATED, response.getStatusCode());
            assertEquals("Cotización registrada exitosamente", response.getBody().getMessage());
            assertSame(created, response.getBody().getData());
            verify(cotizacionService).crear(dto, usuario);
        }

        @Test
        @DisplayName("actualizar debe modificar cotización y retornar 200 OK")
        void actualizarDebeRetornarOk() {
            Usuario usuario = Usuario.builder().idUsuario(2).build();
            CotizacionRequestDTO dto = new CotizacionRequestDTO();
            CotizacionResponseDTO updated = new CotizacionResponseDTO();
            when(cotizacionService.actualizar(8, dto, usuario)).thenReturn(updated);

            ResponseEntity<ApiResponseDTO<CotizacionResponseDTO>> response =
                    cotizacionController.actualizar(8, dto, usuario);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Cotización actualizada exitosamente", response.getBody().getMessage());
            assertSame(updated, response.getBody().getData());
            verify(cotizacionService).actualizar(8, dto, usuario);
        }

        @Test
        @DisplayName("asignar debe extraer idUsuarioComercial cuando dto está presente")
        void asignarConDtoDebePasarIdAsesor() {
            Usuario usuario = Usuario.builder().idUsuario(1).build();
            CotizacionAsignarDTO dto = CotizacionAsignarDTO.builder().idUsuarioComercial(9).build();
            CotizacionResponseDTO asignada = new CotizacionResponseDTO();
            when(cotizacionService.asignarAsesor(5, 9, usuario)).thenReturn(asignada);

            ResponseEntity<ApiResponseDTO<CotizacionResponseDTO>> response =
                    cotizacionController.asignar(5, dto, usuario);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Cotización asignada exitosamente al asesor comercial", response.getBody().getMessage());
            assertSame(asignada, response.getBody().getData());
            verify(cotizacionService).asignarAsesor(5, 9, usuario);
        }

        @Test
        @DisplayName("asignar debe pasar null como idUsuarioComercial cuando dto es null")
        void asignarConDtoNullDebePasarNull() {
            Usuario usuario = Usuario.builder().idUsuario(1).build();
            CotizacionResponseDTO asignada = new CotizacionResponseDTO();
            when(cotizacionService.asignarAsesor(5, null, usuario)).thenReturn(asignada);

            ResponseEntity<ApiResponseDTO<CotizacionResponseDTO>> response =
                    cotizacionController.asignar(5, null, usuario);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(asignada, response.getBody().getData());
            verify(cotizacionService).asignarAsesor(5, null, usuario);
        }

        @Test
        @DisplayName("revisarTecnicamente debe registrar revisión técnica y retornar 200 OK")
        void revisarTecnicamenteDebeRetornarOk() {
            CotizacionRevisionDTO dto = new CotizacionRevisionDTO();
            CotizacionResponseDTO revisada = new CotizacionResponseDTO();
            when(cotizacionService.revisarTecnicamente(11, dto)).thenReturn(revisada);

            ResponseEntity<ApiResponseDTO<CotizacionResponseDTO>> response =
                    cotizacionController.revisarTecnicamente(11, dto);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Revisión técnica de cotización registrada", response.getBody().getMessage());
            assertSame(revisada, response.getBody().getData());
            verify(cotizacionService).revisarTecnicamente(11, dto);
        }

        @Test
        @DisplayName("enviarAGestionAduanera debe enviar la cotización y retornar 200 OK")
        void enviarAGestionAduaneraDebeRetornarOk() {
            Usuario usuario = Usuario.builder().idUsuario(6).build();
            CotizacionResponseDTO enviada = new CotizacionResponseDTO();
            when(cotizacionService.enviarAGestionAduanera(14, usuario)).thenReturn(enviada);

            ResponseEntity<ApiResponseDTO<CotizacionResponseDTO>> response =
                    cotizacionController.enviarAGestionAduanera(14, usuario);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Cotización enviada a Gestión Aduanera para evaluación técnica", response.getBody().getMessage());
            assertSame(enviada, response.getBody().getData());
            verify(cotizacionService).enviarAGestionAduanera(14, usuario);
        }

        @Test
        @DisplayName("cambiarEstado debe actualizar estado con motivo de observación")
        void cambiarEstadoDebeRetornarOk() {
            CotizacionEstadoDTO dto = CotizacionEstadoDTO.builder()
                    .estado(EstadoCotizacion.OBSERVADA)
                    .motivoObservacion("Falta partida arancelaria")
                    .build();
            CotizacionResponseDTO actualizada = new CotizacionResponseDTO();
            when(cotizacionService.cambiarEstado(15, EstadoCotizacion.OBSERVADA, "Falta partida arancelaria"))
                    .thenReturn(actualizada);

            ResponseEntity<ApiResponseDTO<CotizacionResponseDTO>> response =
                    cotizacionController.cambiarEstado(15, dto);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Estado de cotización actualizado a OBSERVADA", response.getBody().getMessage());
            assertSame(actualizada, response.getBody().getData());
            verify(cotizacionService).cambiarEstado(15, EstadoCotizacion.OBSERVADA, "Falta partida arancelaria");
        }

        @Test
        @DisplayName("eliminar debe anular la cotización y retornar 200 OK")
        void eliminarDebeAnularCotizacion() {
            Usuario usuario = Usuario.builder().idUsuario(2).build();

            ResponseEntity<ApiResponseDTO<Void>> response = cotizacionController.eliminar(16, usuario);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Cotización anulada exitosamente (borrado lógico por estado)", response.getBody().getMessage());
            assertNull(response.getBody().getData());
            verify(cotizacionService).anular(16, usuario);
        }
    }

    @Nested
    @DisplayName("CotizacionPagoController")
    class CotizacionPagoEndpoints {

        @Test
        @DisplayName("registrarPago debe asignar idCotizacion del path, extraer idUsuario y retornar 201 CREATED")
        void registrarPagoConUsuarioDebeRetornarCreated() {
            Usuario usuario = Usuario.builder().idUsuario(22).build();
            CotizacionPagoRegistrarDTO dto = new CotizacionPagoRegistrarDTO();
            CotizacionPagoResponseDTO expected = new CotizacionPagoResponseDTO();
            when(cotizacionPagoService.registrarPago(dto, 22)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<CotizacionPagoResponseDTO>> response =
                    cotizacionPagoController.registrarPago(40, dto, usuario);

            assertEquals(HttpStatus.CREATED, response.getStatusCode());
            assertEquals(40, dto.getIdCotizacion());
            assertEquals("Pago o adelanto de cotización registrado y enviado a validación en Finanzas",
                    response.getBody().getMessage());
            assertSame(expected, response.getBody().getData());
            verify(cotizacionPagoService).registrarPago(dto, 22);
        }

        @Test
        @DisplayName("registrarPago debe pasar null como idUsuario cuando usuarioAutenticado es null")
        void registrarPagoSinUsuarioDebePasarNull() {
            CotizacionPagoRegistrarDTO dto = new CotizacionPagoRegistrarDTO();
            CotizacionPagoResponseDTO expected = new CotizacionPagoResponseDTO();
            when(cotizacionPagoService.registrarPago(dto, null)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<CotizacionPagoResponseDTO>> response =
                    cotizacionPagoController.registrarPago(41, dto, null);

            assertEquals(HttpStatus.CREATED, response.getStatusCode());
            assertEquals(41, dto.getIdCotizacion());
            assertSame(expected, response.getBody().getData());
            verify(cotizacionPagoService).registrarPago(dto, null);
        }

        @Test
        @DisplayName("listarPorCotizacion debe retornar historial de pagos")
        void listarPorCotizacionDebeRetornarOk() {
            Usuario usuario = Usuario.builder().idUsuario(5).build();
            List<CotizacionPagoResponseDTO> expected = List.of(new CotizacionPagoResponseDTO());
            when(cotizacionPagoService.listarPorCotizacion(30, usuario)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<CotizacionPagoResponseDTO>>> response =
                    cotizacionPagoController.listarPorCotizacion(30, usuario);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Historial de pagos de la cotización recuperado", response.getBody().getMessage());
            assertSame(expected, response.getBody().getData());
            verify(cotizacionPagoService).listarPorCotizacion(30, usuario);
        }

        @Test
        @DisplayName("listarAnticipos debe filtrar por estado cuando se envía el parámetro")
        void listarAnticiposConEstado() {
            List<CotizacionPagoResponseDTO> expected = List.of(new CotizacionPagoResponseDTO());
            when(cotizacionPagoService.listarPorEstado(EstadoPagoCotizacion.APROBADO)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<CotizacionPagoResponseDTO>>> response =
                    cotizacionPagoController.listarAnticipos(EstadoPagoCotizacion.APROBADO);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(expected, response.getBody().getData());
            verify(cotizacionPagoService).listarPorEstado(EstadoPagoCotizacion.APROBADO);
            verifyNoMoreInteractions(cotizacionPagoService);
        }

        @Test
        @DisplayName("listarAnticipos debe listar todos cuando estado es null")
        void listarAnticiposSinEstado() {
            List<CotizacionPagoResponseDTO> expected = List.of(new CotizacionPagoResponseDTO());
            when(cotizacionPagoService.listarTodos()).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<CotizacionPagoResponseDTO>>> response =
                    cotizacionPagoController.listarAnticipos(null);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(expected, response.getBody().getData());
            verify(cotizacionPagoService).listarTodos();
            verifyNoMoreInteractions(cotizacionPagoService);
        }

        @Test
        @DisplayName("listarAnticiposPendientes debe consultar estado PENDIENTE_REVISION")
        void listarAnticiposPendientesDebeFiltrarPendientes() {
            List<CotizacionPagoResponseDTO> expected = List.of(new CotizacionPagoResponseDTO());
            when(cotizacionPagoService.listarPorEstado(EstadoPagoCotizacion.PENDIENTE_REVISION))
                    .thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<CotizacionPagoResponseDTO>>> response =
                    cotizacionPagoController.listarAnticiposPendientes();

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Bandeja de anticipos pendientes de validación recuperada", response.getBody().getMessage());
            assertSame(expected, response.getBody().getData());
            verify(cotizacionPagoService).listarPorEstado(EstadoPagoCotizacion.PENDIENTE_REVISION);
        }

        @Test
        @DisplayName("buscarPorId debe retornar detalle del pago")
        void buscarPorIdDebeRetornarDetalle() {
            CotizacionPagoResponseDTO expected = new CotizacionPagoResponseDTO();
            when(cotizacionPagoService.buscarPorId(77)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<CotizacionPagoResponseDTO>> response =
                    cotizacionPagoController.buscarPorId(77);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Detalle de pago de cotización recuperado", response.getBody().getMessage());
            assertSame(expected, response.getBody().getData());
            verify(cotizacionPagoService).buscarPorId(77);
        }

        @Test
        @DisplayName("validarPago debe enviar idUsuario de finanzas cuando está autenticado")
        void validarPagoConUsuarioDebeRetornarOk() {
            Usuario usuario = Usuario.builder().idUsuario(88).build();
            CotizacionPagoValidarDTO dto = new CotizacionPagoValidarDTO();
            CotizacionPagoResponseDTO expected = new CotizacionPagoResponseDTO();
            when(cotizacionPagoService.validarPago(12, dto, 88)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<CotizacionPagoResponseDTO>> response =
                    cotizacionPagoController.validarPago(12, dto, usuario);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Validación financiera procesada exitosamente", response.getBody().getMessage());
            assertSame(expected, response.getBody().getData());
            verify(cotizacionPagoService).validarPago(12, dto, 88);
        }

        @Test
        @DisplayName("validarPago debe enviar null cuando usuarioAutenticado es null")
        void validarPagoSinUsuarioDebePasarNull() {
            CotizacionPagoValidarDTO dto = new CotizacionPagoValidarDTO();
            CotizacionPagoResponseDTO expected = new CotizacionPagoResponseDTO();
            when(cotizacionPagoService.validarPago(12, dto, null)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<CotizacionPagoResponseDTO>> response =
                    cotizacionPagoController.validarPago(12, dto, null);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(expected, response.getBody().getData());
            verify(cotizacionPagoService).validarPago(12, dto, null);
        }
    }
}
