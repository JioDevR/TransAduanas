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
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import pe.sga.dto.request.LiquidacionFinancieraRequestDTO;
import pe.sga.dto.request.LiquidacionPagoDTO;
import pe.sga.dto.response.ApiResponseDTO;
import pe.sga.dto.response.ComprobanteFacturaResponseDTO;
import pe.sga.dto.response.FinanzasMetricasResponseDTO;
import pe.sga.dto.response.LiquidacionEstimadoResponseDTO;
import pe.sga.dto.response.LiquidacionFinancieraResponseDTO;
import pe.sga.entity.Usuario;
import pe.sga.service.IComprobanteFacturaService;
import pe.sga.service.ILiquidacionFinancieraService;
import pe.sga.service.IReporteJasperService;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de Finanzas (Liquidaciones y Comprobantes/Facturas)")
class FinanzasControllerTest {

    @Mock
    private ILiquidacionFinancieraService liquidacionService;

    @Mock
    private IComprobanteFacturaService facturaService;

    @Mock
    private IReporteJasperService reporteJasperService;

    private LiquidacionFinancieraController liquidacionController;
    private ComprobanteFacturaController facturaController;

    @BeforeEach
    void setUp() {
        liquidacionController = new LiquidacionFinancieraController(liquidacionService);
        facturaController = new ComprobanteFacturaController(facturaService, reporteJasperService);
    }

    @Nested
    @DisplayName("LiquidacionFinancieraController")
    class LiquidacionEndpoints {

        @Test
        @DisplayName("listar debe filtrar por estado recortado cuando estado no está vacío")
        void listarPorEstado() {
            List<LiquidacionFinancieraResponseDTO> expected = List.of(new LiquidacionFinancieraResponseDTO());
            when(liquidacionService.listarPorEstado("PENDIENTE")).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<LiquidacionFinancieraResponseDTO>>> response =
                    liquidacionController.listar(false, "  PENDIENTE  ");

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(expected, response.getBody().getData());
            verify(liquidacionService).listarPorEstado("PENDIENTE");
        }

        @Test
        @DisplayName("listar debe delegar a listarTodas(soloPendientes) cuando estado es null o blanco")
        void listarTodas() {
            List<LiquidacionFinancieraResponseDTO> expected = List.of(new LiquidacionFinancieraResponseDTO());
            when(liquidacionService.listarTodas(true)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<LiquidacionFinancieraResponseDTO>>> response =
                    liquidacionController.listar(true, " ");

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(expected, response.getBody().getData());
            verify(liquidacionService).listarTodas(true);
        }

        @Test
        @DisplayName("obtenerMetricas y calcularEstimado deben retornar 200 OK")
        void metricasYEstimado() {
            FinanzasMetricasResponseDTO metricas = new FinanzasMetricasResponseDTO();
            LiquidacionEstimadoResponseDTO estimado = new LiquidacionEstimadoResponseDTO();
            when(liquidacionService.obtenerMetricas()).thenReturn(metricas);
            when(liquidacionService.calcularEstimado(14)).thenReturn(estimado);

            assertSame(metricas, liquidacionController.obtenerMetricas().getBody().getData());
            assertSame(estimado, liquidacionController.calcularEstimado(14).getBody().getData());
        }

        @Test
        @DisplayName("buscarPorId, buscarPorCodigo y buscarPorExpediente deben retornar 200 OK")
        void busquedas() {
            LiquidacionFinancieraResponseDTO dto = new LiquidacionFinancieraResponseDTO();
            when(liquidacionService.buscarPorId(1)).thenReturn(dto);
            when(liquidacionService.buscarPorCodigo("LIQ-2026-01")).thenReturn(dto);
            when(liquidacionService.buscarPorExpediente(9)).thenReturn(dto);

            assertSame(dto, liquidacionController.buscarPorId(1).getBody().getData());
            assertSame(dto, liquidacionController.buscarPorCodigo("LIQ-2026-01").getBody().getData());
            assertSame(dto, liquidacionController.buscarPorExpediente(9).getBody().getData());
        }

        @Test
        @DisplayName("emitir debe crear liquidación con idUsuario y retornar 201 CREATED")
        void emitirConUsuario() {
            Usuario usuario = Usuario.builder().idUsuario(50).build();
            LiquidacionFinancieraRequestDTO req = new LiquidacionFinancieraRequestDTO();
            LiquidacionFinancieraResponseDTO creada = new LiquidacionFinancieraResponseDTO();
            when(liquidacionService.emitir(req, 50)).thenReturn(creada);

            ResponseEntity<ApiResponseDTO<LiquidacionFinancieraResponseDTO>> response =
                    liquidacionController.emitir(req, usuario);

            assertEquals(HttpStatus.CREATED, response.getStatusCode());
            assertEquals("Liquidación financiera emitida exitosamente", response.getBody().getMessage());
            assertSame(creada, response.getBody().getData());
            verify(liquidacionService).emitir(req, 50);
        }

        @Test
        @DisplayName("emitir debe pasar null cuando usuarioAutenticado es null")
        void emitirSinUsuario() {
            LiquidacionFinancieraRequestDTO req = new LiquidacionFinancieraRequestDTO();
            LiquidacionFinancieraResponseDTO creada = new LiquidacionFinancieraResponseDTO();
            when(liquidacionService.emitir(req, null)).thenReturn(creada);

            ResponseEntity<ApiResponseDTO<LiquidacionFinancieraResponseDTO>> response =
                    liquidacionController.emitir(req, null);

            assertEquals(HttpStatus.CREATED, response.getStatusCode());
            assertSame(creada, response.getBody().getData());
            verify(liquidacionService).emitir(req, null);
        }

        @Test
        @DisplayName("actualizar, registrarPago y eliminar deben retornar 200 OK")
        void actualizarPagoYEliminar() {
            LiquidacionFinancieraRequestDTO req = new LiquidacionFinancieraRequestDTO();
            LiquidacionPagoDTO pagoDto = new LiquidacionPagoDTO();
            LiquidacionFinancieraResponseDTO dto = new LiquidacionFinancieraResponseDTO();

            when(liquidacionService.actualizar(6, req)).thenReturn(dto);
            when(liquidacionService.registrarPago(6, pagoDto)).thenReturn(dto);

            assertSame(dto, liquidacionController.actualizar(6, req).getBody().getData());
            assertSame(dto, liquidacionController.registrarPago(6, pagoDto).getBody().getData());
            ResponseEntity<ApiResponseDTO<Void>> delResp = liquidacionController.eliminar(6);
            assertEquals(HttpStatus.OK, delResp.getStatusCode());
            verify(liquidacionService).anular(6);
        }
    }

    @Nested
    @DisplayName("ComprobanteFacturaController")
    class ComprobanteFacturaEndpoints {

        @Test
        @DisplayName("listar y buscarPorId deben retornar comprobantes con 200 OK")
        void listarYBuscarPorId() {
            List<ComprobanteFacturaResponseDTO> lista = List.of(new ComprobanteFacturaResponseDTO());
            ComprobanteFacturaResponseDTO uno = new ComprobanteFacturaResponseDTO();
            when(facturaService.listarTodas()).thenReturn(lista);
            when(facturaService.buscarPorId(11)).thenReturn(uno);

            assertSame(lista, facturaController.listar().getBody().getData());
            assertSame(uno, facturaController.buscarPorId(11).getBody().getData());
        }

        @Test
        @DisplayName("emitirPorAbono debe retornar 201 CREATED con y sin usuario autenticado")
        void emitirPorAbono() {
            Usuario usuario = Usuario.builder().idUsuario(33).build();
            ComprobanteFacturaResponseDTO emitida = new ComprobanteFacturaResponseDTO();
            when(facturaService.emitirPorAbono(101, 33)).thenReturn(emitida);
            when(facturaService.emitirPorAbono(102, null)).thenReturn(emitida);

            ResponseEntity<ApiResponseDTO<ComprobanteFacturaResponseDTO>> r1 =
                    facturaController.emitirPorAbono(101, usuario);
            ResponseEntity<ApiResponseDTO<ComprobanteFacturaResponseDTO>> r2 =
                    facturaController.emitirPorAbono(102, null);

            assertEquals(HttpStatus.CREATED, r1.getStatusCode());
            assertEquals(HttpStatus.CREATED, r2.getStatusCode());
            assertEquals("Comprobante emitido exitosamente para el abono", r1.getBody().getMessage());
            verify(facturaService).emitirPorAbono(101, 33);
            verify(facturaService).emitirPorAbono(102, null);
        }

        @Test
        @DisplayName("emitirPorLiquidacion debe retornar 201 CREATED con y sin usuario autenticado")
        void emitirPorLiquidacion() {
            Usuario usuario = Usuario.builder().idUsuario(34).build();
            ComprobanteFacturaResponseDTO emitida = new ComprobanteFacturaResponseDTO();
            when(facturaService.emitirPorLiquidacion(201, 34)).thenReturn(emitida);
            when(facturaService.emitirPorLiquidacion(202, null)).thenReturn(emitida);

            ResponseEntity<ApiResponseDTO<ComprobanteFacturaResponseDTO>> r1 =
                    facturaController.emitirPorLiquidacion(201, usuario);
            ResponseEntity<ApiResponseDTO<ComprobanteFacturaResponseDTO>> r2 =
                    facturaController.emitirPorLiquidacion(202, null);

            assertEquals(HttpStatus.CREATED, r1.getStatusCode());
            assertEquals(HttpStatus.CREATED, r2.getStatusCode());
            assertEquals("Comprobante emitido exitosamente para la liquidación", r1.getBody().getMessage());
            verify(facturaService).emitirPorLiquidacion(201, 34);
            verify(facturaService).emitirPorLiquidacion(202, null);
        }

        @Test
        @DisplayName("anular debe retornar 200 OK pasando idUsuario o null")
        void anularComprobante() {
            Usuario usuario = Usuario.builder().idUsuario(19).build();
            ComprobanteFacturaResponseDTO anulada = new ComprobanteFacturaResponseDTO();
            when(facturaService.anular(7, 19)).thenReturn(anulada);
            when(facturaService.anular(8, null)).thenReturn(anulada);

            assertSame(anulada, facturaController.anular(7, usuario).getBody().getData());
            assertSame(anulada, facturaController.anular(8, null).getBody().getData());
        }

        @Test
        @DisplayName("descargarPdf con download=false debe retornar PDF inline con número sanitizado y CacheControl no-store")
        void descargarPdfInline() throws IOException {
            ComprobanteFacturaResponseDTO factura = ComprobanteFacturaResponseDTO.builder()
                    .idComprobante(5)
                    .numeroCompleto("F001/000123")
                    .build();
            byte[] bytes = "%PDF-factura".getBytes();
            when(facturaService.buscarPorId(5)).thenReturn(factura);
            when(reporteJasperService.exportarComprobanteFacturaPdf(factura))
                    .thenReturn(new ByteArrayInputStream(bytes));

            ResponseEntity<InputStreamResource> response = facturaController.descargarPdf(5, false);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals(MediaType.APPLICATION_PDF, response.getHeaders().getContentType());
            ContentDisposition cd = response.getHeaders().getContentDisposition();
            assertTrue(cd.isInline());
            assertEquals("F001-000123.pdf", cd.getFilename());
            assertTrue(response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL).contains("no-store"));
            assertArrayEquals(bytes, response.getBody().getInputStream().readAllBytes());
        }

        @Test
        @DisplayName("descargarPdf con download=true y numeroCompleto null debe usar attachment y nombre fallback")
        void descargarPdfAttachmentFallback() {
            ComprobanteFacturaResponseDTO factura = ComprobanteFacturaResponseDTO.builder()
                    .idComprobante(99)
                    .numeroCompleto(null)
                    .build();
            when(facturaService.buscarPorId(99)).thenReturn(factura);
            when(reporteJasperService.exportarComprobanteFacturaPdf(factura))
                    .thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));

            ResponseEntity<InputStreamResource> response = facturaController.descargarPdf(99, true);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            ContentDisposition cd = response.getHeaders().getContentDisposition();
            assertTrue(cd.isAttachment());
            assertEquals("comprobante-99.pdf", cd.getFilename());
        }
    }
}
