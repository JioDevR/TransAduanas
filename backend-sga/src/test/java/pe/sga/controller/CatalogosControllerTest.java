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
import pe.sga.dto.request.CatalogoMercanciaRequestDTO;
import pe.sga.dto.request.CatalogoPuertoDTO;
import pe.sga.dto.request.CatalogoTipoCargaDTO;
import pe.sga.dto.request.SedeCreateDTO;
import pe.sga.dto.request.SedeUpdateDTO;
import pe.sga.dto.response.*;
import pe.sga.entity.*;
import pe.sga.repository.*;
import pe.sga.service.*;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de Catálogos, Sedes y Roles")
class CatalogosControllerTest {

    @Mock private CatalogoBancoRepository bancoRepository;
    @Mock private CatalogoCuentaRecaudadoraRepository cuentaRecaudadoraRepository;
    @Mock private CatalogoMetodoPagoRepository metodoPagoRepository;
    @Mock private CatalogoCategoriaMercanciaRepository categoriaMercanciaRepository;
    @Mock private CatalogoEntidadReguladoraRepository entidadReguladoraRepository;
    @Mock private CatalogoMotivoObservacionRepository motivoObservacionRepository;
    @Mock private CatalogoCategoriaDocumentoRepository categoriaDocumentoRepository;
    @Mock private CatalogoDepartamentoRepository departamentoRepository;
    @Mock private CatalogoProvinciaRepository provinciaRepository;

    @Mock private ICatalogoMercanciaService mercanciaService;
    @Mock private ICatalogoPuertoService puertoService;
    @Mock private ICatalogoTipoCargaService tipoCargaService;
    @Mock private ISedeService sedeService;
    @Mock private IRolService rolService;
    @Mock private IReporteJasperService reporteJasperService;

    private CatalogoGeneralController catalogoGeneralController;
    private CatalogoMercanciaController mercanciaController;
    private CatalogoPuertoController puertoController;
    private CatalogoTipoCargaController tipoCargaController;
    private SedeController sedeController;
    private RolController rolController;

    @BeforeEach
    void setUp() {
        catalogoGeneralController = new CatalogoGeneralController(
                bancoRepository,
                cuentaRecaudadoraRepository,
                metodoPagoRepository,
                categoriaMercanciaRepository,
                entidadReguladoraRepository,
                motivoObservacionRepository,
                categoriaDocumentoRepository,
                departamentoRepository,
                provinciaRepository
        );
        mercanciaController = new CatalogoMercanciaController(mercanciaService, reporteJasperService);
        puertoController = new CatalogoPuertoController(puertoService, reporteJasperService);
        tipoCargaController = new CatalogoTipoCargaController(tipoCargaService, reporteJasperService);
        sedeController = new SedeController(sedeService, reporteJasperService);
        rolController = new RolController(rolService);
    }

    @Nested
    @DisplayName("CatalogoGeneralController")
    class CatalogoGeneralEndpoints {

        @Test
        @DisplayName("listarBancos debe consultar por uso ORIGEN, DESTINO o todos activos")
        void listarBancos() {
            List<CatalogoBanco> origen = List.of(CatalogoBanco.builder().codigo("BCP").build());
            List<CatalogoBanco> destino = List.of(CatalogoBanco.builder().codigo("BBVA").build());
            List<CatalogoBanco> todos = List.of(new CatalogoBanco());

            when(bancoRepository.findByEstadoAndAplicaOrigenTrueOrderByIdBancoAsc("ACTIVO")).thenReturn(origen);
            when(bancoRepository.findByEstadoAndAplicaDestinoTrueOrderByIdBancoAsc("ACTIVO")).thenReturn(destino);
            when(bancoRepository.findByEstadoOrderByIdBancoAsc("ACTIVO")).thenReturn(todos);

            assertSame(origen, catalogoGeneralController.listarBancos("origen").getBody().getData());
            assertSame(destino, catalogoGeneralController.listarBancos("DESTINO").getBody().getData());
            assertSame(todos, catalogoGeneralController.listarBancos(null).getBody().getData());
        }

        @Test
        @DisplayName("listarCuentasRecaudadoras debe filtrar por uso y moneda y mapear campos correctamente")
        void listarCuentasRecaudadoras() {
            CatalogoBanco banco = CatalogoBanco.builder().codigo("BCP").nombre("Banco de Crédito").build();
            CatalogoCuentaRecaudadora cUsd = CatalogoCuentaRecaudadora.builder()
                    .idCuenta(1).codigo("CTA-USD").nombre("Cuenta USD").moneda("USD")
                    .numeroCuenta("191-001").cci("002191001").banco(banco)
                    .aplicaPortalB2b(true).aplicaSga(true).build();
            CatalogoCuentaRecaudadora cPen = CatalogoCuentaRecaudadora.builder()
                    .idCuenta(2).codigo("CTA-PEN").nombre("Cuenta PEN").moneda("PEN")
                    .numeroCuenta("191-002").cci("002191002").banco(null)
                    .aplicaPortalB2b(true).aplicaSga(false).build();

            when(cuentaRecaudadoraRepository.findByEstadoAndAplicaPortalB2bTrueOrderByIdCuentaAsc("ACTIVO"))
                    .thenReturn(List.of(cUsd, cPen));
            when(cuentaRecaudadoraRepository.findByEstadoAndAplicaSgaTrueOrderByIdCuentaAsc("ACTIVO"))
                    .thenReturn(List.of(cUsd));
            when(cuentaRecaudadoraRepository.findByEstadoOrderByIdCuentaAsc("ACTIVO"))
                    .thenReturn(List.of(cUsd, cPen));

            List<Map<String, Object>> b2bUsd = catalogoGeneralController.listarCuentasRecaudadoras("B2B", "usd").getBody().getData();
            assertEquals(1, b2bUsd.size());
            assertEquals("CTA-USD", b2bUsd.get(0).get("codigo"));
            assertEquals("BCP", b2bUsd.get(0).get("bancoCodigo"));
            assertEquals("Banco de Crédito", b2bUsd.get(0).get("banco"));

            List<Map<String, Object>> sgaAll = catalogoGeneralController.listarCuentasRecaudadoras("SGA", " ").getBody().getData();
            assertEquals(1, sgaAll.size());

            List<Map<String, Object>> allNoCurrencyFilter = catalogoGeneralController.listarCuentasRecaudadoras(null, null).getBody().getData();
            assertEquals(2, allNoCurrencyFilter.size());
            assertNull(allNoCurrencyFilter.get(1).get("bancoCodigo"));
            assertNull(allNoCurrencyFilter.get(1).get("banco"));
        }

        @Test
        @DisplayName("listarMetodosPago debe consultar según uso COTIZACION, LIQUIDACION, B2B o general")
        void listarMetodosPago() {
            List<CatalogoMetodoPago> cot = List.of(new CatalogoMetodoPago());
            List<CatalogoMetodoPago> liq = List.of(new CatalogoMetodoPago());
            List<CatalogoMetodoPago> b2b = List.of(new CatalogoMetodoPago());
            List<CatalogoMetodoPago> all = List.of(new CatalogoMetodoPago());

            when(metodoPagoRepository.findByEstadoAndAplicaCotizacionTrueOrderByIdMetodoPagoAsc("ACTIVO")).thenReturn(cot);
            when(metodoPagoRepository.findByEstadoAndAplicaLiquidacionTrueOrderByIdMetodoPagoAsc("ACTIVO")).thenReturn(liq);
            when(metodoPagoRepository.findByEstadoAndAplicaPortalB2bTrueOrderByIdMetodoPagoAsc("ACTIVO")).thenReturn(b2b);
            when(metodoPagoRepository.findByEstadoOrderByIdMetodoPagoAsc("ACTIVO")).thenReturn(all);

            assertSame(cot, catalogoGeneralController.listarMetodosPago("COTIZACION").getBody().getData());
            assertSame(liq, catalogoGeneralController.listarMetodosPago("LIQUIDACION").getBody().getData());
            assertSame(b2b, catalogoGeneralController.listarMetodosPago("B2B").getBody().getData());
            assertSame(all, catalogoGeneralController.listarMetodosPago("OTRO").getBody().getData());
        }

        @Test
        @DisplayName("listarCategoriasMercancia, entidadesReguladoras, motivosObservacion y categoriasDocumento")
        void listarCatalogosSimples() {
            List<CatalogoCategoriaMercancia> cats = List.of(new CatalogoCategoriaMercancia());
            List<CatalogoEntidadReguladora> ents = List.of(new CatalogoEntidadReguladora());
            List<CatalogoMotivoObservacion> motModulo = List.of(new CatalogoMotivoObservacion());
            List<CatalogoMotivoObservacion> motTodos = List.of(new CatalogoMotivoObservacion());
            List<CatalogoCategoriaDocumento> docs = List.of(new CatalogoCategoriaDocumento());

            when(categoriaMercanciaRepository.findByEstadoOrderByNombreAsc("ACTIVO")).thenReturn(cats);
            when(entidadReguladoraRepository.findByEstadoOrderBySiglaAsc("ACTIVO")).thenReturn(ents);
            when(motivoObservacionRepository.findByEstadoAndModuloIgnoreCaseOrderByIdMotivoAsc("ACTIVO", "pagos"))
                    .thenReturn(motModulo);
            when(motivoObservacionRepository.findByEstadoOrderByIdMotivoAsc("ACTIVO")).thenReturn(motTodos);
            when(categoriaDocumentoRepository.findByEstadoOrderByIdCategoriaDocumentoAsc("ACTIVO")).thenReturn(docs);

            assertSame(cats, catalogoGeneralController.listarCategoriasMercancia().getBody().getData());
            assertSame(ents, catalogoGeneralController.listarEntidadesReguladoras().getBody().getData());
            assertSame(motModulo, catalogoGeneralController.listarMotivosObservacion(" pagos ").getBody().getData());
            assertSame(motTodos, catalogoGeneralController.listarMotivosObservacion("  ").getBody().getData());
            assertSame(docs, catalogoGeneralController.listarCategoriasDocumento().getBody().getData());
        }

        @Test
        @DisplayName("listarUbigeo debe agrupar provincias por departamento y retornar lista vacía si no tiene provincias")
        void listarUbigeo() {
            CatalogoDepartamento lima = CatalogoDepartamento.builder().idDepartamento(15).nombre("Lima").build();
            CatalogoDepartamento cusco = CatalogoDepartamento.builder().idDepartamento(8).nombre("Cusco").build();
            CatalogoProvincia provLima = CatalogoProvincia.builder().idProvincia(1).departamento(lima).nombre("Lima").build();
            CatalogoProvincia provCallao = CatalogoProvincia.builder().idProvincia(2).departamento(lima).nombre("Huaral").build();
            CatalogoProvincia provSinDep = CatalogoProvincia.builder().idProvincia(3).departamento(null).nombre("Huérfana").build();

            when(departamentoRepository.findByEstadoOrderByNombreAsc("ACTIVO")).thenReturn(List.of(cusco, lima));
            when(provinciaRepository.findByEstadoOrderByIdProvinciaAsc("ACTIVO"))
                    .thenReturn(List.of(provLima, provCallao, provSinDep));

            List<Map<String, Object>> ubigeo = catalogoGeneralController.listarUbigeo().getBody().getData();

            assertEquals(2, ubigeo.size());
            assertEquals("Cusco", ubigeo.get(0).get("departamento"));
            assertEquals(List.of(), ubigeo.get(0).get("provincias"));
            assertEquals("Lima", ubigeo.get(1).get("departamento"));
            assertEquals(List.of("Lima", "Huaral"), ubigeo.get(1).get("provincias"));
        }
    }

    @Nested
    @DisplayName("CatalogoMercanciaController")
    class CatalogoMercanciaEndpoints {

        @Test
        @DisplayName("listar debe filtrar por categoría, soloActivos o listarTodos")
        void listarMercancias() {
            List<CatalogoMercanciaResponseDTO> cat = List.of(new CatalogoMercanciaResponseDTO());
            List<CatalogoMercanciaResponseDTO> act = List.of(new CatalogoMercanciaResponseDTO());
            List<CatalogoMercanciaResponseDTO> all = List.of(new CatalogoMercanciaResponseDTO());

            when(mercanciaService.listarPorCategoria("TEXTIL")).thenReturn(cat);
            when(mercanciaService.listarActivos()).thenReturn(act);
            when(mercanciaService.listarTodos()).thenReturn(all);

            assertSame(cat, mercanciaController.listar(false, " TEXTIL ").getBody().getData());
            assertSame(act, mercanciaController.listar(true, "  ").getBody().getData());
            assertSame(all, mercanciaController.listar(false, null).getBody().getData());
        }

        @Test
        @DisplayName("CRUD, búsqueda por código y exportarPdf deben retornar respuestas esperadas")
        void crudYExportarPdf() {
            CatalogoMercanciaResponseDTO dto = new CatalogoMercanciaResponseDTO();
            CatalogoMercanciaRequestDTO req = new CatalogoMercanciaRequestDTO();
            when(mercanciaService.buscarPorId(1)).thenReturn(dto);
            when(mercanciaService.buscarPorCodigo("8517")).thenReturn(dto);
            when(mercanciaService.crear(req)).thenReturn(dto);
            when(mercanciaService.actualizar(1, req)).thenReturn(dto);
            when(reporteJasperService.exportarMercanciasPdf()).thenReturn(new ByteArrayInputStream(new byte[]{1}));

            assertSame(dto, mercanciaController.buscarPorId(1).getBody().getData());
            assertSame(dto, mercanciaController.buscarPorCodigo("8517").getBody().getData());
            assertEquals(HttpStatus.CREATED, mercanciaController.crear(req).getStatusCode());
            assertSame(dto, mercanciaController.actualizar(1, req).getBody().getData());
            assertEquals(HttpStatus.OK, mercanciaController.eliminarPorEstado(1).getStatusCode());
            assertEquals(HttpStatus.OK, mercanciaController.reactivar(1).getStatusCode());
            verify(mercanciaService).eliminarPorEstado(1);
            verify(mercanciaService).reactivar(1);

            ResponseEntity<InputStreamResource> pdf = mercanciaController.exportarMercanciasPdf();
            assertEquals(HttpStatus.OK, pdf.getStatusCode());
            assertEquals(MediaType.APPLICATION_PDF, pdf.getHeaders().getContentType());
            assertEquals("inline; filename=reporte-subpartidas-arancelarias.pdf",
                    pdf.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
        }
    }

    @Nested
    @DisplayName("CatalogoPuertoController")
    class CatalogoPuertoEndpoints {

        @Test
        @DisplayName("listar debe discriminar entre soloActivos true y false")
        void listarPuertos() {
            List<CatalogoPuertoResponseDTO> activos = List.of(new CatalogoPuertoResponseDTO());
            List<CatalogoPuertoResponseDTO> todos = List.of(new CatalogoPuertoResponseDTO());
            when(puertoService.listarActivos()).thenReturn(activos);
            when(puertoService.listarTodos()).thenReturn(todos);

            assertSame(activos, puertoController.listar(true).getBody().getData());
            assertSame(todos, puertoController.listar(false).getBody().getData());
        }

        @Test
        @DisplayName("CRUD y exportarPuertosPdf deben delegar al servicio correctamente")
        void crudYExportarPdf() {
            CatalogoPuertoResponseDTO dto = new CatalogoPuertoResponseDTO();
            CatalogoPuertoDTO req = new CatalogoPuertoDTO();
            when(puertoService.buscarPorId(2)).thenReturn(dto);
            when(puertoService.crear(req)).thenReturn(dto);
            when(puertoService.actualizar(2, req)).thenReturn(dto);
            when(reporteJasperService.exportarPuertosPdf()).thenReturn(new ByteArrayInputStream(new byte[]{1}));

            assertSame(dto, puertoController.buscarPorId(2).getBody().getData());
            assertEquals(HttpStatus.CREATED, puertoController.crear(req).getStatusCode());
            assertSame(dto, puertoController.actualizar(2, req).getBody().getData());
            assertEquals(HttpStatus.OK, puertoController.eliminarPorEstado(2).getStatusCode());
            assertEquals(HttpStatus.OK, puertoController.reactivar(2).getStatusCode());
            verify(puertoService).eliminarPorEstado(2);
            verify(puertoService).reactivar(2);

            ResponseEntity<InputStreamResource> pdf = puertoController.exportarPuertosPdf();
            assertEquals(MediaType.APPLICATION_PDF, pdf.getHeaders().getContentType());
            assertEquals("inline; filename=reporte-puertos-aduaneros.pdf",
                    pdf.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
        }
    }

    @Nested
    @DisplayName("CatalogoTipoCargaController")
    class CatalogoTipoCargaEndpoints {

        @Test
        @DisplayName("listar debe discriminar entre soloActivos true y false")
        void listarTiposCarga() {
            List<CatalogoTipoCargaResponseDTO> activos = List.of(new CatalogoTipoCargaResponseDTO());
            List<CatalogoTipoCargaResponseDTO> todos = List.of(new CatalogoTipoCargaResponseDTO());
            when(tipoCargaService.listarActivos()).thenReturn(activos);
            when(tipoCargaService.listarTodos()).thenReturn(todos);

            assertSame(activos, tipoCargaController.listar(true).getBody().getData());
            assertSame(todos, tipoCargaController.listar(false).getBody().getData());
        }

        @Test
        @DisplayName("CRUD y exportarTiposCargaPdf deben delegar al servicio correctamente")
        void crudYExportarPdf() {
            CatalogoTipoCargaResponseDTO dto = new CatalogoTipoCargaResponseDTO();
            CatalogoTipoCargaDTO req = new CatalogoTipoCargaDTO();
            when(tipoCargaService.buscarPorId(3)).thenReturn(dto);
            when(tipoCargaService.crear(req)).thenReturn(dto);
            when(tipoCargaService.actualizar(3, req)).thenReturn(dto);
            when(reporteJasperService.exportarTiposCargaPdf()).thenReturn(new ByteArrayInputStream(new byte[]{1}));

            assertSame(dto, tipoCargaController.buscarPorId(3).getBody().getData());
            assertEquals(HttpStatus.CREATED, tipoCargaController.crear(req).getStatusCode());
            assertSame(dto, tipoCargaController.actualizar(3, req).getBody().getData());
            assertEquals(HttpStatus.OK, tipoCargaController.eliminarPorEstado(3).getStatusCode());
            assertEquals(HttpStatus.OK, tipoCargaController.reactivar(3).getStatusCode());
            verify(tipoCargaService).eliminarPorEstado(3);
            verify(tipoCargaService).reactivar(3);

            ResponseEntity<InputStreamResource> pdf = tipoCargaController.exportarTiposCargaPdf();
            assertEquals(MediaType.APPLICATION_PDF, pdf.getHeaders().getContentType());
            assertEquals("inline; filename=reporte-tipos-carga.pdf",
                    pdf.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
        }
    }

    @Nested
    @DisplayName("SedeController")
    class SedeEndpoints {

        @Test
        @DisplayName("listar debe discriminar entre soloOperativas true y false")
        void listarSedes() {
            List<SedeResponseDTO> operativas = List.of(new SedeResponseDTO());
            List<SedeResponseDTO> todas = List.of(new SedeResponseDTO());
            when(sedeService.listarOperativas()).thenReturn(operativas);
            when(sedeService.listarTodas()).thenReturn(todas);

            assertSame(operativas, sedeController.listar(true).getBody().getData());
            assertSame(todas, sedeController.listar(false).getBody().getData());
        }

        @Test
        @DisplayName("CRUD y exportarSedesPdf deben delegar al servicio correctamente")
        void crudYExportarPdf() {
            SedeResponseDTO dto = new SedeResponseDTO();
            SedeCreateDTO createDto = new SedeCreateDTO();
            SedeUpdateDTO updateDto = new SedeUpdateDTO();
            when(sedeService.buscarPorId(4)).thenReturn(dto);
            when(sedeService.crear(createDto)).thenReturn(dto);
            when(sedeService.actualizar(4, updateDto)).thenReturn(dto);
            when(reporteJasperService.exportarSedesPdf()).thenReturn(new ByteArrayInputStream(new byte[]{1}));

            assertSame(dto, sedeController.buscarPorId(4).getBody().getData());
            assertEquals(HttpStatus.CREATED, sedeController.crear(createDto).getStatusCode());
            assertSame(dto, sedeController.actualizar(4, updateDto).getBody().getData());
            assertEquals(HttpStatus.OK, sedeController.eliminarPorEstado(4).getStatusCode());
            assertEquals(HttpStatus.OK, sedeController.reactivar(4).getStatusCode());
            verify(sedeService).eliminarPorEstado(4);
            verify(sedeService).reactivar(4);

            ResponseEntity<InputStreamResource> pdf = sedeController.exportarSedesPdf();
            assertEquals(MediaType.APPLICATION_PDF, pdf.getHeaders().getContentType());
            assertEquals("inline; filename=reporte-sedes-operativas.pdf",
                    pdf.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
        }
    }

    @Nested
    @DisplayName("RolController")
    class RolEndpoints {

        @Test
        @DisplayName("listar debe discriminar entre soloActivos true y false y buscarPorId debe retornar rol")
        void listarYBuscarPorId() {
            List<RolResponseDTO> activos = List.of(new RolResponseDTO());
            List<RolResponseDTO> todos = List.of(new RolResponseDTO());
            RolResponseDTO rol = new RolResponseDTO();

            when(rolService.listarActivos()).thenReturn(activos);
            when(rolService.listarTodos()).thenReturn(todos);
            when(rolService.buscarPorId(1)).thenReturn(rol);

            assertSame(activos, rolController.listar(true).getBody().getData());
            assertSame(todos, rolController.listar(false).getBody().getData());
            assertSame(rol, rolController.buscarPorId(1).getBody().getData());
        }
    }
}
