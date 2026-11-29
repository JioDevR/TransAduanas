package pe.sga.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.multipart.MultipartFile;
import pe.sga.dto.response.ApiResponseDTO;
import pe.sga.dto.response.DocumentoResponseDTO;
import pe.sga.entity.Cliente;
import pe.sga.entity.DocumentoAdjunto;
import pe.sga.entity.Usuario;
import pe.sga.entity.UsuarioCliente;
import pe.sga.entity.enums.CategoriaDocumento;
import pe.sga.entity.enums.EntidadDocumento;
import pe.sga.service.IDocumentoService;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de DocumentoController")
class DocumentoControllerTest {

    @Mock
    private IDocumentoService documentoService;

    @InjectMocks
    private DocumentoController documentoController;

    @Test
    @DisplayName("subir por Usuario en COTIZACION debe validar acceso comercial y retornar 201 CREATED")
    void subirPorUsuarioCotizacion() {
        Usuario usuario = Usuario.builder().idUsuario(10).build();
        List<MultipartFile> files = List.of(mock(MultipartFile.class));
        List<DocumentoResponseDTO> guardados = List.of(new DocumentoResponseDTO());
        when(documentoService.subirDocumentos(files, CategoriaDocumento.FACTURA, "Factura", EntidadDocumento.COTIZACION, 55, 10))
                .thenReturn(guardados);

        ResponseEntity<ApiResponseDTO<List<DocumentoResponseDTO>>> response =
                documentoController.subir(files, CategoriaDocumento.FACTURA, "Factura", EntidadDocumento.COTIZACION, 55, usuario);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals("Documentos almacenados exitosamente", response.getBody().getMessage());
        assertSame(guardados, response.getBody().getData());
        verify(documentoService).validarAccesoComercialCotizacion(usuario, 55, true);
        verify(documentoService).subirDocumentos(files, CategoriaDocumento.FACTURA, "Factura", EntidadDocumento.COTIZACION, 55, 10);
    }

    @Test
    @DisplayName("subir por Usuario en EXPEDIENTE no debe validar acceso de cotización")
    void subirPorUsuarioExpediente() {
        Usuario usuario = Usuario.builder().idUsuario(12).build();
        List<MultipartFile> files = List.of(mock(MultipartFile.class));
        List<DocumentoResponseDTO> guardados = List.of(new DocumentoResponseDTO());
        when(documentoService.subirDocumentos(files, CategoriaDocumento.PACKING_LIST, "Packing", EntidadDocumento.EXPEDIENTE, 77, 12))
                .thenReturn(guardados);

        ResponseEntity<ApiResponseDTO<List<DocumentoResponseDTO>>> response =
                documentoController.subir(files, CategoriaDocumento.PACKING_LIST, "Packing", EntidadDocumento.EXPEDIENTE, 77, usuario);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        verify(documentoService, never()).validarAccesoComercialCotizacion(any(), any(), anyBoolean());
        verify(documentoService).subirDocumentos(files, CategoriaDocumento.PACKING_LIST, "Packing", EntidadDocumento.EXPEDIENTE, 77, 12);
    }

    @Test
    @DisplayName("subir por UsuarioCliente debe validar propiedad del cliente y enviar idUsuario null")
    void subirPorUsuarioCliente() {
        UsuarioCliente uc = UsuarioCliente.builder()
                .cliente(Cliente.builder().idCliente(80).build())
                .build();
        List<MultipartFile> files = List.of(mock(MultipartFile.class));
        List<DocumentoResponseDTO> guardados = List.of(new DocumentoResponseDTO());
        when(documentoService.subirDocumentos(files, CategoriaDocumento.GENERAL, "Doc", EntidadDocumento.CLIENTE, 80, null))
                .thenReturn(guardados);

        ResponseEntity<ApiResponseDTO<List<DocumentoResponseDTO>>> response =
                documentoController.subir(files, CategoriaDocumento.GENERAL, "Doc", EntidadDocumento.CLIENTE, 80, uc);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        verify(documentoService).validarPropiedadEntidadCliente(80, EntidadDocumento.CLIENTE, 80);
        verify(documentoService).subirDocumentos(files, CategoriaDocumento.GENERAL, "Doc", EntidadDocumento.CLIENTE, 80, null);
    }

    @Test
    @DisplayName("subir con principal inválido o sin idUsuario debe lanzar AccessDeniedException")
    void subirConPrincipalInvalido() {
        List<MultipartFile> files = List.of(mock(MultipartFile.class));
        Usuario sinId = new Usuario();

        assertThrows(AccessDeniedException.class, () ->
                documentoController.subir(files, CategoriaDocumento.GENERAL, null, EntidadDocumento.GENERAL, null, null));
        assertThrows(AccessDeniedException.class, () ->
                documentoController.subir(files, CategoriaDocumento.GENERAL, null, EntidadDocumento.GENERAL, null, sinId));
        verifyNoInteractions(documentoService);
    }

    @Test
    @DisplayName("listar por UsuarioCliente debe validar propiedad de consulta y listar")
    void listarPorUsuarioCliente() {
        UsuarioCliente uc = UsuarioCliente.builder()
                .cliente(Cliente.builder().idCliente(90).build())
                .build();
        List<DocumentoResponseDTO> lista = List.of(new DocumentoResponseDTO());
        when(documentoService.listar(EntidadDocumento.EXPEDIENTE, null, 5, null, CategoriaDocumento.FACTURA))
                .thenReturn(lista);

        ResponseEntity<ApiResponseDTO<List<DocumentoResponseDTO>>> response =
                documentoController.listar(EntidadDocumento.EXPEDIENTE, null, 5, null, CategoriaDocumento.FACTURA, uc);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(lista, response.getBody().getData());
        verify(documentoService).validarPropiedadConsultaCliente(90, null, 5, null);
        verify(documentoService).listar(EntidadDocumento.EXPEDIENTE, null, 5, null, CategoriaDocumento.FACTURA);
    }

    @Test
    @DisplayName("listar por Usuario debe invocar listarParaUsuario")
    void listarPorUsuario() {
        Usuario usuario = Usuario.builder().idUsuario(4).build();
        List<DocumentoResponseDTO> lista = List.of(new DocumentoResponseDTO());
        when(documentoService.listarParaUsuario(usuario, EntidadDocumento.COTIZACION, 8, null, null, null))
                .thenReturn(lista);

        ResponseEntity<ApiResponseDTO<List<DocumentoResponseDTO>>> response =
                documentoController.listar(EntidadDocumento.COTIZACION, 8, null, null, null, usuario);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(lista, response.getBody().getData());
        verify(documentoService).listarParaUsuario(usuario, EntidadDocumento.COTIZACION, 8, null, null, null);
    }

    @Test
    @DisplayName("listar con principal no autorizado debe lanzar AccessDeniedException")
    void listarPrincipalInvalido() {
        assertThrows(AccessDeniedException.class, () ->
                documentoController.listar(null, null, null, null, null, "anonimo"));
        verifyNoInteractions(documentoService);
    }

    @Test
    @DisplayName("buscarPorId debe validar lectura según tipo de principal y retornar DTO")
    void buscarPorIdConClienteYUsuario() {
        DocumentoAdjunto entidad = DocumentoAdjunto.builder().idDocumento(7).build();
        DocumentoResponseDTO dto = new DocumentoResponseDTO();
        UsuarioCliente uc = UsuarioCliente.builder().cliente(Cliente.builder().idCliente(45).build()).build();
        Usuario usuario = Usuario.builder().idUsuario(3).build();

        when(documentoService.obtenerEntidad(7)).thenReturn(entidad);
        when(documentoService.buscarPorId(7)).thenReturn(dto);

        assertSame(dto, documentoController.buscarPorId(7, uc).getBody().getData());
        verify(documentoService).validarPropiedadDocumentoCliente(45, entidad);

        assertSame(dto, documentoController.buscarPorId(7, usuario).getBody().getData());
        verify(documentoService).validarAccesoDocumentoComercial(usuario, entidad, true);
    }

    @Test
    @DisplayName("buscarPorId con principal inválido debe lanzar AccessDeniedException")
    void buscarPorIdPrincipalInvalido() {
        DocumentoAdjunto entidad = DocumentoAdjunto.builder().idDocumento(7).build();
        when(documentoService.obtenerEntidad(7)).thenReturn(entidad);

        assertThrows(AccessDeniedException.class, () -> documentoController.buscarPorId(7, null));
        verify(documentoService, never()).buscarPorId(anyInt());
    }

    @Test
    @DisplayName("descargar debe retornar recurso como attachment con Content-Type y nombre codificado")
    void descargarArchivo() {
        DocumentoAdjunto entidad = DocumentoAdjunto.builder()
                .idDocumento(21)
                .nombreOriginal("mi factura 2026.pdf")
                .formatoMime("application/pdf")
                .build();
        Resource resource = new ByteArrayResource("contenido".getBytes());
        Usuario usuario = Usuario.builder().idUsuario(2).build();

        when(documentoService.obtenerEntidad(21)).thenReturn(entidad);
        when(documentoService.descargarArchivo(21)).thenReturn(resource);

        ResponseEntity<Resource> response = documentoController.descargar(21, usuario);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(MediaType.APPLICATION_PDF, response.getHeaders().getContentType());
        assertEquals(
                "attachment; filename=\"mi factura 2026.pdf\"; filename*=UTF-8''mi%20factura%202026.pdf",
                response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)
        );
        assertSame(resource, response.getBody());
        verify(documentoService).validarAccesoDocumentoComercial(usuario, entidad, true);
    }

    @Test
    @DisplayName("previsualizar debe retornar recurso como inline para UsuarioCliente")
    void previsualizarArchivo() {
        DocumentoAdjunto entidad = DocumentoAdjunto.builder()
                .idDocumento(22)
                .nombreOriginal("packing list.png")
                .formatoMime("image/png")
                .build();
        Resource resource = new ByteArrayResource(new byte[]{1, 2});
        UsuarioCliente uc = UsuarioCliente.builder().cliente(Cliente.builder().idCliente(15).build()).build();

        when(documentoService.obtenerEntidad(22)).thenReturn(entidad);
        when(documentoService.descargarArchivo(22)).thenReturn(resource);

        ResponseEntity<Resource> response = documentoController.previsualizar(22, uc);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(MediaType.IMAGE_PNG, response.getHeaders().getContentType());
        assertEquals(
                "inline; filename=\"packing list.png\"; filename*=UTF-8''packing%20list.png",
                response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)
        );
        assertSame(resource, response.getBody());
        verify(documentoService).validarPropiedadDocumentoCliente(15, entidad);
    }

    @Test
    @DisplayName("eliminar por Usuario debe validar acceso comercial y eliminar el documento")
    void eliminarPorUsuario() {
        Usuario usuario = Usuario.builder().idUsuario(9).build();
        DocumentoAdjunto entidad = DocumentoAdjunto.builder().idDocumento(33).build();
        when(documentoService.obtenerEntidad(33)).thenReturn(entidad);

        ResponseEntity<ApiResponseDTO<Void>> response = documentoController.eliminar(33, usuario);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("Documento eliminado correctamente", response.getBody().getMessage());
        verify(documentoService).validarAccesoDocumentoComercial(usuario, entidad, true);
        verify(documentoService).eliminar(33);
    }

    @Test
    @DisplayName("eliminar cuando principal no es Usuario debe invocar directamente eliminar")
    void eliminarSinUsuarioPrincipal() {
        ResponseEntity<ApiResponseDTO<Void>> response = documentoController.eliminar(34, null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(documentoService, never()).obtenerEntidad(anyInt());
        verify(documentoService).eliminar(34);
    }

    @Test
    @DisplayName("descargar debe sanitizar comillas y saltos de línea en Content-Disposition")
    void descargar_nombreConComillasYSaltoDeLinea_sanitizaContentDisposition() {
        DocumentoAdjunto entidad = DocumentoAdjunto.builder()
                .idDocumento(40)
                .nombreOriginal("voucher\"evil\r\nX-Injected: true.pdf")
                .formatoMime("application/pdf")
                .build();
        Resource resource = new ByteArrayResource("%PDF-1.4".getBytes());
        Usuario usuario = Usuario.builder().idUsuario(2).build();

        when(documentoService.obtenerEntidad(40)).thenReturn(entidad);
        when(documentoService.descargarArchivo(40)).thenReturn(resource);

        ResponseEntity<Resource> response = documentoController.descargar(40, usuario);

        String cd = response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION);
        assertNotNull(cd);
        assertFalse(cd.contains("\r"));
        assertFalse(cd.contains("\n"));
        assertTrue(cd.startsWith("attachment; filename=\""));
        assertFalse(cd.contains("voucher\"evil"));
    }

    @Test
    @DisplayName("previsualizar debe forzar attachment y application/octet-stream si formatoMime en BD es peligroso (text/html o image/svg+xml)")
    void previsualizar_mimePeligrosoHtmlOSvg_fuerzaAttachmentYOctetStream() {
        UsuarioCliente uc = UsuarioCliente.builder().cliente(Cliente.builder().idCliente(15).build()).build();
        Resource resource = new ByteArrayResource("<html>alert(1)</html>".getBytes());

        DocumentoAdjunto htmlDoc = DocumentoAdjunto.builder()
                .idDocumento(41)
                .nombreOriginal("pagina\"maliciosa\r\n.html")
                .formatoMime("text/html")
                .build();
        DocumentoAdjunto svgDoc = DocumentoAdjunto.builder()
                .idDocumento(42)
                .nombreOriginal("vector.svg")
                .formatoMime("image/svg+xml")
                .build();

        when(documentoService.obtenerEntidad(41)).thenReturn(htmlDoc);
        when(documentoService.obtenerEntidad(42)).thenReturn(svgDoc);
        when(documentoService.descargarArchivo(41)).thenReturn(resource);
        when(documentoService.descargarArchivo(42)).thenReturn(resource);

        ResponseEntity<Resource> htmlResp = documentoController.previsualizar(41, uc);
        assertEquals(MediaType.APPLICATION_OCTET_STREAM, htmlResp.getHeaders().getContentType());
        String htmlCd = htmlResp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION);
        assertNotNull(htmlCd);
        assertTrue(htmlCd.startsWith("attachment;"));
        assertFalse(htmlCd.contains("\r"));
        assertFalse(htmlCd.contains("\n"));
        assertFalse(htmlCd.contains("pagina\"maliciosa"));

        ResponseEntity<Resource> svgResp = documentoController.previsualizar(42, uc);
        assertEquals(MediaType.APPLICATION_OCTET_STREAM, svgResp.getHeaders().getContentType());
        String svgCd = svgResp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION);
        assertNotNull(svgCd);
        assertTrue(svgCd.startsWith("attachment;"));
    }
}
