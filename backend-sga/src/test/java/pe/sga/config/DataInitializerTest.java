package pe.sga.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import pe.sga.entity.CatalogoPuerto;
import pe.sga.entity.CatalogoTipoCarga;
import pe.sga.entity.Cliente;
import pe.sga.entity.Cotizacion;
import pe.sga.entity.CotizacionPago;
import pe.sga.entity.Expediente;
import pe.sga.entity.Sede;
import pe.sga.entity.Usuario;
import pe.sga.entity.UsuarioCliente;
import pe.sga.entity.enums.EstadoCotizacion;
import pe.sga.entity.enums.EstadoPagoCotizacion;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.repository.CatalogoPuertoRepository;
import pe.sga.repository.CatalogoTipoCargaRepository;
import pe.sga.repository.ClienteRepository;
import pe.sga.repository.CotizacionPagoRepository;
import pe.sga.repository.CotizacionRepository;
import pe.sga.repository.ExpedienteRepository;
import pe.sga.repository.SedeRepository;
import pe.sga.repository.UsuarioClienteRepository;
import pe.sga.repository.UsuarioRepository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de DataInitializer")
class DataInitializerTest {

    @Mock
    private SedeRepository sedeRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private CatalogoPuertoRepository puertoRepository;
    @Mock
    private CatalogoTipoCargaRepository tipoCargaRepository;
    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private UsuarioClienteRepository usuarioClienteRepository;
    @Mock
    private CotizacionRepository cotizacionRepository;
    @Mock
    private CotizacionPagoRepository cotizacionPagoRepository;
    @Mock
    private ExpedienteRepository expedienteRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private DataInitializer dataInitializer;

    @Test
    @DisplayName("Debe inicializar sede, catálogos, admin, cuentas portal y 4 operaciones semilla en base vacía")
    void debeInicializarSistemaCompletoCuandoBaseEstaVacia() {
        when(sedeRepository.findAll()).thenReturn(List.of());
        when(sedeRepository.save(any(Sede.class))).thenAnswer(inv -> {
            Sede s = inv.getArgument(0);
            s.setIdSede(1);
            return s;
        });

        when(puertoRepository.count()).thenReturn(0L);
        when(tipoCargaRepository.count()).thenReturn(0L);
        when(usuarioRepository.existsByUsername("admin")).thenReturn(false);
        when(passwordEncoder.encode("Password123!")).thenReturn("hashed-pw");

        AtomicInteger clienteSeq = new AtomicInteger(100);
        when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> {
            Cliente c = inv.getArgument(0);
            c.setIdCliente(clienteSeq.incrementAndGet());
            return c;
        });

        Cliente camposolGuardado = Cliente.builder().idCliente(101).numeroDocumento("20370146994").razonSocial("Camposol S.A.").build();
        Cliente lgGuardado = Cliente.builder().idCliente(102).numeroDocumento("20511894520").razonSocial("LG Electronics Peru S.A.").build();

        when(clienteRepository.findByNumeroDocumento("20370146994"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(camposolGuardado));
        when(clienteRepository.findByNumeroDocumento("20511894520"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(lgGuardado));
        when(clienteRepository.findByNumeroDocumento("20440058771")).thenReturn(Optional.empty());
        when(clienteRepository.findByNumeroDocumento("20300263578")).thenReturn(Optional.empty());

        when(usuarioClienteRepository.findByCliente_IdCliente(any())).thenReturn(Optional.empty());
        when(usuarioClienteRepository.existsByUsername(anyString())).thenReturn(false);

        Usuario admin = Usuario.builder().idUsuario(1).username("admin").rol(RolUsuario.ADMINISTRADOR_TI).build();
        when(expedienteRepository.count()).thenReturn(0L);
        when(usuarioRepository.findByUsername("admin")).thenReturn(Optional.of(admin));
        when(usuarioRepository.findByUsername("comercial")).thenReturn(Optional.empty());
        when(usuarioRepository.findByUsername("contador")).thenReturn(Optional.empty());
        when(usuarioRepository.findByUsername("agente")).thenReturn(Optional.empty());

        when(puertoRepository.findByCodigoPuerto("PECAL-DPW"))
                .thenReturn(Optional.of(CatalogoPuerto.builder().codigoPuerto("PECAL-DPW").build()));
        when(puertoRepository.findByCodigoPuerto("CNSHA"))
                .thenReturn(Optional.of(CatalogoPuerto.builder().codigoPuerto("CNSHA").build()));
        when(tipoCargaRepository.findByCodigo("CARGA_FCL"))
                .thenReturn(Optional.of(CatalogoTipoCarga.builder().codigo("CARGA_FCL").build()));
        when(tipoCargaRepository.findByCodigo("CARGA_REEFER"))
                .thenReturn(Optional.of(CatalogoTipoCarga.builder().codigo("CARGA_REEFER").build()));

        when(expedienteRepository.findByCodigoExpediente(anyString())).thenReturn(Optional.empty());
        when(cotizacionRepository.findByCodigoCotizacion(anyString())).thenReturn(Optional.empty());
        when(cotizacionRepository.save(any(Cotizacion.class))).thenAnswer(inv -> inv.getArgument(0));
        when(cotizacionPagoRepository.existsByCodigoPago(anyString())).thenReturn(false);
        when(expedienteRepository.save(any(Expediente.class))).thenAnswer(inv -> inv.getArgument(0));

        dataInitializer.run();

        verify(sedeRepository).save(any(Sede.class));
        verify(puertoRepository).saveAll(anyList());
        verify(tipoCargaRepository).saveAll(anyList());

        ArgumentCaptor<Usuario> adminCaptor = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarioRepository).save(adminCaptor.capture());
        assertThat(adminCaptor.getValue().getUsername()).isEqualTo("admin");
        assertThat(adminCaptor.getValue().getRol()).isEqualTo(RolUsuario.ADMINISTRADOR_TI);
        assertThat(adminCaptor.getValue().getPasswordHash()).isEqualTo("hashed-pw");

        verify(clienteRepository, times(2)).save(any(Cliente.class));
        verify(usuarioClienteRepository, times(2)).save(any(UsuarioCliente.class));
        verify(passwordEncoder, times(3)).encode("Password123!");

        ArgumentCaptor<Cotizacion> cotCaptor = ArgumentCaptor.forClass(Cotizacion.class);
        verify(cotizacionRepository, times(4)).save(cotCaptor.capture());
        assertThat(cotCaptor.getAllValues())
                .extracting(Cotizacion::getEstado)
                .containsOnly(EstadoCotizacion.APROBADA);

        ArgumentCaptor<CotizacionPago> pagoCaptor = ArgumentCaptor.forClass(CotizacionPago.class);
        verify(cotizacionPagoRepository, times(4)).save(pagoCaptor.capture());
        assertThat(pagoCaptor.getAllValues().get(0).getEstadoPago()).isEqualTo(EstadoPagoCotizacion.APROBADO);
        assertThat(pagoCaptor.getAllValues().get(0).getMontoEquivalentePen())
                .isEqualByComparingTo(new BigDecimal("201562.50"));

        verify(expedienteRepository, times(4)).save(any(Expediente.class));
    }

    @Test
    @DisplayName("Debe ser idempotente y no crear registros duplicados cuando los datos ya existen")
    void debeSerIdempotenteCuandoDatosYaExisten() {
        Sede sedeExistente = Sede.builder().idSede(1).codigoSede("SED-CORP-01").build();
        Cliente camposol = Cliente.builder().idCliente(10).numeroDocumento("20370146994").build();
        Cliente lg = Cliente.builder().idCliente(11).numeroDocumento("20511894520").build();

        when(sedeRepository.findAll()).thenReturn(List.of(sedeExistente));
        when(puertoRepository.count()).thenReturn(2L);
        when(tipoCargaRepository.count()).thenReturn(2L);
        when(usuarioRepository.existsByUsername("admin")).thenReturn(true);
        when(clienteRepository.findByNumeroDocumento("20370146994")).thenReturn(Optional.of(camposol));
        when(clienteRepository.findByNumeroDocumento("20511894520")).thenReturn(Optional.of(lg));
        when(usuarioClienteRepository.findByCliente_IdCliente(10))
                .thenReturn(Optional.of(UsuarioCliente.builder().idUsuarioCliente(1).build()));
        when(usuarioClienteRepository.findByCliente_IdCliente(11))
                .thenReturn(Optional.of(UsuarioCliente.builder().idUsuarioCliente(2).build()));
        when(expedienteRepository.count()).thenReturn(4L);

        dataInitializer.run();

        verify(sedeRepository, never()).save(any());
        verify(puertoRepository, never()).saveAll(anyList());
        verify(tipoCargaRepository, never()).saveAll(anyList());
        verify(usuarioRepository, never()).save(any());
        verify(clienteRepository, never()).save(any());
        verify(usuarioClienteRepository, never()).save(any());
        verifyNoInteractions(cotizacionRepository, cotizacionPagoRepository, passwordEncoder);
        verify(expedienteRepository, never()).save(any());
    }

    @Test
    @DisplayName("No debe crear operaciones demo si falta el usuario admin aunque no haya expedientes")
    void noDebeCrearOperacionesDemoSiFaltaAdmin() {
        Sede sedeExistente = Sede.builder().idSede(1).codigoSede("SED-CORP-01").build();
        Cliente camposol = Cliente.builder().idCliente(10).numeroDocumento("20370146994").build();
        Cliente lg = Cliente.builder().idCliente(11).numeroDocumento("20511894520").build();

        when(sedeRepository.findAll()).thenReturn(List.of(sedeExistente));
        when(puertoRepository.count()).thenReturn(1L);
        when(tipoCargaRepository.count()).thenReturn(1L);
        when(usuarioRepository.existsByUsername("admin")).thenReturn(true);
        when(clienteRepository.findByNumeroDocumento("20370146994")).thenReturn(Optional.of(camposol));
        when(clienteRepository.findByNumeroDocumento("20511894520")).thenReturn(Optional.of(lg));
        when(clienteRepository.findByNumeroDocumento("20440058771")).thenReturn(Optional.empty());
        when(clienteRepository.findByNumeroDocumento("20300263578")).thenReturn(Optional.empty());
        when(usuarioClienteRepository.findByCliente_IdCliente(any()))
                .thenReturn(Optional.of(UsuarioCliente.builder().build()));
        when(expedienteRepository.count()).thenReturn(0L);
        when(usuarioRepository.findByUsername("admin")).thenReturn(Optional.empty());

        dataInitializer.run();

        verifyNoInteractions(cotizacionRepository, cotizacionPagoRepository);
        verify(expedienteRepository, never()).save(any());
    }

    @Test
    @DisplayName("Debe omitir creación de UsuarioCliente si ya existe username aunque no esté vinculado por cliente")
    void debeOmitirUsuarioClienteSiUsernameYaExiste() {
        Sede sedeExistente = Sede.builder().idSede(1).codigoSede("SED-CORP-01").build();
        Cliente camposol = Cliente.builder().idCliente(10).numeroDocumento("20370146994").build();
        Cliente lg = Cliente.builder().idCliente(11).numeroDocumento("20511894520").build();

        when(sedeRepository.findAll()).thenReturn(List.of(sedeExistente));
        when(puertoRepository.count()).thenReturn(1L);
        when(tipoCargaRepository.count()).thenReturn(1L);
        when(usuarioRepository.existsByUsername("admin")).thenReturn(true);
        when(clienteRepository.findByNumeroDocumento("20370146994")).thenReturn(Optional.of(camposol));
        when(clienteRepository.findByNumeroDocumento("20511894520")).thenReturn(Optional.of(lg));
        when(usuarioClienteRepository.findByCliente_IdCliente(any())).thenReturn(Optional.empty());
        when(usuarioClienteRepository.existsByUsername("20370146994")).thenReturn(true);
        when(usuarioClienteRepository.existsByUsername("20511894520")).thenReturn(true);
        when(expedienteRepository.count()).thenReturn(1L);

        dataInitializer.run();

        verify(usuarioClienteRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
    }
}
