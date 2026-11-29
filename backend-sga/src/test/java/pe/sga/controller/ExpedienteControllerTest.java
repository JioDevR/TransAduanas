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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import pe.sga.dto.request.*;
import pe.sga.dto.response.ApiResponseDTO;
import pe.sga.dto.response.ControlAlmacenResponseDTO;
import pe.sga.dto.response.ExpedienteResponseDTO;
import pe.sga.entity.Usuario;
import pe.sga.entity.enums.CanalSunat;
import pe.sga.entity.enums.EstadoExpediente;
import pe.sga.service.IControlAlmacenService;
import pe.sga.service.IExpedienteService;
import pe.sga.service.IReporteJasperService;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de Expedientes y Control de Almacén")
class ExpedienteControllerTest {

    @Mock
    private IExpedienteService expedienteService;

    @Mock
    private IReporteJasperService reporteJasperService;

    @Mock
    private IControlAlmacenService controlAlmacenService;

    private ExpedienteController expedienteController;
    private ControlAlmacenController controlAlmacenController;

    @BeforeEach
    void setUp() {
        expedienteController = new ExpedienteController(expedienteService);
        expedienteController.setReporteJasperService(reporteJasperService);
        controlAlmacenController = new ControlAlmacenController(controlAlmacenService);
    }

    @Nested
    @DisplayName("ExpedienteController")
    class ExpedienteEndpoints {

        private Usuario crearUsuario(String nombres, String apellidos) {
            return Usuario.builder().idUsuario(1).nombres(nombres).apellidos(apellidos).build();
        }

        @Test
        @DisplayName("listar debe priorizar filtro por canal cuando canal no es null")
        void listarPorCanal() {
            List<ExpedienteResponseDTO> expected = List.of(new ExpedienteResponseDTO());
            when(expedienteService.listarPorCanal(CanalSunat.ROJO)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<ExpedienteResponseDTO>>> response =
                    expedienteController.listar(false, CanalSunat.ROJO, EstadoExpediente.EN_TRAMITE, 1, 2);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(expected, response.getBody().getData());
            verify(expedienteService).listarPorCanal(CanalSunat.ROJO);
        }

        @Test
        @DisplayName("listar debe filtrar por estado cuando canal es null")
        void listarPorEstado() {
            List<ExpedienteResponseDTO> expected = List.of(new ExpedienteResponseDTO());
            when(expedienteService.listarPorEstado(EstadoExpediente.EN_TRAMITE)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<ExpedienteResponseDTO>>> response =
                    expedienteController.listar(false, null, EstadoExpediente.EN_TRAMITE, 1, 2);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(expected, response.getBody().getData());
            verify(expedienteService).listarPorEstado(EstadoExpediente.EN_TRAMITE);
        }

        @Test
        @DisplayName("listar debe filtrar por idAgente cuando canal y estado son null")
        void listarPorAgente() {
            List<ExpedienteResponseDTO> expected = List.of(new ExpedienteResponseDTO());
            when(expedienteService.listarPorAgente(15)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<ExpedienteResponseDTO>>> response =
                    expedienteController.listar(false, null, null, 15, 2);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(expected, response.getBody().getData());
            verify(expedienteService).listarPorAgente(15);
        }

        @Test
        @DisplayName("listar debe filtrar por idCliente cuando solo está presente idCliente")
        void listarPorCliente() {
            List<ExpedienteResponseDTO> expected = List.of(new ExpedienteResponseDTO());
            when(expedienteService.listarPorCliente(22)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<ExpedienteResponseDTO>>> response =
                    expedienteController.listar(false, null, null, null, 22);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(expected, response.getBody().getData());
            verify(expedienteService).listarPorCliente(22);
        }

        @Test
        @DisplayName("listar debe delegar a listarTodos(soloActivos) cuando no hay filtros")
        void listarTodos() {
            List<ExpedienteResponseDTO> expected = List.of(new ExpedienteResponseDTO());
            when(expedienteService.listarTodos(true)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<ExpedienteResponseDTO>>> response =
                    expedienteController.listar(true, null, null, null, null);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Lista de expedientes aduaneros recuperada", response.getBody().getMessage());
            assertSame(expected, response.getBody().getData());
            verify(expedienteService).listarTodos(true);
        }

        @Test
        @DisplayName("buscarPorId, buscarPorCodigo y buscarPorCotizacion deben retornar 200 OK")
        void busquedasIndividuales() {
            ExpedienteResponseDTO exp = new ExpedienteResponseDTO();
            when(expedienteService.buscarPorId(1)).thenReturn(exp);
            when(expedienteService.buscarPorCodigo("EXP-2026-001")).thenReturn(exp);
            when(expedienteService.buscarPorCotizacion(99)).thenReturn(exp);

            assertSame(exp, expedienteController.buscarPorId(1).getBody().getData());
            assertSame(exp, expedienteController.buscarPorCodigo("EXP-2026-001").getBody().getData());
            assertSame(exp, expedienteController.buscarPorCotizacion(99).getBody().getData());

            verify(expedienteService).buscarPorId(1);
            verify(expedienteService).buscarPorCodigo("EXP-2026-001");
            verify(expedienteService).buscarPorCotizacion(99);
        }

        @Test
        @DisplayName("crear debe aperturar expediente y retornar 201 CREATED")
        void crearDebeRetornarCreated() {
            ExpedienteCrearDTO dto = new ExpedienteCrearDTO();
            ExpedienteResponseDTO creado = new ExpedienteResponseDTO();
            when(expedienteService.crear(dto)).thenReturn(creado);

            ResponseEntity<ApiResponseDTO<ExpedienteResponseDTO>> response = expedienteController.crear(dto);

            assertEquals(HttpStatus.CREATED, response.getStatusCode());
            assertEquals("Expediente aduanero aperturado exitosamente", response.getBody().getMessage());
            assertSame(creado, response.getBody().getData());
            verify(expedienteService).crear(dto);
        }

        @Test
        @DisplayName("actualizar debe actualizar expediente y retornar 200 OK")
        void actualizarDebeRetornarOk() {
            ExpedienteActualizarDTO dto = new ExpedienteActualizarDTO();
            ExpedienteResponseDTO actualizado = new ExpedienteResponseDTO();
            when(expedienteService.actualizar(3, dto)).thenReturn(actualizado);

            ResponseEntity<ApiResponseDTO<ExpedienteResponseDTO>> response = expedienteController.actualizar(3, dto);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(actualizado, response.getBody().getData());
            verify(expedienteService).actualizar(3, dto);
        }

        @Test
        @DisplayName("endpoints de flujo operativo de despacho deben delegar al servicio con 200 OK")
        void endpointsFlujoOperativo() {
            ExpedienteResponseDTO exp = new ExpedienteResponseDTO();
            ExpedienteCanalDTO canalDto = new ExpedienteCanalDTO();
            ExpedienteDiligenciaDTO diligenciaDto = new ExpedienteDiligenciaDTO();
            ExpedienteLevanteDTO levanteDto = new ExpedienteLevanteDTO();
            ExpedienteRecojoExportacionDTO recojoDto = new ExpedienteRecojoExportacionDTO();
            ExpedienteIngresoOrigenDTO ingresoDto = new ExpedienteIngresoOrigenDTO();
            ExpedienteSalidaOrigenDTO salidaDto = new ExpedienteSalidaOrigenDTO();
            ExpedienteArriboDestinoDTO arriboDto = new ExpedienteArriboDestinoDTO();
            ExpedienteEmbarqueExportacionDTO embarqueDto = new ExpedienteEmbarqueExportacionDTO();
            ExpedienteRecepcionExteriorDTO recepcionDto = new ExpedienteRecepcionExteriorDTO();
            ExpedienteSolicitudTransporteDTO transporteDto = new ExpedienteSolicitudTransporteDTO();
            ExpedienteRetiroDirectoDTO retiroDto = new ExpedienteRetiroDirectoDTO();
            ExpedienteCerrarDTO cerrarDto = new ExpedienteCerrarDTO();

            when(expedienteService.asignarCanal(1, canalDto)).thenReturn(exp);
            when(expedienteService.registrarDiligencia(1, diligenciaDto)).thenReturn(exp);
            when(expedienteService.autorizarLevante(1, levanteDto)).thenReturn(exp);
            when(expedienteService.solicitarRecojoExportacion(1, recojoDto)).thenReturn(exp);
            when(expedienteService.confirmarIngresoOrigen(1, ingresoDto)).thenReturn(exp);
            when(expedienteService.confirmarSalidaOrigen(1, salidaDto)).thenReturn(exp);
            when(expedienteService.confirmarArriboDestino(1, arriboDto)).thenReturn(exp);
            when(expedienteService.confirmarEmbarqueOrigen(1, embarqueDto)).thenReturn(exp);
            when(expedienteService.confirmarRecepcionExterior(1, recepcionDto)).thenReturn(exp);
            when(expedienteService.solicitarTransporte(1, transporteDto)).thenReturn(exp);
            when(expedienteService.registrarRetiroDirecto(1, retiroDto)).thenReturn(exp);
            when(expedienteService.cerrar(1, cerrarDto)).thenReturn(exp);

            assertSame(exp, expedienteController.asignarCanal(1, canalDto).getBody().getData());
            assertSame(exp, expedienteController.registrarDiligencia(1, diligenciaDto).getBody().getData());
            assertSame(exp, expedienteController.autorizarLevante(1, levanteDto).getBody().getData());
            assertSame(exp, expedienteController.solicitarRecojoExportacion(1, recojoDto).getBody().getData());
            assertSame(exp, expedienteController.confirmarIngresoOrigen(1, ingresoDto).getBody().getData());
            assertSame(exp, expedienteController.confirmarSalidaOrigen(1, salidaDto).getBody().getData());
            assertSame(exp, expedienteController.confirmarArriboDestino(1, arriboDto).getBody().getData());
            assertSame(exp, expedienteController.confirmarEmbarque(1, embarqueDto).getBody().getData());
            assertSame(exp, expedienteController.confirmarRecepcionExterior(1, recepcionDto).getBody().getData());
            assertSame(exp, expedienteController.solicitarTransporte(1, transporteDto).getBody().getData());
            assertSame(exp, expedienteController.registrarRetiroDirecto(1, retiroDto).getBody().getData());
            assertSame(exp, expedienteController.cerrar(1, cerrarDto).getBody().getData());
        }

        @Test
        @DisplayName("asignarAgente debe usar nombreCompleto del usuario o 'Gestión Aduanera' si es null")
        void asignarAgenteConYSinUsuario() {
            Usuario usuario = crearUsuario("Ana", "Torres");
            ExpedienteAsignarAgenteDTO dto = new ExpedienteAsignarAgenteDTO();
            ExpedienteResponseDTO exp = new ExpedienteResponseDTO();
            when(expedienteService.asignarAgente(5, dto, "Ana Torres")).thenReturn(exp);
            when(expedienteService.asignarAgente(5, dto, "Gestión Aduanera")).thenReturn(exp);

            assertEquals(HttpStatus.OK, expedienteController.asignarAgente(5, dto, usuario).getStatusCode());
            assertEquals(HttpStatus.OK, expedienteController.asignarAgente(5, dto, null).getStatusCode());

            verify(expedienteService).asignarAgente(5, dto, "Ana Torres");
            verify(expedienteService).asignarAgente(5, dto, "Gestión Aduanera");
        }

        @Test
        @DisplayName("registrarEventoManual debe retornar 201 CREATED y resolver actor por defecto si usuario es null")
        void registrarEventoManual() {
            Usuario usuario = crearUsuario("Luis", "Perez");
            ExpedienteEventoRequestDTO dto = new ExpedienteEventoRequestDTO();
            ExpedienteResponseDTO exp = new ExpedienteResponseDTO();
            when(expedienteService.registrarEventoManual(9, dto, "Luis Perez")).thenReturn(exp);
            when(expedienteService.registrarEventoManual(9, dto, "Agente Aduanero")).thenReturn(exp);

            ResponseEntity<ApiResponseDTO<ExpedienteResponseDTO>> r1 =
                    expedienteController.registrarEventoManual(9, dto, usuario);
            ResponseEntity<ApiResponseDTO<ExpedienteResponseDTO>> r2 =
                    expedienteController.registrarEventoManual(9, dto, null);

            assertEquals(HttpStatus.CREATED, r1.getStatusCode());
            assertEquals(HttpStatus.CREATED, r2.getStatusCode());
            verify(expedienteService).registrarEventoManual(9, dto, "Luis Perez");
            verify(expedienteService).registrarEventoManual(9, dto, "Agente Aduanero");
        }

        @Test
        @DisplayName("acciones por canal y verificación origen deben extraer observaciones y actor correctamente")
        void accionesPorCanalYVerificacion() {
            Usuario usuario = crearUsuario("Carlos", "Ruiz");
            ExpedienteResponseDTO exp = new ExpedienteResponseDTO();
            ExpedienteCuadrillaCitaDTO cuadrillaDto = new ExpedienteCuadrillaCitaDTO();
            ExpedienteLevanteDTO levanteDto = new ExpedienteLevanteDTO();
            ExpedienteSunatSimuladoDTO sunatDto = new ExpedienteSunatSimuladoDTO();
            ExpedienteInformeConformidadDTO informeDto = new ExpedienteInformeConformidadDTO();

            when(expedienteService.confirmarVerificacionOrigen(10, "Todo conforme", "Carlos Ruiz")).thenReturn(exp);
            when(expedienteService.confirmarVerificacionOrigen(10, null, "Agente Aduanero")).thenReturn(exp);
            when(expedienteService.solicitarCuadrillaYCitaRojo(10, cuadrillaDto, "Carlos Ruiz")).thenReturn(exp);
            when(expedienteService.finalizarRevisionRojo(10, levanteDto, "Agente Aduanero")).thenReturn(exp);
            when(expedienteService.enviarDocumentosSunatSimulado(10, sunatDto, "Carlos Ruiz")).thenReturn(exp);
            when(expedienteService.marcarEntregadoAlmacenVerde(10, "Entregado", "Carlos Ruiz")).thenReturn(exp);
            when(expedienteService.marcarEntregadoAlmacenVerde(10, null, "Agente Aduanero")).thenReturn(exp);
            when(expedienteService.emitirInformeConformidadEntrega(10, informeDto, "Carlos Ruiz")).thenReturn(exp);

            assertSame(exp, expedienteController.confirmarVerificacionOrigen(10, Map.of("observaciones", "Todo conforme"), usuario).getBody().getData());
            assertSame(exp, expedienteController.confirmarVerificacionOrigen(10, null, null).getBody().getData());
            assertSame(exp, expedienteController.solicitarCuadrillaYCitaRojo(10, cuadrillaDto, usuario).getBody().getData());
            assertSame(exp, expedienteController.finalizarRevisionRojo(10, levanteDto, null).getBody().getData());
            assertSame(exp, expedienteController.enviarSunatSimulado(10, sunatDto, usuario).getBody().getData());
            assertSame(exp, expedienteController.marcarEntregadoAlmacenVerde(10, Map.of("observaciones", "Entregado"), usuario).getBody().getData());
            assertSame(exp, expedienteController.marcarEntregadoAlmacenVerde(10, null, null).getBody().getData());
            assertSame(exp, expedienteController.emitirInformeConformidad(10, informeDto, usuario).getBody().getData());
        }

        @Test
        @DisplayName("descargarInformeConformidadPdf debe retornar 503 SERVICE_UNAVAILABLE cuando reporteJasperService es null")
        void descargarInformeConformidadPdfSinServicioRetorna503() {
            expedienteController.setReporteJasperService(null);

            ResponseEntity<InputStreamResource> response = expedienteController.descargarInformeConformidadPdf(4);

            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
            verifyNoInteractions(expedienteService);
        }

        @Test
        @DisplayName("descargarInformeConformidadPdf debe retornar PDF inline con código de expediente en filename")
        void descargarInformeConformidadPdfDebeRetornarPdf() throws IOException {
            ExpedienteResponseDTO exp = ExpedienteResponseDTO.builder()
                    .idExpediente(4)
                    .codigoExpediente("EXP-2026-004")
                    .build();
            byte[] bytes = "%PDF-conformidad".getBytes();
            when(expedienteService.buscarPorId(4)).thenReturn(exp);
            when(reporteJasperService.exportarInformeConformidadPdf(exp)).thenReturn(new ByteArrayInputStream(bytes));

            ResponseEntity<InputStreamResource> response = expedienteController.descargarInformeConformidadPdf(4);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals(MediaType.APPLICATION_PDF, response.getHeaders().getContentType());
            ContentDisposition cd = response.getHeaders().getContentDisposition();
            assertTrue(cd.isInline());
            assertEquals("informe-conformidad-EXP-2026-004.pdf", cd.getFilename());
            assertArrayEquals(bytes, response.getBody().getInputStream().readAllBytes());
        }

        @Test
        @DisplayName("eliminar debe anular expediente y retornar 200 OK")
        void eliminarDebeAnular() {
            ResponseEntity<ApiResponseDTO<Void>> response = expedienteController.eliminar(18);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("Expediente anulado exitosamente (borrado lógico por estado)", response.getBody().getMessage());
            verify(expedienteService).anular(18);
        }
    }

    @Nested
    @DisplayName("ControlAlmacenController")
    class ControlAlmacenEndpoints {

        @Test
        @DisplayName("listar debe filtrar por depósito recortado cuando deposito no está vacío")
        void listarPorDeposito() {
            List<ControlAlmacenResponseDTO> expected = List.of(new ControlAlmacenResponseDTO());
            when(controlAlmacenService.listarPorDeposito("DPW Callao")).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<ControlAlmacenResponseDTO>>> response =
                    controlAlmacenController.listar(false, "  DPW Callao  ");

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(expected, response.getBody().getData());
            verify(controlAlmacenService).listarPorDeposito("DPW Callao");
        }

        @Test
        @DisplayName("listar debe delegar a listarTodos(soloActivos) cuando deposito es null o blanco")
        void listarTodos() {
            List<ControlAlmacenResponseDTO> expected = List.of(new ControlAlmacenResponseDTO());
            when(controlAlmacenService.listarTodos(true)).thenReturn(expected);

            ResponseEntity<ApiResponseDTO<List<ControlAlmacenResponseDTO>>> response =
                    controlAlmacenController.listar(true, "   ");

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertSame(expected, response.getBody().getData());
            verify(controlAlmacenService).listarTodos(true);
        }

        @Test
        @DisplayName("buscarPorId y buscarPorExpediente deben retornar 200 OK")
        void busquedas() {
            ControlAlmacenResponseDTO dto = new ControlAlmacenResponseDTO();
            when(controlAlmacenService.buscarPorId(2)).thenReturn(dto);
            when(controlAlmacenService.buscarPorExpediente(7)).thenReturn(dto);

            assertSame(dto, controlAlmacenController.buscarPorId(2).getBody().getData());
            assertSame(dto, controlAlmacenController.buscarPorExpediente(7).getBody().getData());
        }

        @Test
        @DisplayName("registrarIngreso debe retornar 201 CREATED")
        void registrarIngreso() {
            ControlAlmacenRequestDTO req = new ControlAlmacenRequestDTO();
            ControlAlmacenResponseDTO created = new ControlAlmacenResponseDTO();
            when(controlAlmacenService.registrarIngreso(req)).thenReturn(created);

            ResponseEntity<ApiResponseDTO<ControlAlmacenResponseDTO>> response =
                    controlAlmacenController.registrarIngreso(req);

            assertEquals(HttpStatus.CREATED, response.getStatusCode());
            assertEquals("Ingreso a almacén registrado exitosamente", response.getBody().getMessage());
            assertSame(created, response.getBody().getData());
        }

        @Test
        @DisplayName("actualizar, autorizarSalida y eliminar deben retornar 200 OK")
        void actualizarSalidaYEliminar() {
            ControlAlmacenRequestDTO req = new ControlAlmacenRequestDTO();
            ControlAlmacenSalidaDTO salidaDto = new ControlAlmacenSalidaDTO();
            ControlAlmacenResponseDTO updated = new ControlAlmacenResponseDTO();
            when(controlAlmacenService.actualizar(3, req)).thenReturn(updated);
            when(controlAlmacenService.autorizarSalida(3, salidaDto)).thenReturn(updated);

            assertSame(updated, controlAlmacenController.actualizar(3, req).getBody().getData());
            assertSame(updated, controlAlmacenController.autorizarSalida(3, salidaDto).getBody().getData());
            ResponseEntity<ApiResponseDTO<Void>> delResp = controlAlmacenController.eliminar(3);
            assertEquals(HttpStatus.OK, delResp.getStatusCode());
            verify(controlAlmacenService).anular(3);
        }
    }
}
