package pe.sga.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import pe.sga.config.SecurityRoles;
import pe.sga.dto.response.ApiResponseDTO;
import pe.sga.dto.response.DocumentoResponseDTO;
import pe.sga.entity.DocumentoAdjunto;
import pe.sga.entity.Usuario;
import pe.sga.entity.UsuarioCliente;
import pe.sga.entity.enums.CategoriaDocumento;
import pe.sga.entity.enums.EntidadDocumento;
import pe.sga.service.IDocumentoService;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/documentos")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class DocumentoController {

    private static final Set<String> MIME_PREVIEW_SEGUROS = Set.of(
            "application/pdf",
            "image/png",
            "image/jpeg",
            "image/webp"
    );

    private static final Set<String> MIME_DESCARGA_PELIGROSOS = Set.of(
            "text/html",
            "application/xhtml+xml",
            "image/svg+xml",
            "application/javascript",
            "text/javascript"
    );

    private final IDocumentoService documentoService;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponseDTO<List<DocumentoResponseDTO>>> subir(
            @RequestParam("files") List<MultipartFile> files,
            @RequestParam(value = "categoria", required = false) CategoriaDocumento categoria,
            @RequestParam(value = "descripcion", required = false) String descripcion,
            @RequestParam(value = "entidadTipo", required = false, defaultValue = "GENERAL") EntidadDocumento entidadTipo,
            @RequestParam(value = "idEntidad", required = false) Integer idEntidad,
            @AuthenticationPrincipal Object principal
    ) {
        Integer idUsuario;
        if (principal instanceof Usuario usuarioAutenticado && usuarioAutenticado.getIdUsuario() != null) {
            if (entidadTipo == EntidadDocumento.COTIZACION && idEntidad != null) {
                documentoService.validarAccesoComercialCotizacion(usuarioAutenticado, idEntidad, true);
            }
            idUsuario = usuarioAutenticado.getIdUsuario();
        } else if (principal instanceof UsuarioCliente uc) {
            Integer idClienteAutenticado = uc.getCliente() != null ? uc.getCliente().getIdCliente() : null;
            documentoService.validarPropiedadEntidadCliente(idClienteAutenticado, entidadTipo, idEntidad);
            idUsuario = null;
        } else {
            throw new AccessDeniedException("No cuenta con autorización válida para subir documentos");
        }

        List<DocumentoResponseDTO> guardados = documentoService.subirDocumentos(
                files, categoria, descripcion, entidadTipo, idEntidad, idUsuario
        );
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponseDTO.ok("Documentos almacenados exitosamente", guardados));
    }

    @GetMapping
    public ResponseEntity<ApiResponseDTO<List<DocumentoResponseDTO>>> listar(
            @RequestParam(required = false) EntidadDocumento entidadTipo,
            @RequestParam(required = false) Integer idCotizacion,
            @RequestParam(required = false) Integer idExpediente,
            @RequestParam(required = false) Integer idCliente,
            @RequestParam(required = false) CategoriaDocumento categoria,
            @AuthenticationPrincipal Object principal
    ) {
        if (principal instanceof UsuarioCliente uc) {
            Integer idClienteAutenticado = uc.getCliente() != null ? uc.getCliente().getIdCliente() : null;
            documentoService.validarPropiedadConsultaCliente(idClienteAutenticado, idCotizacion, idExpediente, idCliente);
            List<DocumentoResponseDTO> lista = documentoService.listar(
                    entidadTipo, idCotizacion, idExpediente, idCliente, categoria
            );
            return ResponseEntity.ok(ApiResponseDTO.ok("Listado de documentos recuperado", lista));
        }
        if (principal instanceof Usuario usuario) {
            List<DocumentoResponseDTO> lista = documentoService.listarParaUsuario(
                    usuario, entidadTipo, idCotizacion, idExpediente, idCliente, categoria
            );
            return ResponseEntity.ok(ApiResponseDTO.ok("Listado de documentos recuperado", lista));
        }
        throw new AccessDeniedException("No autorizado para listar documentos");
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponseDTO<DocumentoResponseDTO>> buscarPorId(
            @PathVariable Integer id,
            @AuthenticationPrincipal Object principal
    ) {
        DocumentoAdjunto entidad = documentoService.obtenerEntidad(id);
        validarAccesoLecturaDocumento(principal, entidad);
        DocumentoResponseDTO dto = documentoService.buscarPorId(id);
        return ResponseEntity.ok(ApiResponseDTO.ok(dto));
    }

    @GetMapping("/{id}/descargar")
    public ResponseEntity<Resource> descargar(
            @PathVariable Integer id,
            @AuthenticationPrincipal Object principal
    ) {
        DocumentoAdjunto entidad = documentoService.obtenerEntidad(id);
        validarAccesoLecturaDocumento(principal, entidad);

        Resource resource = documentoService.descargarArchivo(id);
        return construirRespuestaArchivo(entidad, resource, false);
    }

    @GetMapping("/{id}/preview")
    public ResponseEntity<Resource> previsualizar(
            @PathVariable Integer id,
            @AuthenticationPrincipal Object principal
    ) {
        DocumentoAdjunto entidad = documentoService.obtenerEntidad(id);
        validarAccesoLecturaDocumento(principal, entidad);

        Resource resource = documentoService.descargarArchivo(id);
        return construirRespuestaArchivo(entidad, resource, true);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(SecurityRoles.ACCESS_INTERNAL_STAFF)
    public ResponseEntity<ApiResponseDTO<Void>> eliminar(
            @PathVariable Integer id,
            @AuthenticationPrincipal Object principal
    ) {
        if (principal instanceof Usuario usuario) {
            DocumentoAdjunto entidad = documentoService.obtenerEntidad(id);
            documentoService.validarAccesoDocumentoComercial(usuario, entidad, true);
        }
        documentoService.eliminar(id);
        return ResponseEntity.ok(ApiResponseDTO.ok("Documento eliminado correctamente", null));
    }

    private void validarAccesoLecturaDocumento(Object principal, DocumentoAdjunto entidad) {
        if (principal instanceof UsuarioCliente uc) {
            Integer idClienteAutenticado = uc.getCliente() != null ? uc.getCliente().getIdCliente() : null;
            documentoService.validarPropiedadDocumentoCliente(idClienteAutenticado, entidad);
        } else if (principal instanceof Usuario usuario) {
            documentoService.validarAccesoDocumentoComercial(usuario, entidad, true);
        } else {
            throw new AccessDeniedException("No autorizado para acceder al documento");
        }
    }

    private ResponseEntity<Resource> construirRespuestaArchivo(DocumentoAdjunto entidad, Resource resource, boolean inlineSolicitado) {
        String nombreSeguro = sanitizarNombreParaHeader(entidad.getNombreOriginal());
        String encodedFilename = URLEncoder.encode(nombreSeguro, StandardCharsets.UTF_8).replace("+", "%20");
        String baseMime = extraerMimeBase(entidad.getFormatoMime());

        String disposition;
        MediaType mediaType;
        if (inlineSolicitado) {
            boolean esPreviewSeguro = MIME_PREVIEW_SEGUROS.contains(baseMime);
            disposition = esPreviewSeguro ? "inline" : "attachment";
            mediaType = esPreviewSeguro ? MediaType.parseMediaType(baseMime) : MediaType.APPLICATION_OCTET_STREAM;
        } else {
            disposition = "attachment";
            mediaType = parseMediaTypeSeguroDescarga(baseMime);
        }

        return ResponseEntity.ok()
                .contentType(mediaType)
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        disposition + "; filename=\"" + nombreSeguro + "\"; filename*=UTF-8''" + encodedFilename)
                .body(resource);
    }

    private String sanitizarNombreParaHeader(String nombreOriginal) {
        if (nombreOriginal == null || nombreOriginal.isBlank()) {
            return "documento";
        }
        String limpio = nombreOriginal
                .replaceAll("[\\r\\n\\u0000-\\u001F\\u007F]", "")
                .replace("\"", "_")
                .replace("\\", "_")
                .trim();
        return limpio.isEmpty() ? "documento" : limpio;
    }

    private String extraerMimeBase(String formatoMime) {
        if (formatoMime == null || formatoMime.isBlank()) {
            return "";
        }
        int semiIdx = formatoMime.indexOf(';');
        String base = semiIdx >= 0 ? formatoMime.substring(0, semiIdx) : formatoMime;
        return base.trim().toLowerCase(Locale.ROOT);
    }

    private MediaType parseMediaTypeSeguroDescarga(String baseMime) {
        if (baseMime.isEmpty() || MIME_DESCARGA_PELIGROSOS.contains(baseMime)) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        try {
            return MediaType.parseMediaType(baseMime);
        } catch (IllegalArgumentException ex) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }
}
