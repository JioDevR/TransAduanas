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
import pe.sga.dto.request.ClienteRequestDTO;
import pe.sga.dto.response.ClienteResponseDTO;
import pe.sga.entity.Cliente;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.ClienteRepository;
import pe.sga.service.impl.ClienteServiceImpl;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de ClienteServiceImpl")
class ClienteServiceImplTest {

    @Mock
    private ClienteRepository clienteRepository;

    @Mock
    private IAuditoriaService auditoriaService;

    @InjectMocks
    private ClienteServiceImpl clienteService;

    private Cliente clienteProspecto;
    private Cliente clienteFormal;

    @BeforeEach
    void setUp() {
        clienteService.setAuditoriaService(auditoriaService);

        clienteProspecto = Cliente.builder()
                .idCliente(1)
                .tipoDocumento("RUC")
                .numeroDocumento("20111222333")
                .razonSocial("Importaciones Andes S.A.C.")
                .contactoRepresentante("Carlos Ruiz")
                .direccionFiscal("Av. Elmer Faucett 123")
                .correoContacto("contacto@andes.pe")
                .telefonoContacto("999111222")
                .estadoCliente("PROSPECTO")
                .estadoActivo(true)
                .build();

        clienteFormal = Cliente.builder()
                .idCliente(2)
                .tipoDocumento("RUC")
                .numeroDocumento("20444555666")
                .razonSocial("Logística Pacífico E.I.R.L.")
                .contactoRepresentante("Ana Torres")
                .direccionFiscal("Jr. Callao 456")
                .correoContacto("ana@pacifico.pe")
                .telefonoContacto("988777666")
                .estadoCliente("CLIENTE")
                .estadoActivo(true)
                .build();
    }

    @Test
    @DisplayName("listarTodos retorna todos los clientes mapeados con datos de contacto")
    void listarTodos_conClientesExistentes_retornaListaMapeada() {
        when(clienteRepository.findAll()).thenReturn(List.of(clienteProspecto, clienteFormal));

        List<ClienteResponseDTO> resultado = clienteService.listarTodos();

        assertThat(resultado).hasSize(2);
        assertThat(resultado.get(0).getRazonSocial()).isEqualTo("Importaciones Andes S.A.C.");
        assertThat(resultado.get(0).getEsProspecto()).isTrue();
        assertThat(resultado.get(0).getContacto()).isNotNull();
        assertThat(resultado.get(0).getContacto().representante()).isEqualTo("Carlos Ruiz");
        assertThat(resultado.get(1).getEsProspecto()).isFalse();
        verify(clienteRepository).findAll();
    }

    @Test
    @DisplayName("listarActivos retorna únicamente los clientes activos")
    void listarActivos_conRegistros_retornaSoloActivos() {
        when(clienteRepository.findByEstadoActivo(true)).thenReturn(List.of(clienteFormal));

        List<ClienteResponseDTO> resultado = clienteService.listarActivos();

        assertThat(resultado).hasSize(1);
        assertThat(resultado.get(0).getIdCliente()).isEqualTo(2);
        verify(clienteRepository).findByEstadoActivo(true);
    }

    @Test
    @DisplayName("listarPorTipoProspecto con esProspecto nulo y soloActivos true delega a listarActivos")
    void listarPorTipoProspecto_esProspectoNuloYSoloActivosTrue_retornaActivos() {
        when(clienteRepository.findByEstadoActivo(true)).thenReturn(List.of(clienteProspecto));

        List<ClienteResponseDTO> resultado = clienteService.listarPorTipoProspecto(null, true);

        assertThat(resultado).hasSize(1);
        verify(clienteRepository).findByEstadoActivo(true);
        verify(clienteRepository, never()).findAll();
    }

    @Test
    @DisplayName("listarPorTipoProspecto con esProspecto nulo y soloActivos false delega a listarTodos")
    void listarPorTipoProspecto_esProspectoNuloYSoloActivosFalse_retornaTodos() {
        when(clienteRepository.findAll()).thenReturn(List.of(clienteProspecto, clienteFormal));

        List<ClienteResponseDTO> resultado = clienteService.listarPorTipoProspecto(null, false);

        assertThat(resultado).hasSize(2);
        verify(clienteRepository).findAll();
    }

    @Test
    @DisplayName("listarPorTipoProspecto con filtro booleano y soloActivos true consulta prospectos activos")
    void listarPorTipoProspecto_esProspectoTrueYSoloActivosTrue_filtraActivos() {
        when(clienteRepository.findByEsProspectoAndEstadoActivo(true, true)).thenReturn(List.of(clienteProspecto));

        List<ClienteResponseDTO> resultado = clienteService.listarPorTipoProspecto(true, true);

        assertThat(resultado).hasSize(1);
        assertThat(resultado.get(0).getEstadoCliente()).isEqualTo("PROSPECTO");
        verify(clienteRepository).findByEsProspectoAndEstadoActivo(true, true);
    }

    @Test
    @DisplayName("listarPorTipoProspecto con soloActivos nulo consulta todos según tipo")
    void listarPorTipoProspecto_esProspectoFalseYSoloActivosNulo_consultaPorTipo() {
        when(clienteRepository.findByEsProspecto(false)).thenReturn(List.of(clienteFormal));

        List<ClienteResponseDTO> resultado = clienteService.listarPorTipoProspecto(false, null);

        assertThat(resultado).hasSize(1);
        assertThat(resultado.get(0).getEstadoCliente()).isEqualTo("CLIENTE");
        verify(clienteRepository).findByEsProspecto(false);
    }

    @Test
    @DisplayName("buscarPorTermino con término vacío o blanco retorna lista general o activa")
    void buscarPorTermino_terminoBlancoYSoloActivosTrue_retornaActivos() {
        when(clienteRepository.findByEstadoActivo(true)).thenReturn(List.of(clienteProspecto));

        List<ClienteResponseDTO> resultado = clienteService.buscarPorTermino("   ", true);

        assertThat(resultado).hasSize(1);
        verify(clienteRepository).findByEstadoActivo(true);
        verify(clienteRepository, never()).findByRazonSocialContainingIgnoreCaseAndEstadoActivo(anyString(), any());
    }

    @Test
    @DisplayName("buscarPorTermino con texto válido y soloActivos true aplica trim y busca activos")
    void buscarPorTermino_terminoValidoYSoloActivosTrue_filtraConTrim() {
        when(clienteRepository.findByRazonSocialContainingIgnoreCaseAndEstadoActivo("Andes", true))
                .thenReturn(List.of(clienteProspecto));

        List<ClienteResponseDTO> resultado = clienteService.buscarPorTermino("  Andes  ", true);

        assertThat(resultado).hasSize(1);
        assertThat(resultado.get(0).getNumeroDocumento()).isEqualTo("20111222333");
        verify(clienteRepository).findByRazonSocialContainingIgnoreCaseAndEstadoActivo("Andes", true);
    }

    @Test
    @DisplayName("buscarPorTermino con texto válido y soloActivos false busca sin filtrar estado")
    void buscarPorTermino_terminoValidoYSoloActivosFalse_buscaTodosCoincidentes() {
        when(clienteRepository.findByRazonSocialContainingIgnoreCase("Pacífico"))
                .thenReturn(List.of(clienteFormal));

        List<ClienteResponseDTO> resultado = clienteService.buscarPorTermino("Pacífico", false);

        assertThat(resultado).hasSize(1);
        verify(clienteRepository).findByRazonSocialContainingIgnoreCase("Pacífico");
    }

    @Test
    @DisplayName("buscarPorId retorna cliente existente o lanza ResourceNotFoundException")
    void buscarPorId_idExistente_retornaCliente() {
        when(clienteRepository.findById(1)).thenReturn(Optional.of(clienteProspecto));

        ClienteResponseDTO resultado = clienteService.buscarPorId(1);

        assertThat(resultado.getIdCliente()).isEqualTo(1);
        assertThat(resultado.getNumeroDocumento()).isEqualTo("20111222333");
    }

    @Test
    @DisplayName("buscarPorId con id inexistente lanza ResourceNotFoundException")
    void buscarPorId_idInexistente_lanzaResourceNotFoundException() {
        when(clienteRepository.findById(99)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> clienteService.buscarPorId(99))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("99");
    }

    @Test
    @DisplayName("buscarPorNumeroDocumento con documento inexistente lanza ResourceNotFoundException")
    void buscarPorNumeroDocumento_documentoInexistente_lanzaResourceNotFoundException() {
        when(clienteRepository.findByNumeroDocumento("20999999999")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> clienteService.buscarPorNumeroDocumento("20999999999"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("20999999999");
    }

    @Test
    @DisplayName("crear con datos válidos aplica valores por defecto, normaliza espacios y audita")
    void crear_datosValidosConOpcionalesNulos_guardaConValoresPorDefectoYAudita() {
        ClienteRequestDTO dto = ClienteRequestDTO.builder()
                .tipoDocumento(null)
                .numeroDocumento(" 20555666777 ")
                .razonSocial(" Exportadora Sur S.A. ")
                .contactoRepresentante(null)
                .direccionFiscal(" Av. Grau 100 ")
                .correoContacto(" ventas@sur.pe ")
                .telefonoContacto(null)
                .estadoCliente("  ")
                .estadoActivo(null)
                .build();

        when(clienteRepository.existsByNumeroDocumento(" 20555666777 ")).thenReturn(false);
        when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> {
            Cliente saved = inv.getArgument(0);
            saved.setIdCliente(10);
            return saved;
        });

        ClienteResponseDTO resultado = clienteService.crear(dto);

        ArgumentCaptor<Cliente> captor = ArgumentCaptor.forClass(Cliente.class);
        verify(clienteRepository).save(captor.capture());
        Cliente entidadGuardada = captor.getValue();

        assertThat(entidadGuardada.getTipoDocumento()).isEqualTo("RUC");
        assertThat(entidadGuardada.getNumeroDocumento()).isEqualTo("20555666777");
        assertThat(entidadGuardada.getRazonSocial()).isEqualTo("Exportadora Sur S.A.");
        assertThat(entidadGuardada.getDireccionFiscal()).isEqualTo("Av. Grau 100");
        assertThat(entidadGuardada.getCorreoContacto()).isEqualTo("ventas@sur.pe");
        assertThat(entidadGuardada.getEstadoCliente()).isEqualTo("PROSPECTO");
        assertThat(entidadGuardada.getEstadoActivo()).isTrue();
        assertThat(resultado.getIdCliente()).isEqualTo(10);

        verify(auditoriaService).registrar(eq("COMERCIAL"), eq("CREAR_CLIENTE"), eq("CLIENTE"),
                eq("10"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("crear con estadoCliente nulo y esProspecto false asigna estado CLIENTE")
    void crear_estadoClienteNuloYEsProspectoFalse_asignaEstadoCliente() {
        ClienteRequestDTO dto = ClienteRequestDTO.builder()
                .numeroDocumento("20666777888")
                .razonSocial("Corporación Aduanera S.A.")
                .correoContacto("corp@aduanera.pe")
                .estadoCliente(null)
                .esProspecto(false)
                .build();

        when(clienteRepository.existsByNumeroDocumento("20666777888")).thenReturn(false);
        when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> {
            Cliente saved = inv.getArgument(0);
            saved.setIdCliente(11);
            return saved;
        });

        ClienteResponseDTO resultado = clienteService.crear(dto);

        ArgumentCaptor<Cliente> captor = ArgumentCaptor.forClass(Cliente.class);
        verify(clienteRepository).save(captor.capture());
        assertThat(captor.getValue().getEstadoCliente()).isEqualTo("CLIENTE");
        assertThat(resultado.getEstadoCliente()).isEqualTo("CLIENTE");
        assertThat(resultado.getEsProspecto()).isFalse();
    }

    @Test
    @DisplayName("crear con número de documento duplicado lanza BadRequestException")
    void crear_numeroDocumentoDuplicado_lanzaBadRequestException() {
        ClienteRequestDTO dto = ClienteRequestDTO.builder()
                .numeroDocumento("20111222333")
                .razonSocial("Duplicada S.A.C.")
                .correoContacto("dup@empresa.pe")
                .build();

        when(clienteRepository.existsByNumeroDocumento("20111222333")).thenReturn(true);

        assertThatThrownBy(() -> clienteService.crear(dto))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("20111222333");

        verify(clienteRepository, never()).save(any());
    }

    @Test
    @DisplayName("actualizar cambia datos y documento único correctamente")
    void actualizar_nuevoDocumentoUnico_actualizaYAudita() {
        ClienteRequestDTO dto = ClienteRequestDTO.builder()
                .tipoDocumento("dni")
                .numeroDocumento(" 44556677 ")
                .razonSocial(" Persona Natural ")
                .contactoRepresentante(" Luis Pérez ")
                .direccionFiscal(" Calle 1 ")
                .correoContacto(" luis@mail.pe ")
                .telefonoContacto(" 999888777 ")
                .estadoCliente(" cliente ")
                .estadoActivo(false)
                .build();

        when(clienteRepository.findById(1)).thenReturn(Optional.of(clienteProspecto));
        when(clienteRepository.existsByNumeroDocumento("44556677")).thenReturn(false);
        when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));

        ClienteResponseDTO resultado = clienteService.actualizar(1, dto);

        assertThat(resultado.getTipoDocumento()).isEqualTo("DNI");
        assertThat(resultado.getNumeroDocumento()).isEqualTo("44556677");
        assertThat(resultado.getRazonSocial()).isEqualTo("Persona Natural");
        assertThat(resultado.getEstadoCliente()).isEqualTo("CLIENTE");
        assertThat(resultado.getEstadoActivo()).isFalse();
        verify(auditoriaService).registrar(eq("COMERCIAL"), eq("ACTUALIZAR_CLIENTE"), eq("CLIENTE"),
                eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("actualizar con nuevo documento ya existente en otro cliente lanza BadRequestException")
    void actualizar_nuevoDocumentoDuplicado_lanzaBadRequestException() {
        ClienteRequestDTO dto = ClienteRequestDTO.builder()
                .numeroDocumento("20444555666")
                .razonSocial("Otra Razón")
                .correoContacto("otro@mail.pe")
                .build();

        when(clienteRepository.findById(1)).thenReturn(Optional.of(clienteProspecto));
        when(clienteRepository.existsByNumeroDocumento("20444555666")).thenReturn(true);

        assertThatThrownBy(() -> clienteService.actualizar(1, dto))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("20444555666");

        verify(clienteRepository, never()).save(any());
    }

    @Test
    @DisplayName("eliminar desactiva lógicamente al cliente y registra auditoría")
    void eliminar_clienteExistente_desactivaEstadoActivo() {
        when(clienteRepository.findById(1)).thenReturn(Optional.of(clienteProspecto));

        clienteService.eliminar(1);

        assertThat(clienteProspecto.getEstadoActivo()).isFalse();
        verify(clienteRepository).save(clienteProspecto);
        verify(auditoriaService).registrar(eq("COMERCIAL"), eq("DESACTIVAR_CLIENTE"), eq("CLIENTE"),
                eq("1"), anyString(), eq("EXITO"));
    }

    @Test
    @DisplayName("reactivar habilita nuevamente al cliente y funciona aunque auditoriaService sea null")
    void reactivar_clienteInactivoSinAuditoria_activaEstadoActivo() {
        clienteService.setAuditoriaService(null);
        clienteProspecto.setEstadoActivo(false);
        when(clienteRepository.findById(1)).thenReturn(Optional.of(clienteProspecto));

        clienteService.reactivar(1);

        assertThat(clienteProspecto.getEstadoActivo()).isTrue();
        verify(clienteRepository).save(clienteProspecto);
    }

    @Test
    @DisplayName("convertirEnCliente formaliza un prospecto a CLIENTE")
    void convertirEnCliente_prospectoExistente_actualizaEstadoACliente() {
        when(clienteRepository.findById(1)).thenReturn(Optional.of(clienteProspecto));
        when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));

        ClienteResponseDTO resultado = clienteService.convertirEnCliente(1);

        assertThat(resultado.getEstadoCliente()).isEqualTo("CLIENTE");
        assertThat(resultado.getEsProspecto()).isFalse();
        verify(auditoriaService).registrar(eq("COMERCIAL"), eq("FORMALIZAR_CLIENTE"), eq("CLIENTE"),
                eq("1"), anyString(), eq("EXITO"));
    }
}
