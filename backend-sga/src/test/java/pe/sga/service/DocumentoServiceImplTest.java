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
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import pe.sga.dto.response.DocumentoResponseDTO;
import pe.sga.entity.Cliente;
import pe.sga.entity.Cotizacion;
import pe.sga.entity.CotizacionPago;
import pe.sga.entity.DocumentoAdjunto;
import pe.sga.entity.Expediente;
import pe.sga.entity.LiquidacionFinanciera;
import pe.sga.entity.Usuario;
import pe.sga.entity.enums.CategoriaDocumento;
import pe.sga.entity.enums.EntidadDocumento;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.ClienteRepository;
import pe.sga.repository.CotizacionPagoRepository;
import pe.sga.repository.CotizacionRepository;
import pe.sga.repository.ExpedienteRepository;
import pe.sga.repository.IDocumentoAdjuntoRepository;
import pe.sga.repository.LiquidacionFinancieraRepository;
import pe.sga.repository.UsuarioRepository;
import pe.sga.service.impl.CatalogoResolucionService;
import pe.sga.service.impl.DocumentoServiceImpl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de DocumentoServiceImpl")
class DocumentoServiceImplTest {

    @Mock
    private IDocumentoAdjuntoRepository documentoRepository;
    @Mock
    private IStorageService storageService;
    @Mock
    private CotizacionRepository cotizacionRepository;
    @Mock
    private ExpedienteRepository expedienteRepository;
    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private CotizacionPagoRepository cotizacionPagoRepository;
    @Mock
    private LiquidacionFinancieraRepository liquidacionFinancieraRepository;
    @Mock
    private IAuditoriaService auditoriaService;
    @Mock
    private CatalogoResolucionService catalogoResolucionService;

    @InjectMocks
    private DocumentoServiceImpl documentoService;

    private Usuario usuarioComercial;
    private Usuario otroComercial;
    private Usuario usuarioAdmin;
    private Cliente cliente;
    private Cotizacion cotizacion;
    private Expediente expediente;

    @BeforeEach
    void setUp() {
        documentoService.setAuditoriaService(auditoriaService);
        documentoService.setCatalogoResolucionService(catalogoResolucionService);

        usuarioComercial = Usuario.builder()
                .idUsuario(10)
                .username("comercial1")
                .nombres("Mario")
                .apellidos("Gomez")
                .rol(RolUsuario.AGENTE_COMERCIAL)
                .estadoActivo(true)
                .build();

        otroComercial = Usuario.builder()
                .idUsuario(20)
                .username("comercial2")
                .nombres("Lucia")
                .apellidos("Diaz")
                .rol(RolUsuario.AGENTE_COMERCIAL)
                .estadoActivo(true)
                .build();

        usuarioAdmin = Usuario.builder()
                .idUsuario(1)
                .username("admin")
                .nombres("Admin")
                .apellidos("TI")
                .rol(RolUsuario.ADMINISTRADOR_TI)
                .estadoActivo(true)
                .build();

        cliente = Cliente.builder()
                .idCliente(5)
                .numeroDocumento("20123456789")
                .razonSocial("Importadora Lima S.A.C.")
                .build();

        cotizacion = Cotizacion.builder()
                .idCotizacion(100)
                .codigoCotizacion("COT-2026-0001")
                .cliente(cliente)
                .usuarioComercial(usuarioComercial)
                .fechaEmision(LocalDate.of(2026, 4, 10))
                .build();

        expediente = Expediente.builder()
                .idExpediente(200)
                .codigoExpediente("EXP-2026-0015")
                .cliente(cliente)
                .cotizacion(cotizacion)
                .fechaApertura(LocalDateTime.of(2026, 5, 1, 9, 0))
                .build();
    }

    @Test
    @DisplayName("subirDocumentos para cotización almacena archivo en subdirectorio de cotización y registra auditoría")
    void subirDocumentos_entidadCotizacion_guardaMetadatosYEnriquece() {
        MockMultipartFile file = new MockMultipartFile(
                "files", "Factura_Comercial.PDF", "application/pdf", "contenido-pdf".getBytes());
        MockMultipartFile emptyFile = new MockMultipartFile(
                "files", "vacio.pdf", "application/pdf", new byte[0]);

        when(usuarioRepository.findById(10)).thenReturn(Optional.of(usuarioComercial));
        when(cotizacionRepository.findById(100)).thenReturn(Optional.of(cotizacion));
        when(storageService.store(eq(file), eq("cotizaciones/2026/COT-2026-0001")))
                .thenReturn("cotizaciones/2026/COT-2026-0001/uuid_Factura_Comercial.PDF");
        when(documentoRepository.save(any(DocumentoAdjunto.class))).thenAnswer(inv -> {
            DocumentoAdjunto doc = inv.getArgument(0);
            doc.setIdDocumento(501);
            return doc;
        });

        List<DocumentoResponseDTO> resultados = documentoService.subirDocumentos(
                Arrays.asList(file, null, emptyFile),
                CategoriaDocumento.FACTURA,
                "Factura comercial adjunta",
                EntidadDocumento.COTIZACION,
                100,
                10
        );

        assertThat(resultados).hasSize(1);
        DocumentoResponseDTO res = resultados.get(0);
        assertThat(res.getIdDocumento()).isEqualTo(501);
        assertThat(res.getNombreOriginal()).isEqualTo("Factura_Comercial.PDF");
        assertThat(res.getNombreAlmacenado()).isEqualTo("uuid_Factura_Comercial.PDF");
        assertThat(res.getExtension()).isEqualTo("pdf");
        assertThat(res.getIdCotizacion()).isEqualTo(100);
        assertThat(res.getIdCliente()).isEqualTo(5);

        verify(catalogoResolucionService).enriquecerDocumento(any(DocumentoAdjunto.class));
        verify(auditoriaService).registrar(eq("DOCUMENTOS"), eq("SUBIR_DOCUMENTO"), eq("DOCUMENTO_ADJUNTO"),
                eq("501"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("subirDocumentos para expediente usa carpeta expedientes y categoría")
    void subirDocumentos_entidadExpediente_usaSubdirectorioExpediente() {
        MockMultipartFile file = new MockMultipartFile(
                "files", "packing.xlsx", "application/vnd.ms-excel", "excel".getBytes());

        when(usuarioRepository.findFirstByOrderByIdUsuarioAsc()).thenReturn(Optional.of(usuarioAdmin));
        when(expedienteRepository.findById(200)).thenReturn(Optional.of(expediente));
        when(storageService.store(eq(file), eq("expedientes/2026/EXP-2026-0015/packing_list")))
                .thenReturn("expedientes/2026/EXP-2026-0015/packing_list/stored.xlsx");
        when(documentoRepository.save(any(DocumentoAdjunto.class))).thenAnswer(inv -> {
            DocumentoAdjunto d = inv.getArgument(0);
            d.setIdDocumento(502);
            return d;
        });

        List<DocumentoResponseDTO> resultados = documentoService.subirDocumentos(
                List.of(file),
                CategoriaDocumento.PACKING_LIST,
                "Packing list",
                EntidadDocumento.EXPEDIENTE,
                200,
                null
        );

        assertThat(resultados).hasSize(1);
        assertThat(resultados.get(0).getIdExpediente()).isEqualTo(200);
        assertThat(resultados.get(0).getCodigoExpediente()).isEqualTo("EXP-2026-0015");
        verify(storageService).store(file, "expedientes/2026/EXP-2026-0015/packing_list");
    }

    @Test
    @DisplayName("subirDocumentos de cliente con descripción de voucher guarda en subdirectorio pagos")
    void subirDocumentos_clienteConDescripcionVoucher_usaSubdirectorioPagos() {
        MockMultipartFile file = new MockMultipartFile(
                "files", "voucher.png", "image/png", "img".getBytes());
        LocalDate hoy = LocalDate.now();
        String expectedSubpath = String.format("pagos/%d/%02d/20123456789", hoy.getYear(), hoy.getMonthValue());

        when(usuarioRepository.findById(1)).thenReturn(Optional.of(usuarioAdmin));
        when(clienteRepository.findById(5)).thenReturn(Optional.of(cliente));
        when(storageService.store(eq(file), eq(expectedSubpath))).thenReturn(expectedSubpath + "/voucher.png");
        when(documentoRepository.save(any(DocumentoAdjunto.class))).thenAnswer(inv -> {
            DocumentoAdjunto d = inv.getArgument(0);
            d.setIdDocumento(503);
            return d;
        });

        List<DocumentoResponseDTO> resultados = documentoService.subirDocumentos(
                List.of(file), null, "Voucher de abono inicial", EntidadDocumento.CLIENTE, 5, 1);

        assertThat(resultados).hasSize(1);
        assertThat(resultados.get(0).getCategoria()).isEqualTo(CategoriaDocumento.GENERAL);
        verify(storageService).store(file, expectedSubpath);
    }

    @Test
    @DisplayName("subirDocumentos sin usuario registrado en sistema lanza ResourceNotFoundException")
    void subirDocumentos_sinUsuarioSistema_lanzaResourceNotFoundException() {
        when(usuarioRepository.findFirstByOrderByIdUsuarioAsc()).thenReturn(Optional.empty());

        assertThatThrownBy(() -> documentoService.subirDocumentos(
                List.of(), CategoriaDocumento.GENERAL, null, null, null, null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("subirDocumentos para entidad inexistente lanza ResourceNotFoundException")
    void subirDocumentos_cotizacionInexistente_lanzaResourceNotFoundException() {
        when(usuarioRepository.findById(1)).thenReturn(Optional.of(usuarioAdmin));
        when(cotizacionRepository.findById(999)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> documentoService.subirDocumentos(
                List.of(), CategoriaDocumento.FACTURA, null, EntidadDocumento.COTIZACION, 999, 1))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("999");
    }

    @Test
    @DisplayName("descargarArchivo utiliza rutaAlmacenamiento o nombreAlmacenado como respaldo")
    void descargarArchivo_rutaPresenteOEnBlanco_cargaRecursoCorrecto() {
        DocumentoAdjunto docConRuta = DocumentoAdjunto.builder()
                .idDocumento(1)
                .nombreAlmacenado("abc.pdf")
                .rutaAlmacenamiento("cotizaciones/2026/COT-1/abc.pdf")
                .build();
        DocumentoAdjunto docSinRuta = DocumentoAdjunto.builder()
                .idDocumento(2)
                .nombreAlmacenado("solo-nombre.pdf")
                .rutaAlmacenamiento("   ")
                .build();
        Resource recurso = new ByteArrayResource("ok".getBytes());

        when(documentoRepository.findByIdDocumentoAndActivoTrue(1)).thenReturn(Optional.of(docConRuta));
        when(documentoRepository.findByIdDocumentoAndActivoTrue(2)).thenReturn(Optional.of(docSinRuta));
        when(storageService.loadAsResource(anyString())).thenReturn(recurso);

        Resource res1 = documentoService.descargarArchivo(1);
        Resource res2 = documentoService.descargarArchivo(2);

        assertThat(res1).isSameAs(recurso);
        assertThat(res2).isSameAs(recurso);
        verify(storageService).loadAsResource("cotizaciones/2026/COT-1/abc.pdf");
        verify(storageService).loadAsResource("solo-nombre.pdf");
    }

    @Test
    @DisplayName("obtenerEntidad cuando el documento no existe o está inactivo lanza ResourceNotFoundException")
    void obtenerEntidad_noEncontrado_lanzaResourceNotFoundException() {
        when(documentoRepository.findByIdDocumentoAndActivoTrue(77)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> documentoService.obtenerEntidad(77))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("77");
    }

    @Test
    @DisplayName("eliminar realiza borrado lógico marcando activo en false y registra auditoría")
    void eliminar_documentoActivo_marcaActivoFalse() {
        DocumentoAdjunto doc = DocumentoAdjunto.builder()
                .idDocumento(15)
                .nombreOriginal("bl.pdf")
                .activo(true)
                .build();
        when(documentoRepository.findByIdDocumentoAndActivoTrue(15)).thenReturn(Optional.of(doc));

        documentoService.eliminar(15);

        ArgumentCaptor<DocumentoAdjunto> captor = ArgumentCaptor.forClass(DocumentoAdjunto.class);
        verify(documentoRepository).save(captor.capture());
        assertThat(captor.getValue().getActivo()).isFalse();
        verify(auditoriaService).registrar(eq("DOCUMENTOS"), eq("ELIMINAR_DOCUMENTO"), eq("DOCUMENTO_ADJUNTO"),
                eq("15"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("listar filtra por entidad y categoría correctamente")
    void listar_porClienteYCategoria_filtraResultados() {
        DocumentoAdjunto d1 = DocumentoAdjunto.builder()
                .idDocumento(1).nombreOriginal("f1.pdf").categoria(CategoriaDocumento.FACTURA).build();
        DocumentoAdjunto d2 = DocumentoAdjunto.builder()
                .idDocumento(2).nombreOriginal("g1.pdf").categoria(CategoriaDocumento.GENERAL).build();

        when(documentoRepository.findByClienteIdClienteAndActivoTrueOrderByFechaCreacionDesc(5))
                .thenReturn(List.of(d1, d2));

        List<DocumentoResponseDTO> resultado = documentoService.listar(
                null, null, null, 5, CategoriaDocumento.FACTURA);

        assertThat(resultado).hasSize(1);
        assertThat(resultado.get(0).getIdDocumento()).isEqualTo(1);
    }

    @Test
    @DisplayName("listarParaUsuario como AGENTE_COMERCIAL filtra cotizaciones de otros asesores")
    void listarParaUsuario_agenteComercial_excluyeDocumentosDeOtroAsesor() {
        Cotizacion cotPropia = Cotizacion.builder().idCotizacion(10).usuarioComercial(usuarioComercial).build();
        Cotizacion cotAjena = Cotizacion.builder().idCotizacion(11).usuarioComercial(otroComercial).build();
        Cotizacion cotSinAsignar = Cotizacion.builder().idCotizacion(12).usuarioComercial(null).build();

        DocumentoAdjunto dPropio = DocumentoAdjunto.builder().idDocumento(1).cotizacion(cotPropia).build();
        DocumentoAdjunto dAjeno = DocumentoAdjunto.builder().idDocumento(2).cotizacion(cotAjena).build();
        DocumentoAdjunto dSinAsignar = DocumentoAdjunto.builder().idDocumento(3).cotizacion(cotSinAsignar).build();
        DocumentoAdjunto dGeneral = DocumentoAdjunto.builder().idDocumento(4).cotizacion(null).build();

        when(documentoRepository.findByActivoTrueOrderByFechaCreacionDesc())
                .thenReturn(List.of(dPropio, dAjeno, dSinAsignar, dGeneral));

        List<DocumentoResponseDTO> resultado = documentoService.listarParaUsuario(
                usuarioComercial, null, null, null, null, null);

        assertThat(resultado).extracting(DocumentoResponseDTO::getIdDocumento)
                .containsExactly(1, 3, 4);
    }

    @Test
    @DisplayName("listarParaUsuario como AGENTE_COMERCIAL sobre cotización ajena lanza AccessDeniedException")
    void listarParaUsuario_agenteComercialConIdCotizacionAjena_lanzaAccessDeniedException() {
        Cotizacion cotAjena = Cotizacion.builder().idCotizacion(11).usuarioComercial(otroComercial).build();
        when(cotizacionRepository.findById(11)).thenReturn(Optional.of(cotAjena));

        assertThatThrownBy(() -> documentoService.listarParaUsuario(
                usuarioComercial, EntidadDocumento.COTIZACION, 11, null, null, null))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("validarPropiedadEntidadCliente valida pertenencia para COTIZACION, EXPEDIENTE, CLIENTE y rechaza ajenos")
    void validarPropiedadEntidadCliente_variosEscenarios_validaCorrectamente() {
        when(cotizacionRepository.findById(100)).thenReturn(Optional.of(cotizacion));
        when(expedienteRepository.findById(200)).thenReturn(Optional.of(expediente));

        assertThatCode(() -> documentoService.validarPropiedadEntidadCliente(5, EntidadDocumento.COTIZACION, 100))
                .doesNotThrowAnyException();
        assertThatCode(() -> documentoService.validarPropiedadEntidadCliente(5, EntidadDocumento.EXPEDIENTE, 200))
                .doesNotThrowAnyException();
        assertThatCode(() -> documentoService.validarPropiedadEntidadCliente(5, EntidadDocumento.CLIENTE, 5))
                .doesNotThrowAnyException();

        assertThatThrownBy(() -> documentoService.validarPropiedadEntidadCliente(99, EntidadDocumento.COTIZACION, 100))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> documentoService.validarPropiedadEntidadCliente(99, EntidadDocumento.EXPEDIENTE, 200))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> documentoService.validarPropiedadEntidadCliente(99, EntidadDocumento.CLIENTE, 5))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> documentoService.validarPropiedadEntidadCliente(5, EntidadDocumento.GENERAL, 1))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> documentoService.validarPropiedadEntidadCliente(null, EntidadDocumento.CLIENTE, 5))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("validarPropiedadConsultaCliente exige cotización o expediente y valida propiedad")
    void validarPropiedadConsultaCliente_sinEntidadOClienteAjeno_lanzaAccessDeniedException() {
        when(cotizacionRepository.findById(100)).thenReturn(Optional.of(cotizacion));

        assertThatCode(() -> documentoService.validarPropiedadConsultaCliente(5, 100, null, 5))
                .doesNotThrowAnyException();

        assertThatThrownBy(() -> documentoService.validarPropiedadConsultaCliente(null, 100, null, 5))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> documentoService.validarPropiedadConsultaCliente(5, null, null, 5))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> documentoService.validarPropiedadConsultaCliente(5, 100, null, 99))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> documentoService.validarPropiedadConsultaCliente(99, 100, null, null))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("validarPropiedadDocumentoCliente permite documentos directos, de pago o de liquidación del cliente")
    void validarPropiedadDocumentoCliente_porPagoOLiquidacionOAjenos_validaPropiedad() {
        DocumentoAdjunto docPago = DocumentoAdjunto.builder().idDocumento(800).build();
        DocumentoAdjunto docFactura = DocumentoAdjunto.builder().idDocumento(801).build();
        DocumentoAdjunto docAjeno = DocumentoAdjunto.builder().idDocumento(999).build();

        CotizacionPago pagoCliente = CotizacionPago.builder().idPago(1).documentoComprobante(docPago).build();
        LiquidacionFinanciera liqCliente = LiquidacionFinanciera.builder().idLiquidacion(2).documentoFactura(docFactura).build();

        when(cotizacionPagoRepository.findByCotizacion_Cliente_IdClienteOrderByFechaRegistroDesc(5))
                .thenReturn(List.of(pagoCliente));
        when(liquidacionFinancieraRepository.findByExpediente_Cliente_IdCliente(5))
                .thenReturn(List.of(liqCliente));

        assertThatCode(() -> documentoService.validarPropiedadDocumentoCliente(5, docPago))
                .doesNotThrowAnyException();
        assertThatCode(() -> documentoService.validarPropiedadDocumentoCliente(5, docFactura))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> documentoService.validarPropiedadDocumentoCliente(5, docAjeno))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> documentoService.validarPropiedadDocumentoCliente(5, null))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("validarAccesoDocumentoComercial respeta flag permitirSinAsignar y rol")
    void validarAccesoDocumentoComercial_sinAsignar_dependeDePermitirSinAsignar() {
        Cotizacion sinAsesor = Cotizacion.builder().idCotizacion(50).usuarioComercial(null).build();
        DocumentoAdjunto docSinAsesor = DocumentoAdjunto.builder().idDocumento(10).cotizacion(sinAsesor).build();

        assertThatCode(() -> documentoService.validarAccesoDocumentoComercial(usuarioComercial, docSinAsesor, true))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> documentoService.validarAccesoDocumentoComercial(usuarioComercial, docSinAsesor, false))
                .isInstanceOf(AccessDeniedException.class);
        assertThatCode(() -> documentoService.validarAccesoDocumentoComercial(usuarioAdmin, docSinAsesor, false))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("subirDocumentos rechaza extensiones peligrosas, sin extensión y doble extensión peligrosa con BadRequestException")
    void subirDocumentos_extensionPeligrosaHtmlOSvg_lanzaBadRequest() {
        when(usuarioRepository.findById(1)).thenReturn(Optional.of(usuarioAdmin));

        List<MockMultipartFile> archivosPeligrosos = List.of(
                new MockMultipartFile("files", "xss.html", "text/html", "<html><script>alert(1)</script></html>".getBytes()),
                new MockMultipartFile("files", "vector.svg", "image/svg+xml", "<svg onload='alert(1)'/>".getBytes()),
                new MockMultipartFile("files", "script.js", "application/javascript", "alert(1)".getBytes()),
                new MockMultipartFile("files", "payload.exe", "application/octet-stream", "MZ".getBytes()),
                new MockMultipartFile("files", "sinextension", "application/octet-stream", "abc".getBytes()),
                new MockMultipartFile("files", "doble.html.pdf", "application/pdf", "%PDF-1.4".getBytes())
        );

        for (MockMultipartFile peligroso : archivosPeligrosos) {
            assertThatThrownBy(() -> documentoService.subirDocumentos(
                    List.of(peligroso), CategoriaDocumento.GENERAL, "Test", EntidadDocumento.GENERAL, null, 1))
                    .isInstanceOf(BadRequestException.class);
        }
        verify(storageService, never()).store(any(), anyString());
    }

    @Test
    @DisplayName("subirDocumentos normaliza formatoMime seguro a partir de la extensión permitida ignorando Content-Type falsificado")
    void subirDocumentos_mimeFalsificadoEnPdf_normalizaMimeSeguro() {
        when(usuarioRepository.findById(1)).thenReturn(Optional.of(usuarioAdmin));
        when(storageService.store(any(), anyString())).thenAnswer(inv -> {
            MockMultipartFile f = inv.getArgument(0);
            return "general/2026/01/" + f.getOriginalFilename();
        });
        when(documentoRepository.save(any(DocumentoAdjunto.class))).thenAnswer(inv -> {
            DocumentoAdjunto d = inv.getArgument(0);
            d.setIdDocumento(700);
            return d;
        });

        java.util.Map<String, String> casos = java.util.Map.ofEntries(
                java.util.Map.entry("doc.PDF", "application/pdf"),
                java.util.Map.entry("img.png", "image/png"),
                java.util.Map.entry("foto.jpg", "image/jpeg"),
                java.util.Map.entry("foto.jpeg", "image/jpeg"),
                java.util.Map.entry("foto.webp", "image/webp"),
                java.util.Map.entry("archivo.doc", "application/msword"),
                java.util.Map.entry("archivo.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
                java.util.Map.entry("hoja.xls", "application/vnd.ms-excel"),
                java.util.Map.entry("hoja.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
                java.util.Map.entry("datos.csv", "text/csv"),
                java.util.Map.entry("nota.txt", "text/plain")
        );

        for (var entry : casos.entrySet()) {
            MockMultipartFile spoofed = new MockMultipartFile(
                    "files", entry.getKey(), "text/html", "contenido-valido".getBytes());

            List<DocumentoResponseDTO> res = documentoService.subirDocumentos(
                    List.of(spoofed), CategoriaDocumento.GENERAL, "Test", EntidadDocumento.GENERAL, null, 1);

            assertThat(res).hasSize(1);
            assertThat(res.get(0).getFormatoMime()).isEqualTo(entry.getValue());
        }
    }

    @Test
    @DisplayName("subirDocumentos rechaza extensiones permitidas cuyo contenido inicia con cabeceras activas HTML/SVG/Script/XML")
    void subirDocumentos_extensionPermitidaConCabeceraActiva_lanzaBadRequest() {
        when(usuarioRepository.findById(1)).thenReturn(Optional.of(usuarioAdmin));

        List<MockMultipartFile> archivosPoliglota = List.of(
                new MockMultipartFile("files", "comprobante.pdf", "application/pdf",
                        "<script>alert(1)</script>".getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                new MockMultipartFile("files", "voucher.png", "image/png",
                        "  \uFEFF<svg onload='alert(1)'></svg>".getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                new MockMultipartFile("files", "respaldo.pdf", "application/pdf",
                        "<!doctype html><html><body>xss</body></html>".getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                new MockMultipartFile("files", "imagen.jpg", "image/jpeg",
                        "<html><head></head></html>".getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                new MockMultipartFile("files", "foto.webp", "image/webp",
                        "<?xml version=\"1.0\"?><svg/>".getBytes(java.nio.charset.StandardCharsets.UTF_8))
        );

        for (MockMultipartFile archivo : archivosPoliglota) {
            assertThatThrownBy(() -> documentoService.subirDocumentos(
                    List.of(archivo), CategoriaDocumento.GENERAL, "Test", EntidadDocumento.GENERAL, null, 1))
                    .isInstanceOf(BadRequestException.class);
        }

        verify(storageService, never()).store(any(), anyString());
        verify(documentoRepository, never()).save(any());
    }
}
