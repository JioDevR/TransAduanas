package pe.sga.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import pe.sga.entity.Cotizacion;
import pe.sga.repository.ComprobanteFacturaRepository;
import pe.sga.repository.CotizacionRepository;
import tools.jackson.databind.JsonNode;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Pruebas de Integración — Almacenamiento Multipart, Aislamiento B2B y Endpoints PDF")
class StorageAndPdfIntegrationTest extends IntegrationTestBase {

    @Autowired private CotizacionRepository cotizacionRepository;
    @Autowired private ComprobanteFacturaRepository comprobanteFacturaRepository;

    private byte[] buildMultipartBody(String boundary, String filename, byte[] fileBytes,
                                      String entidadTipo, String idEntidad) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeField(out, boundary, "entidadTipo", entidadTipo);
        writeField(out, boundary, "idEntidad", idEntidad);
        writeField(out, boundary, "categoria", "GENERAL");
        writeField(out, boundary, "descripcion", "Archivo de integración");

        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"files\"; filename=\"" + filename + "\"\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write("Content-Type: application/pdf\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        out.write(fileBytes);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private void writeField(ByteArrayOutputStream out, String boundary, String name, String value) throws Exception {
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write((value + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("PI-17: Subida multipart real guarda en @TempDir, descarga conserva bytes y otro cliente B2B recibe 403")
    void multipartUploadYDescarga_persisteEnDiscoYProtegeEntreClientes() throws Exception {
        String portalCamposol = loginPortal("20370146994", "Password123!");
        String portalLg = loginPortal("20511894520", "Password123!");

        Cotizacion cotCamposol = cotizacionRepository.findAll().stream()
                .filter(c -> c.getCliente() != null && "20370146994".equals(c.getCliente().getNumeroDocumento()))
                .findFirst()
                .orElseThrow();

        byte[] contenidoOriginal = "%PDF-1.4\n%Contenido Integracion TransAduanas\n%%EOF".getBytes(StandardCharsets.UTF_8);
        String boundary = "----TransAduanasBoundary" + nextSeq();
        byte[] multipartBody = buildMultipartBody(
                boundary,
                "guia-integracion.pdf",
                contenidoOriginal,
                "COTIZACION",
                String.valueOf(cotCamposol.getIdCotizacion())
        );

        HttpRequest uploadReq = HttpRequest.newBuilder(URI.create(baseUrl() + "/api/v1/documentos/upload"))
                .header("Authorization", "Bearer " + portalCamposol)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(multipartBody))
                .build();

        HttpResponse<String> uploadRes = http.send(uploadReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(201, uploadRes.statusCode(), uploadRes.body());

        JsonNode docNode = parseJson(uploadRes.body()).path("data").get(0);
        int idDocumento = docNode.path("idDocumento").asInt();
        String nombreArchivoGuardado = docNode.path("nombreAlmacenado").asString();
        assertFalse(nombreArchivoGuardado.isBlank());
        try (var paths = Files.walk(SHARED_STORAGE_DIR)) {
            assertTrue(paths.anyMatch(p -> Files.isRegularFile(p) && p.getFileName().toString().equals(nombreArchivoGuardado)));
        }

        // Descarga autorizada por el propietario B2B
        HttpResponse<byte[]> descargaPropia = callBytes("GET", "/api/v1/documentos/" + idDocumento + "/descargar", portalCamposol);
        assertEquals(200, descargaPropia.statusCode());
        assertArrayEquals(contenidoOriginal, descargaPropia.body());

        // Intento de descarga por OTRO cliente B2B -> 403 Forbidden
        HttpResponse<byte[]> descargaAjena = callBytes("GET", "/api/v1/documentos/" + idDocumento + "/descargar", portalLg);
        assertEquals(403, descargaAjena.statusCode());
    }

    @Test
    @DisplayName("PI-18: Endpoints reales de Proforma PDF y Factura PDF responden %PDF- con cabeceras de seguridad")
    void endpointsPdfPortalYFacturas_generanPdfValidoConCabeceras() throws Exception {
        String portalCamposol = loginPortal("20370146994", "Password123!");
        String adminToken = loginInterno("admin", "Password123!");

        Cotizacion cotCamposol = cotizacionRepository.findAll().stream()
                .filter(c -> c.getCliente() != null && "20370146994".equals(c.getCliente().getNumeroDocumento()))
                .findFirst()
                .orElseThrow();

        // 1. Descarga de Proforma PDF en Portal B2B
        HttpResponse<byte[]> proformaRes = callBytes(
                "GET",
                "/api/v1/portal/cotizaciones/" + cotCamposol.getIdCotizacion() + "/pdf?download=true",
                portalCamposol
        );
        assertEquals(200, proformaRes.statusCode());
        assertTrue(proformaRes.headers().firstValue("Content-Type").orElse("").contains("application/pdf"));
        assertTrue(proformaRes.headers().firstValue("Content-Disposition").orElse("").contains("attachment"));
        assertTrue(proformaRes.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
        assertTrue(new String(proformaRes.body(), 0, Math.min(5, proformaRes.body().length), StandardCharsets.US_ASCII)
                .startsWith("%PDF-"));

        // 2. Asegurar al menos una factura emitida sobre un abono existente y descargar su PDF
        HttpResponse<String> anticiposRes = call("GET", "/api/v1/portal/pagos/anticipos", null, portalCamposol);
        assertEquals(200, anticiposRes.statusCode(), anticiposRes.body());
        JsonNode primerPago = parseJson(anticiposRes.body()).path("data").get(0);
        int idPago = primerPago.path("idPago").asInt();

        var existente = comprobanteFacturaRepository.findFirstByPagoCotizacion_IdPagoAndEstadoOrderByIdComprobanteDesc(
                idPago, "EMITIDA");
        int idComprobante;
        if (existente.isPresent()) {
            idComprobante = existente.get().getIdComprobante();
        } else {
            HttpResponse<String> emitirRes = call("POST", "/api/v1/finanzas/facturas/emitir-abono/" + idPago,
                    null, adminToken);
            assertTrue(emitirRes.statusCode() == 200 || emitirRes.statusCode() == 201, emitirRes.body());
            idComprobante = parseJson(emitirRes.body()).path("data").path("idComprobante").asInt();
        }

        HttpResponse<byte[]> facturaPdfRes = callBytes(
                "GET",
                "/api/v1/finanzas/facturas/" + idComprobante + "/pdf",
                adminToken
        );
        assertEquals(200, facturaPdfRes.statusCode());
        assertTrue(facturaPdfRes.headers().firstValue("Content-Type").orElse("").contains("application/pdf"));
        assertTrue(new String(facturaPdfRes.body(), 0, Math.min(5, facturaPdfRes.body().length), StandardCharsets.US_ASCII)
                .startsWith("%PDF-"));
    }
}
