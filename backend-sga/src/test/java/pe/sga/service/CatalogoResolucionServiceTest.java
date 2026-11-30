package pe.sga.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.sga.entity.*;
import pe.sga.entity.enums.CategoriaDocumento;
import pe.sga.repository.*;
import pe.sga.service.impl.CatalogoResolucionService;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de CatalogoResolucionService")
class CatalogoResolucionServiceTest {

    @Mock
    private CatalogoBancoRepository bancoRepository;

    @Mock
    private CatalogoCuentaRecaudadoraRepository cuentaRecaudadoraRepository;

    @Mock
    private CatalogoMetodoPagoRepository metodoPagoRepository;

    @Mock
    private CatalogoCategoriaMercanciaRepository categoriaMercanciaRepository;

    @Mock
    private CatalogoEntidadReguladoraRepository entidadReguladoraRepository;

    @Mock
    private CatalogoCategoriaDocumentoRepository categoriaDocumentoRepository;

    @Mock
    private CatalogoProvinciaRepository provinciaRepository;

    @InjectMocks
    private CatalogoResolucionService catalogoResolucionService;

    @Test
    @DisplayName("enriquecerMercancia con parámetro nulo no realiza consultas")
    void enriquecerMercancia_nula_noConsultaRepositorios() {
        catalogoResolucionService.enriquecerMercancia(null);

        verifyNoInteractions(categoriaMercanciaRepository, entidadReguladoraRepository);
    }

    @Test
    @DisplayName("enriquecerMercancia resuelve categoría por código y entidad reguladora por sigla")
    void enriquecerMercancia_porCodigoYSigla_asignaEntidades() {
        CatalogoCategoriaMercancia cat = CatalogoCategoriaMercancia.builder().idCategoria(1).codigo("QUIM").build();
        CatalogoEntidadReguladora ent = CatalogoEntidadReguladora.builder().idEntidad(2).sigla("DIGESA").build();
        CatalogoMercancia mercancia = CatalogoMercancia.builder()
                .categoria("  QUIM ")
                .entidadReguladora(" digesa ")
                .build();

        when(categoriaMercanciaRepository.findByCodigoIgnoreCase("QUIM")).thenReturn(Optional.of(cat));
        when(entidadReguladoraRepository.findBySiglaIgnoreCase("digesa")).thenReturn(Optional.of(ent));

        catalogoResolucionService.enriquecerMercancia(mercancia);

        assertEquals(cat, mercancia.getCategoriaEntity());
        assertEquals(ent, mercancia.getEntidadReguladoraEntity());
    }

    @Test
    @DisplayName("enriquecerMercancia usa fallback por nombre de categoría y limpia entidad si viene en blanco")
    void enriquecerMercancia_fallbackNombreYEntidadBlanca_resuelveCorrectamente() {
        CatalogoCategoriaMercancia cat = CatalogoCategoriaMercancia.builder().idCategoria(3).nombre("Textiles").build();
        CatalogoEntidadReguladora previa = CatalogoEntidadReguladora.builder().idEntidad(9).build();
        CatalogoMercancia mercancia = CatalogoMercancia.builder()
                .categoria("Textiles")
                .entidadReguladora("   ")
                .entidadReguladoraEntity(previa)
                .build();

        when(categoriaMercanciaRepository.findByCodigoIgnoreCase("Textiles")).thenReturn(Optional.empty());
        when(categoriaMercanciaRepository.findByNombreIgnoreCase("Textiles")).thenReturn(Optional.of(cat));

        catalogoResolucionService.enriquecerMercancia(mercancia);

        assertEquals(cat, mercancia.getCategoriaEntity());
        assertNull(mercancia.getEntidadReguladoraEntity());
        verifyNoInteractions(entidadReguladoraRepository);
    }

    @Test
    @DisplayName("enriquecerCotizacion con parámetro nulo no realiza consultas")
    void enriquecerCotizacion_nula_noConsultaRepositorios() {
        catalogoResolucionService.enriquecerCotizacion(null);

        verifyNoInteractions(provinciaRepository);
    }

    @Test
    @DisplayName("enriquecerCotizacion resuelve provincias de origen y destino")
    void enriquecerCotizacion_origenYDestinoValidos_asignaProvincias() {
        CatalogoProvincia provOrigen = CatalogoProvincia.builder().idProvincia(1).nombre("Callao").build();
        CatalogoProvincia provDestino = CatalogoProvincia.builder().idProvincia(2).nombre("Arequipa").build();

        Cotizacion cot = Cotizacion.builder()
                .origenDepartamento(" Lima ")
                .origenProvincia(" Callao ")
                .destinoDepartamento("Arequipa ")
                .destinoProvincia(" Arequipa")
                .build();

        when(provinciaRepository.findByDepartamento_NombreIgnoreCaseAndNombreIgnoreCase("Lima", "Callao"))
                .thenReturn(Optional.of(provOrigen));
        when(provinciaRepository.findByDepartamento_NombreIgnoreCaseAndNombreIgnoreCase("Arequipa", "Arequipa"))
                .thenReturn(Optional.of(provDestino));

        catalogoResolucionService.enriquecerCotizacion(cot);

        assertEquals(provOrigen, cot.getProvinciaOrigenEntity());
        assertEquals(provDestino, cot.getProvinciaDestinoEntity());
    }

    @Test
    @DisplayName("enriquecerCotizacion con origen/destino incompletos omite búsquedas")
    void enriquecerCotizacion_camposNulos_noConsultaProvincia() {
        Cotizacion cot = Cotizacion.builder()
                .origenDepartamento("Lima")
                .origenProvincia(null)
                .destinoDepartamento(null)
                .destinoProvincia("Trujillo")
                .build();

        catalogoResolucionService.enriquecerCotizacion(cot);

        verifyNoInteractions(provinciaRepository);
    }

    @Test
    @DisplayName("enriquecerPagoCotizacion con parámetro nulo no realiza consultas")
    void enriquecerPagoCotizacion_nulo_noConsultaRepositorios() {
        catalogoResolucionService.enriquecerPagoCotizacion(null);

        verifyNoInteractions(metodoPagoRepository, bancoRepository, cuentaRecaudadoraRepository);
    }

    @Test
    @DisplayName("enriquecerPagoCotizacion resuelve método de pago, banco origen por nombre y cuenta recaudadora")
    void enriquecerPagoCotizacion_conCuentaRecaudadora_resuelveTodo() {
        CatalogoMetodoPago metodo = CatalogoMetodoPago.builder().idMetodoPago(1).codigo("TRANSF").build();
        CatalogoBanco bancoOrigen = CatalogoBanco.builder().idBanco(2).nombre("Interbank").build();
        CatalogoBanco bancoDestino = CatalogoBanco.builder().idBanco(3).codigo("BCP").build();
        CatalogoCuentaRecaudadora cuenta = CatalogoCuentaRecaudadora.builder()
                .idCuenta(4)
                .codigo("BCP_USD")
                .banco(bancoDestino)
                .build();

        CotizacionPago pago = CotizacionPago.builder()
                .metodoPago(" TRANSF ")
                .bancoOrigen(" Interbank ")
                .bancoDestino(" BCP_USD ")
                .build();

        when(metodoPagoRepository.findByCodigoIgnoreCase("TRANSF")).thenReturn(Optional.of(metodo));
        when(bancoRepository.findByCodigoIgnoreCase("Interbank")).thenReturn(Optional.empty());
        when(bancoRepository.findByNombreIgnoreCase("Interbank")).thenReturn(Optional.of(bancoOrigen));
        when(cuentaRecaudadoraRepository.findByCodigoIgnoreCase("BCP_USD")).thenReturn(Optional.of(cuenta));

        catalogoResolucionService.enriquecerPagoCotizacion(pago);

        assertEquals(metodo, pago.getMetodoPagoEntity());
        assertEquals(bancoOrigen, pago.getBancoOrigenEntity());
        assertEquals(cuenta, pago.getCuentaRecaudadora());
        assertEquals(bancoDestino, pago.getBancoDestinoEntity());
        verify(bancoRepository, never()).findByCodigoIgnoreCase("BCP_USD");
    }

    @Test
    @DisplayName("enriquecerPagoCotizacion usa fallback de banco destino cuando no coincide cuenta recaudadora")
    void enriquecerPagoCotizacion_sinCuentaRecaudadora_usaFallbackBancoDestino() {
        CatalogoBanco bancoDestino = CatalogoBanco.builder().idBanco(5).nombre("BBVA").build();
        CotizacionPago pago = CotizacionPago.builder()
                .bancoDestino("BBVA")
                .build();

        when(cuentaRecaudadoraRepository.findByCodigoIgnoreCase("BBVA")).thenReturn(Optional.empty());
        when(cuentaRecaudadoraRepository.findByNombreIgnoreCase("BBVA")).thenReturn(Optional.empty());
        when(bancoRepository.findByCodigoIgnoreCase("BBVA")).thenReturn(Optional.empty());
        when(bancoRepository.findByNombreIgnoreCase("BBVA")).thenReturn(Optional.of(bancoDestino));

        catalogoResolucionService.enriquecerPagoCotizacion(pago);

        assertNull(pago.getCuentaRecaudadora());
        assertEquals(bancoDestino, pago.getBancoDestinoEntity());
    }

    @Test
    @DisplayName("enriquecerLiquidacion resuelve método de pago y banco destino")
    void enriquecerLiquidacion_datosValidos_asignaEntidades() {
        CatalogoMetodoPago metodo = CatalogoMetodoPago.builder().idMetodoPago(1).codigo("DEPOSITO").build();
        CatalogoBanco banco = CatalogoBanco.builder().idBanco(2).codigo("SCOTIABANK").build();

        LiquidacionFinanciera lf = LiquidacionFinanciera.builder()
                .metodoPago(" DEPOSITO ")
                .bancoDestino(" SCOTIABANK ")
                .build();

        when(metodoPagoRepository.findByCodigoIgnoreCase("DEPOSITO")).thenReturn(Optional.of(metodo));
        when(bancoRepository.findByCodigoIgnoreCase("SCOTIABANK")).thenReturn(Optional.of(banco));

        catalogoResolucionService.enriquecerLiquidacion(lf);

        assertEquals(metodo, lf.getMetodoPagoEntity());
        assertEquals(banco, lf.getBancoDestinoEntity());
    }

    @Test
    @DisplayName("enriquecerLiquidacion con nulo o campos vacíos no realiza consultas")
    void enriquecerLiquidacion_nulaOCamposVacios_noConsulta() {
        catalogoResolucionService.enriquecerLiquidacion(null);
        catalogoResolucionService.enriquecerLiquidacion(LiquidacionFinanciera.builder()
                .metodoPago(" ")
                .bancoDestino(null)
                .build());

        verifyNoInteractions(metodoPagoRepository, bancoRepository);
    }

    @Test
    @DisplayName("enriquecerDocumento resuelve categoría documento cuando está presente")
    void enriquecerDocumento_conCategoria_asignaCategoriaEntity() {
        CatalogoCategoriaDocumento catDoc = CatalogoCategoriaDocumento.builder()
                .idCategoriaDocumento(1)
                .codigo("FACTURA")
                .build();
        DocumentoAdjunto doc = DocumentoAdjunto.builder()
                .categoria(CategoriaDocumento.FACTURA)
                .build();

        when(categoriaDocumentoRepository.findByCodigoIgnoreCase("FACTURA")).thenReturn(Optional.of(catDoc));

        catalogoResolucionService.enriquecerDocumento(doc);

        assertEquals(catDoc, doc.getCategoriaDocumentoEntity());
    }

    @Test
    @DisplayName("enriquecerDocumento con documento nulo o categoría nula no consulta repositorio")
    void enriquecerDocumento_nuloOCategoriaNula_noConsulta() {
        catalogoResolucionService.enriquecerDocumento(null);
        catalogoResolucionService.enriquecerDocumento(DocumentoAdjunto.builder().categoria(null).build());

        verifyNoInteractions(categoriaDocumentoRepository);
    }
}
