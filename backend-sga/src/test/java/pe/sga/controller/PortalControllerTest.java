package pe.sga.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import org.springframework.web.multipart.MultipartFile;
import pe.sga.dto.portal.*;
import pe.sga.dto.request.LoginRequestDTO;
import pe.sga.dto.response.ApiResponseDTO;
import pe.sga.dto.response.ComprobanteFacturaResponseDTO;
import pe.sga.dto.response.DocumentoResponseDTO;
import pe.sga.dto.response.ExpedienteResponseDTO;
import pe.sga.entity.Cliente;
import pe.sga.entity.UsuarioCliente;
import pe.sga.entity.enums.CategoriaDocumento;
import pe.sga.entity.enums.EntidadDocumento;
import pe.sga.exception.BadRequestException;
import pe.sga.service.IComprobanteFacturaService;
import pe.sga.service.IDocumentoService;
import pe.sga.service.IPortalService;
import pe.sga.service.IReporteJasperService;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de PortalController")
class PortalControllerTest {

    @Mock
    private IPortalService portalService;

    @Mock
    private IDocumentoService documentoService;

    @Mock
    private IReporteJasperService reporteJasperService;

    @Mock
    private IComprobanteFacturaService comprobanteFacturaService;

    private PortalController portalController;

    private UsuarioCliente crearUsuarioCliente(Integer idCliente, Integer idUsuarioCliente) {
        return UsuarioCliente.builder()
                .idUsuarioCliente(idUsuarioCliente)
                .cliente(Cliente.builder().idCliente(idCliente).build())
                .build();
    }

    @BeforeEach
    void setUp() {
        portalController = new PortalController(portalService, documentoService, reporteJasperService);
        portalController.setComprobanteFacturaService(comprobanteFacturaService);
    }

    @Test
    @DisplayName("login debe autenticar cliente B2B y retornar 200 OK")
    void loginDebeRetornarAuth() {
        LoginRequestDTO req = new LoginRequestDTO();
        PortalAuthResponseDTO auth = new PortalAuthResponseDTO();
        when(portalService.autenticarCliente(req)).thenReturn(auth);

        ResponseEntity<ApiResponseDTO<PortalAuthResponseDTO>> response = portalController.login(req);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("Autenticación B2B exitosa", response.getBody().getMessage());
        assertSame(auth, response.getBody().getData());
    }

    @Test
    @DisplayName("cambiarPassword y obtenerPerfil deben validar usuarioCliente y delegar al servicio")
    void cambiarPasswordYPerfil() {
        UsuarioCliente uc = crearUsuarioCliente(10, 100);
        PortalCambioPasswordDTO pwdDto = new PortalCambioPasswordDTO();
        PortalPerfilDTO perfil = new PortalPerfilDTO();
        when(portalService.obtenerPerfil(uc)).thenReturn(perfil);

        ResponseEntity<ApiResponseDTO<Void>> pwdResp = portalController.cambiarPassword(pwdDto, uc);
        ResponseEntity<ApiResponseDTO<PortalPerfilDTO>> perfilResp = portalController.obtenerPerfil(uc);

        assertEquals(HttpStatus.OK, pwdResp.getStatusCode());
        verify(portalService).cambiarPassword(uc, pwdDto);
        assertSame(perfil, perfilResp.getBody().getData());
    }

    @Test
    @DisplayName("endpoints protegidos deben lanzar BadRequestException si UsuarioCliente es null o sin cliente")
    void validarUsuarioClienteInvalido() {
        UsuarioCliente sinCliente = new UsuarioCliente();

        BadRequestException ex1 = assertThrows(BadRequestException.class,
                () -> portalController.obtenerPerfil(null));
        BadRequestException ex2 = assertThrows(BadRequestException.class,
                () -> portalController.listarCotizaciones(sinCliente));
        BadRequestException ex3 = assertThrows(BadRequestException.class,
                () -> portalController.cambiarPassword(new PortalCambioPasswordDTO(), null));

        assertEquals("Acceso exclusivo para usuarios del portal empresarial de clientes", ex1.getMessage());
        assertEquals("Acceso exclusivo para usuarios del portal empresarial de clientes", ex2.getMessage());
        assertEquals("Acceso exclusivo para usuarios del portal empresarial de clientes", ex3.getMessage());
        verifyNoInteractions(portalService);
    }

    @Test
    @DisplayName("cotizaciones CRUD portal (listar, buscarPorId, solicitar, aceptar, rechazar) deben delegar con idCliente")
    void cotizacionesCrudPortal() {
        UsuarioCliente uc = crearUsuarioCliente(15, 200);
        List<PortalCotizacionDTO> lista = List.of(new PortalCotizacionDTO());
        PortalCotizacionDTO cot = new PortalCotizacionDTO();
        PortalCotizacionSolicitudDTO solDto = new PortalCotizacionSolicitudDTO();
        PortalCotizacionRechazoDTO rechDto = new PortalCotizacionRechazoDTO();

        when(portalService.listarCotizaciones(15)).thenReturn(lista);
        when(portalService.buscarCotizacionPorId(15, 3)).thenReturn(cot);
        when(portalService.solicitarCotizacion(15, solDto, 200)).thenReturn(cot);
        when(portalService.aceptarCotizacion(15, 3)).thenReturn(cot);
        when(portalService.rechazarCotizacion(15, 3, rechDto)).thenReturn(cot);

        assertSame(lista, portalController.listarCotizaciones(uc).getBody().getData());
        assertSame(cot, portalController.buscarCotizacionPorId(3, uc).getBody().getData());

        ResponseEntity<ApiResponseDTO<PortalCotizacionDTO>> created = portalController.solicitarCotizacion(solDto, uc);
        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        assertSame(cot, created.getBody().getData());

        assertSame(cot, portalController.aceptarCotizacion(3, uc).getBody().getData());
        assertSame(cot, portalController.rechazarCotizacion(3, rechDto, uc).getBody().getData());
    }

    @Test
    @DisplayName("descargarCotizacionPdf con download=false debe sanitizar código y retornar inline PDF")
    void descargarCotizacionPdfInlineYSanitizado() throws IOException {
        UsuarioCliente uc = crearUsuarioCliente(15, 200);
        PortalCotizacionDTO cot = PortalCotizacionDTO.builder()
                .idCotizacion(8)
                .codigoCotizacion("  COT/2026*08-- ")
                .build();
        byte[] pdfBytes = "%PDF-cotizacion".getBytes();
        when(portalService.buscarCotizacionPorId(15, 8)).thenReturn(cot);
        when(reporteJasperService.exportarCotizacionPortalPdf(cot)).thenReturn(new ByteArrayInputStream(pdfBytes));

        ResponseEntity<InputStreamResource> response = portalController.descargarCotizacionPdf(8, false, uc);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(MediaType.APPLICATION_PDF, response.getHeaders().getContentType());
        ContentDisposition cd = response.getHeaders().getContentDisposition();
        assertTrue(cd.isInline());
        assertEquals("proforma-COT-2026-08.pdf", cd.getFilename());
        assertTrue(response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL).contains("no-store"));
        assertArrayEquals(pdfBytes, response.getBody().getInputStream().readAllBytes());
    }

    @Test
    @DisplayName("descargarCotizacionPdf con download=true y código sin alfanuméricos debe usar attachment y fallback")
    void descargarCotizacionPdfAttachmentFallback() {
        UsuarioCliente uc = crearUsuarioCliente(15, 200);
        PortalCotizacionDTO cot = PortalCotizacionDTO.builder()
                .idCotizacion(9)
                .codigoCotizacion("---...")
                .build();
        when(portalService.buscarCotizacionPorId(15, 9)).thenReturn(cot);
        when(reporteJasperService.exportarCotizacionPortalPdf(cot))
                .thenReturn(new ByteArrayInputStream(new byte[]{1}));

        ResponseEntity<InputStreamResource> response = portalController.descargarCotizacionPdf(9, true, uc);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        ContentDisposition cd = response.getHeaders().getContentDisposition();
        assertTrue(cd.isAttachment());
        assertEquals("proforma-cotizacion-9.pdf", cd.getFilename());
    }

    @Test
    @DisplayName("descargarCotizacionPdf debe lanzar IllegalStateException cuando reporteJasperService es null")
    void descargarCotizacionPdfSinServicio() {
        PortalController sinJasper = new PortalController(portalService, documentoService);
        UsuarioCliente uc = crearUsuarioCliente(15, 200);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> sinJasper.descargarCotizacionPdf(9, false, uc));
        assertEquals("Servicio de generación PDF no disponible", ex.getMessage());
    }

    @Test
    @DisplayName("expedientes portal (listar, buscarPorId, simple, datosCliente, documentos) deben delegar con idCliente")
    void expedientesPortal() {
        UsuarioCliente uc = crearUsuarioCliente(21, 300);
        List<PortalExpedienteDTO> lista = List.of(new PortalExpedienteDTO());
        PortalExpedienteDTO exp = new PortalExpedienteDTO();
        PortalExpedienteSimpleDTO simpleDto = new PortalExpedienteSimpleDTO();
        PortalExpedienteDatosClienteDTO datosDto = new PortalExpedienteDatosClienteDTO();
        List<DocumentoResponseDTO> docs = List.of(new DocumentoResponseDTO());

        when(portalService.listarExpedientes(21)).thenReturn(lista);
        when(portalService.buscarExpedientePorId(21, 5)).thenReturn(exp);
        when(portalService.crearExpedienteSimple(21, simpleDto, 300)).thenReturn(exp);
        when(portalService.actualizarDatosClienteExpediente(21, 5, datosDto)).thenReturn(exp);
        when(documentoService.listar(EntidadDocumento.EXPEDIENTE, null, 5, null, null)).thenReturn(docs);

        assertSame(lista, portalController.listarExpedientes(uc).getBody().getData());
        assertSame(exp, portalController.buscarExpedientePorId(5, uc).getBody().getData());

        ResponseEntity<ApiResponseDTO<PortalExpedienteDTO>> created = portalController.crearExpedienteSimple(simpleDto, uc);
        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        assertSame(exp, created.getBody().getData());

        assertSame(exp, portalController.actualizarDatosClienteExpediente(5, datosDto, uc).getBody().getData());
        assertSame(docs, portalController.listarDocumentosExpediente(5, uc).getBody().getData());
        verify(portalService, times(2)).buscarExpedientePorId(21, 5);
    }

    @Test
    @DisplayName("descargarInformeConformidadPdf debe soportar inline y attachment")
    void descargarInformeConformidadPdfInlineYAttachment() {
        UsuarioCliente uc = crearUsuarioCliente(21, 300);
        ExpedienteResponseDTO expDto = ExpedienteResponseDTO.builder()
                .idExpediente(7)
                .codigoExpediente("EXP-2026-007")
                .build();
        when(portalService.obtenerExpedienteParaInformePdf(21, 7)).thenReturn(expDto);
        when(reporteJasperService.exportarInformeConformidadPdf(expDto))
                .thenReturn(new ByteArrayInputStream(new byte[]{1}))
                .thenReturn(new ByteArrayInputStream(new byte[]{2}));

        ResponseEntity<InputStreamResource> inlineResp =
                portalController.descargarInformeConformidadPdf(7, false, uc);
        ResponseEntity<InputStreamResource> attachResp =
                portalController.descargarInformeConformidadPdf(7, true, uc);

        assertTrue(inlineResp.getHeaders().getContentDisposition().isInline());
        assertEquals("informe-conformidad-EXP-2026-007.pdf",
                inlineResp.getHeaders().getContentDisposition().getFilename());
        assertTrue(attachResp.getHeaders().getContentDisposition().isAttachment());
        assertEquals("informe-conformidad-EXP-2026-007.pdf",
                attachResp.getHeaders().getContentDisposition().getFilename());
    }

    @Test
    @DisplayName("descargarInformeConformidadPdf debe lanzar BadRequestException cuando reporteJasperService es null")
    void descargarInformeConformidadPdfSinServicio() {
        PortalController sinJasper = new PortalController(portalService, documentoService);
        UsuarioCliente uc = crearUsuarioCliente(21, 300);

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> sinJasper.descargarInformeConformidadPdf(7, false, uc));
        assertEquals("Servicio de generación de PDF no disponible", ex.getMessage());
    }

    @Test
    @DisplayName("pagos y liquidaciones portal deben consultar resumen, obligaciones, anticipos, liquidaciones y facturas")
    void consultasPagosYFacturas() {
        UsuarioCliente uc = crearUsuarioCliente(30, 400);
        PortalResumenFinancieroDTO resumen = new PortalResumenFinancieroDTO();
        List<PortalObligacionPagoDTO> obligaciones = List.of(new PortalObligacionPagoDTO());
        List<PortalPagoAnticipoDTO> anticipos = List.of(new PortalPagoAnticipoDTO());
        List<PortalLiquidacionDTO> liquidaciones = List.of(new PortalLiquidacionDTO());
        List<ComprobanteFacturaResponseDTO> facturas = List.of(new ComprobanteFacturaResponseDTO());

        when(portalService.obtenerResumenFinanciero(30)).thenReturn(resumen);
        when(portalService.listarObligacionesPendientes(30)).thenReturn(obligaciones);
        when(portalService.listarAnticipos(30)).thenReturn(anticipos);
        when(portalService.listarLiquidaciones(30)).thenReturn(liquidaciones);
        when(comprobanteFacturaService.listarPorCliente(30)).thenReturn(facturas);

        assertSame(resumen, portalController.obtenerResumenFinanciero(uc).getBody().getData());
        assertSame(obligaciones, portalController.listarObligacionesPendientes(uc).getBody().getData());
        assertSame(anticipos, portalController.listarAnticipos(uc).getBody().getData());
        assertSame(liquidaciones, portalController.listarLiquidaciones(uc).getBody().getData());
        assertSame(facturas, portalController.listarFacturas(uc).getBody().getData());
    }

    @Test
    @DisplayName("listarFacturas debe retornar lista vacía cuando comprobanteFacturaService es null")
    void listarFacturasSinServicio() {
        portalController.setComprobanteFacturaService(null);
        UsuarioCliente uc = crearUsuarioCliente(30, 400);

        ResponseEntity<ApiResponseDTO<List<ComprobanteFacturaResponseDTO>>> response =
                portalController.listarFacturas(uc);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody().getData());
        assertTrue(response.getBody().getData().isEmpty());
    }

    @Test
    @DisplayName("descargarFacturaPdf debe sanitizar número, soportar inline/attachment y usar fallback si es null")
    void descargarFacturaPdf() {
        UsuarioCliente uc = crearUsuarioCliente(30, 400);
        ComprobanteFacturaResponseDTO f1 = ComprobanteFacturaResponseDTO.builder()
                .idComprobante(12).numeroCompleto("B001/0045").build();
        ComprobanteFacturaResponseDTO f2 = ComprobanteFacturaResponseDTO.builder()
                .idComprobante(13).numeroCompleto(null).build();

        when(comprobanteFacturaService.buscarPorIdParaCliente(30, 12)).thenReturn(f1);
        when(comprobanteFacturaService.buscarPorIdParaCliente(30, 13)).thenReturn(f2);
        when(reporteJasperService.exportarComprobanteFacturaPdf(f1))
                .thenReturn(new ByteArrayInputStream(new byte[]{1}));
        when(reporteJasperService.exportarComprobanteFacturaPdf(f2))
                .thenReturn(new ByteArrayInputStream(new byte[]{2}));

        ResponseEntity<InputStreamResource> r1 = portalController.descargarFacturaPdf(12, false, uc);
        ResponseEntity<InputStreamResource> r2 = portalController.descargarFacturaPdf(13, true, uc);

        assertTrue(r1.getHeaders().getContentDisposition().isInline());
        assertEquals("B001-0045.pdf", r1.getHeaders().getContentDisposition().getFilename());
        assertTrue(r1.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL).contains("no-store"));

        assertTrue(r2.getHeaders().getContentDisposition().isAttachment());
        assertEquals("factura-13.pdf", r2.getHeaders().getContentDisposition().getFilename());
    }

    @Test
    @DisplayName("descargarFacturaPdf debe lanzar IllegalStateException si falta servicio PDF o de facturas")
    void descargarFacturaPdfSinServicios() {
        UsuarioCliente uc = crearUsuarioCliente(30, 400);
        portalController.setComprobanteFacturaService(null);

        assertThrows(IllegalStateException.class,
                () -> portalController.descargarFacturaPdf(12, false, uc));

        PortalController sinJasper = new PortalController(portalService, documentoService);
        sinJasper.setComprobanteFacturaService(comprobanteFacturaService);
        assertThrows(IllegalStateException.class,
                () -> sinJasper.descargarFacturaPdf(12, false, uc));
    }

    @Test
    @DisplayName("registrarVoucher, subirComprobanteVoucher y corregirVoucher deben delegar correctamente")
    void voucherYCorreccionPagos() {
        UsuarioCliente uc = crearUsuarioCliente(35, 500);
        PortalRegistroVoucherDTO voucherDto = new PortalRegistroVoucherDTO();
        PortalCorreccionPagoDTO correccionDto = new PortalCorreccionPagoDTO();
        PortalPagoAnticipoDTO pagoResp = new PortalPagoAnticipoDTO();
        MultipartFile file = mock(MultipartFile.class);
        DocumentoResponseDTO docResp = new DocumentoResponseDTO();

        when(portalService.registrarVoucherPago(35, voucherDto, 500)).thenReturn(pagoResp);
        when(documentoService.subirDocumentos(
                List.of(file),
                CategoriaDocumento.GENERAL,
                "Voucher de abono bancario registrado por cliente en portal B2B",
                EntidadDocumento.CLIENTE,
                35,
                null
        )).thenReturn(List.of(docResp));
        when(portalService.corregirPagoAnticipo(35, 99, correccionDto, 500)).thenReturn(pagoResp);

        ResponseEntity<ApiResponseDTO<PortalPagoAnticipoDTO>> regResp = portalController.registrarVoucher(voucherDto, uc);
        assertEquals(HttpStatus.CREATED, regResp.getStatusCode());
        assertSame(pagoResp, regResp.getBody().getData());

        ResponseEntity<ApiResponseDTO<DocumentoResponseDTO>> uploadResp = portalController.subirComprobanteVoucher(file, uc);
        assertEquals(HttpStatus.CREATED, uploadResp.getStatusCode());
        assertSame(docResp, uploadResp.getBody().getData());

        ResponseEntity<ApiResponseDTO<PortalPagoAnticipoDTO>> corrResp = portalController.corregirVoucher(99, correccionDto, uc);
        assertEquals(HttpStatus.OK, corrResp.getStatusCode());
        assertSame(pagoResp, corrResp.getBody().getData());
    }

    @Test
    @DisplayName("notificaciones (listar, contar, marcar leída, marcar todas) deben delegar con idCliente")
    void notificacionesPortal() {
        UsuarioCliente uc = crearUsuarioCliente(42, 600);
        List<NotificacionClienteDTO> lista = List.of(new NotificacionClienteDTO());
        when(portalService.listarNotificaciones(42)).thenReturn(lista);
        when(portalService.contarNotificacionesNoLeidas(42)).thenReturn(5L);

        assertSame(lista, portalController.listarNotificaciones(uc).getBody().getData());
        assertEquals(5L, portalController.contarNotificacionesNoLeidas(uc).getBody().getData());

        ResponseEntity<ApiResponseDTO<Void>> r1 = portalController.marcarNotificacionLeida(18, uc);
        ResponseEntity<ApiResponseDTO<Void>> r2 = portalController.marcarTodasNotificacionesLeidas(uc);

        assertEquals(HttpStatus.OK, r1.getStatusCode());
        assertEquals(HttpStatus.OK, r2.getStatusCode());
        verify(portalService).marcarNotificacionLeida(42, 18);
        verify(portalService).marcarTodasNotificacionesLeidas(42);
    }

    @Test
    @DisplayName("subirComprobanteVoucher con archivo vacío o sin documentos guardados debe lanzar BadRequestException")
    void subirComprobanteVoucher_archivoVacio_lanzaBadRequest() {
        UsuarioCliente uc = crearUsuarioCliente(35, 500);
        MultipartFile archivoVacio = mock(MultipartFile.class);
        when(archivoVacio.isEmpty()).thenReturn(true);

        BadRequestException exNull = assertThrows(BadRequestException.class,
                () -> portalController.subirComprobanteVoucher(null, uc));
        assertEquals("Debe adjuntar un archivo de comprobante válido y no vacío", exNull.getMessage());

        BadRequestException exEmpty = assertThrows(BadRequestException.class,
                () -> portalController.subirComprobanteVoucher(archivoVacio, uc));
        assertEquals("Debe adjuntar un archivo de comprobante válido y no vacío", exEmpty.getMessage());
        verifyNoInteractions(documentoService);

        MultipartFile archivoNoVacio = mock(MultipartFile.class);
        when(archivoNoVacio.isEmpty()).thenReturn(false);
        when(documentoService.subirDocumentos(
                List.of(archivoNoVacio),
                CategoriaDocumento.GENERAL,
                "Voucher de abono bancario registrado por cliente en portal B2B",
                EntidadDocumento.CLIENTE,
                35,
                null
        )).thenReturn(List.of());

        BadRequestException exListaVacia = assertThrows(BadRequestException.class,
                () -> portalController.subirComprobanteVoucher(archivoNoVacio, uc));
        assertEquals("Debe adjuntar un archivo de comprobante válido y no vacío", exListaVacia.getMessage());
    }
}
