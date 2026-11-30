package pe.sga.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.sga.dto.request.CotizacionRequestDTO;
import pe.sga.dto.request.CotizacionRevisionDTO;
import pe.sga.dto.response.CotizacionResponseDTO;
import pe.sga.entity.*;
import pe.sga.entity.enums.EstadoCotizacion;
import pe.sga.entity.enums.EstadoPagoCotizacion;
import pe.sga.entity.enums.RolUsuario;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.repository.*;
import pe.sga.service.IAuditoriaService;
import pe.sga.service.ICotizacionService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class CotizacionServiceImpl implements ICotizacionService {

    private final CotizacionRepository cotizacionRepository;
    private final ClienteRepository clienteRepository;
    private final UsuarioRepository usuarioRepository;
    private final CatalogoMercanciaRepository mercanciaRepository;
    private final CatalogoTipoCargaRepository tipoCargaRepository;
    private final CatalogoPuertoRepository puertoRepository;
    private final ExpedienteRepository expedienteRepository;
    private final CotizacionPagoRepository cotizacionPagoRepository;
    private final UsuarioClienteRepository usuarioClienteRepository;
    private final NotificacionClienteRepository notificacionClienteRepository;
    private final PasswordEncoder passwordEncoder;
    private IAuditoriaService auditoriaService;
    private CatalogoResolucionService catalogoResolucionService;

    @Autowired(required = false)
    public void setAuditoriaService(IAuditoriaService auditoriaService) {
        this.auditoriaService = auditoriaService;
    }

    @Autowired(required = false)
    public void setCatalogoResolucionService(CatalogoResolucionService catalogoResolucionService) {
        this.catalogoResolucionService = catalogoResolucionService;
    }

    private void auditar(String modulo, String accion, Integer idCot, String detalle) {
        if (auditoriaService != null) {
            auditoriaService.registrar(modulo, accion, "COTIZACION",
                    idCot != null ? String.valueOf(idCot) : null, detalle, "EXITO");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<CotizacionResponseDTO> listar(
            Boolean soloActivas,
            EstadoCotizacion estado,
            Integer idCliente,
            Integer idUsuarioComercial,
            Usuario usuarioActual
    ) {
        Integer ownerFilterId = esAgenteComercialRestringido(usuarioActual)
                ? usuarioActual.getIdUsuario()
                : idUsuarioComercial;

        List<Cotizacion> base;
        if (ownerFilterId != null) {
            base = cotizacionRepository.findByUsuarioComercial_IdUsuario(ownerFilterId);
        } else if (idCliente != null) {
            base = cotizacionRepository.findByCliente_IdCliente(idCliente);
        } else if (estado != null) {
            base = cotizacionRepository.findByEstado(estado);
        } else if (Boolean.TRUE.equals(soloActivas)) {
            base = cotizacionRepository.findByEstadoNot(EstadoCotizacion.ANULADA);
        } else {
            base = cotizacionRepository.findAll();
        }

        List<Cotizacion> filtradas = base.stream()
                .filter(c -> idCliente == null || (c.getCliente() != null && idCliente.equals(c.getCliente().getIdCliente())))
                .filter(c -> estado == null || c.getEstado() == estado)
                .filter(c -> !Boolean.TRUE.equals(soloActivas) || c.getEstado() != EstadoCotizacion.ANULADA)
                .toList();

        return mapListToResponse(filtradas);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CotizacionResponseDTO> listarSinAsignar() {
        List<Cotizacion> sinAsignar = cotizacionRepository.findByUsuarioComercialIsNullAndEstadoNot(EstadoCotizacion.ANULADA);
        return mapListToResponse(sinAsignar);
    }

    @Override
    @Transactional(readOnly = true)
    public CotizacionResponseDTO buscarPorId(Integer id, Usuario usuarioActual) {
        Cotizacion cotizacion = cotizacionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cotización no encontrada con id: " + id));
        validarAccesoCotizacion(cotizacion, usuarioActual, true);
        return mapToResponse(cotizacion);
    }

    @Override
    @Transactional(readOnly = true)
    public CotizacionResponseDTO buscarPorCodigo(String codigoCotizacion, Usuario usuarioActual) {
        Cotizacion cotizacion = cotizacionRepository.findByCodigoCotizacion(codigoCotizacion)
                .orElseThrow(() -> new ResourceNotFoundException("Cotización no encontrada con código: " + codigoCotizacion));
        validarAccesoCotizacion(cotizacion, usuarioActual, true);
        return mapToResponse(cotizacion);
    }

    @Override
    @Transactional
    public CotizacionResponseDTO crear(CotizacionRequestDTO dto, Usuario usuarioActual) {
        Cliente cliente = clienteRepository.findById(dto.getIdCliente())
                .orElseThrow(() -> new ResourceNotFoundException("Cliente no encontrado con id: " + dto.getIdCliente()));

        Usuario usuarioComercial = resolverUsuarioComercialCreacion(dto, usuarioActual);

        CatalogoMercancia mercancia = null;
        if (dto.getIdMercancia() != null) {
            mercancia = mercanciaRepository.findById(dto.getIdMercancia())
                    .orElseThrow(() -> new ResourceNotFoundException("Mercancía no encontrada con id: " + dto.getIdMercancia()));
        }

        CatalogoTipoCarga tipoCarga = null;
        if (dto.getIdTipoCarga() != null) {
            tipoCarga = tipoCargaRepository.findById(dto.getIdTipoCarga())
                    .orElseThrow(() -> new ResourceNotFoundException("Tipo de carga no encontrado con id: " + dto.getIdTipoCarga()));
        }

        CatalogoPuerto puertoEnvio = null;
        if (dto.getIdPuertoEnvio() != null) {
            puertoEnvio = puertoRepository.findById(dto.getIdPuertoEnvio())
                    .orElseThrow(() -> new ResourceNotFoundException("Puerto de envío no encontrado con id: " + dto.getIdPuertoEnvio()));
        }

        CatalogoPuerto puertoDestino = null;
        if (dto.getIdPuertoDestino() != null) {
            puertoDestino = puertoRepository.findById(dto.getIdPuertoDestino())
                    .orElseThrow(() -> new ResourceNotFoundException("Puerto de destino no encontrado con id: " + dto.getIdPuertoDestino()));
        }

        String codigo = dto.getCodigoCotizacion();
        if (codigo == null || codigo.trim().isEmpty()) {
            codigo = generarCodigoCotizacion();
        } else {
            codigo = codigo.trim().toUpperCase();
            if (cotizacionRepository.existsByCodigoCotizacion(codigo)) {
                throw new BadRequestException("El código de cotización ya existe: " + codigo);
            }
        }

        LocalDate fecha = dto.getFechaEmision() != null ? dto.getFechaEmision() : LocalDate.now();

        EstadoCotizacion estadoInicial = dto.getEstado() != null ? dto.getEstado() : EstadoCotizacion.PENDIENTE;
        if (esAgenteComercialRestringido(usuarioActual) && estadoInicial == EstadoCotizacion.APROBADA) {
            estadoInicial = EstadoCotizacion.PENDIENTE;
        }

        Cotizacion cotizacion = Cotizacion.builder()
                .codigoCotizacion(codigo)
                .cliente(cliente)
                .usuarioComercial(usuarioComercial)
                .mercancia(mercancia)
                .tipoCarga(tipoCarga)
                .regimenAduanero(dto.getRegimenAduanero() != null ? dto.getRegimenAduanero().trim().toUpperCase() : "IMPORTACION_DEFINITIVA")
                .puertoEnvio(puertoEnvio)
                .puertoDestino(puertoDestino)
                .servicioTransporte(dto.getServicioTransporte() != null ? dto.getServicioTransporte() : false)
                .origenDepartamento(dto.getOrigenDepartamento())
                .origenProvincia(dto.getOrigenProvincia())
                .destinoDepartamento(dto.getDestinoDepartamento())
                .destinoProvincia(dto.getDestinoProvincia())
                .costoTransporteInterno(dto.getCostoTransporteInterno() != null ? dto.getCostoTransporteInterno() : BigDecimal.ZERO)
                .fechaEmision(fecha)
                .validezDias(dto.getValidezDias() != null ? dto.getValidezDias() : 15)
                .estado(estadoInicial)
                .observaciones(dto.getObservaciones())
                .build();

        calcularValoresEconomicos(cotizacion, dto);
        if (catalogoResolucionService != null) {
            catalogoResolucionService.enriquecerCotizacion(cotizacion);
        }

        Cotizacion guardada = cotizacionRepository.save(cotizacion);
        if (guardada.getEstado() == EstadoCotizacion.APROBADA) {
            autoFormalizarCliente(guardada.getCliente(), guardada);
        }
        auditar("COMERCIAL", "CREAR_COTIZACION", guardada.getIdCotizacion(),
                "Cotización " + guardada.getCodigoCotizacion() + " (" + guardada.getEstado() + ") por " + guardada.getTotalCotizado());

        return mapToResponse(guardada);
    }

    @Override
    @Transactional
    public CotizacionResponseDTO actualizar(Integer id, CotizacionRequestDTO dto, Usuario usuarioActual) {
        Cotizacion cotizacion = cotizacionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cotización no encontrada con id: " + id));

        if (cotizacion.getUsuarioComercial() == null) {
            Usuario asesorDestino = resolverUsuarioComercialCreacion(dto, usuarioActual);
            int claimed = cotizacionRepository.asignarSiSinAsignar(id, asesorDestino);
            if (claimed == 0) {
                Cotizacion existente = cotizacionRepository.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Cotización no encontrada con id: " + id));
                if (existente.getEstado() == EstadoCotizacion.ANULADA) {
                    throw new BadRequestException("No se puede editar una cotización anulada");
                }
                String asignadoA = existente.getUsuarioComercial() != null
                        ? ": " + existente.getUsuarioComercial().getNombreCompleto()
                        : "";
                throw new BadRequestException("Esta solicitud ya fue tomada por otro asesor comercial" + asignadoA);
            }
            cotizacion = cotizacionRepository.findById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Cotización no encontrada con id: " + id));
        } else {
            validarAccesoCotizacion(cotizacion, usuarioActual, false);
        }

        if (cotizacion.getEstado() == EstadoCotizacion.APROBADA || cotizacion.getEstado() == EstadoCotizacion.ANULADA) {
            throw new BadRequestException("No se puede editar una cotización en estado: " + cotizacion.getEstado());
        }

        if (dto.getIdCliente() != null && !dto.getIdCliente().equals(cotizacion.getCliente().getIdCliente())) {
            Cliente nuevoCliente = clienteRepository.findById(dto.getIdCliente())
                    .orElseThrow(() -> new ResourceNotFoundException("Cliente no encontrado con id: " + dto.getIdCliente()));
            cotizacion.setCliente(nuevoCliente);
        }

        if (dto.getIdMercancia() != null) {
            CatalogoMercancia m = mercanciaRepository.findById(dto.getIdMercancia())
                    .orElseThrow(() -> new ResourceNotFoundException("Mercancía no encontrada con id: " + dto.getIdMercancia()));
            cotizacion.setMercancia(m);
        }

        if (dto.getIdTipoCarga() != null) {
            CatalogoTipoCarga tc = tipoCargaRepository.findById(dto.getIdTipoCarga())
                    .orElseThrow(() -> new ResourceNotFoundException("Tipo de carga no encontrado con id: " + dto.getIdTipoCarga()));
            cotizacion.setTipoCarga(tc);
        }

        if (dto.getIdPuertoEnvio() != null) {
            CatalogoPuerto pe = puertoRepository.findById(dto.getIdPuertoEnvio())
                    .orElseThrow(() -> new ResourceNotFoundException("Puerto de envío no encontrado con id: " + dto.getIdPuertoEnvio()));
            cotizacion.setPuertoEnvio(pe);
        }

        if (dto.getIdPuertoDestino() != null) {
            CatalogoPuerto pd = puertoRepository.findById(dto.getIdPuertoDestino())
                    .orElseThrow(() -> new ResourceNotFoundException("Puerto de destino no encontrado con id: " + dto.getIdPuertoDestino()));
            cotizacion.setPuertoDestino(pd);
        }

        if (dto.getRegimenAduanero() != null) cotizacion.setRegimenAduanero(dto.getRegimenAduanero());
        if (dto.getServicioTransporte() != null) cotizacion.setServicioTransporte(dto.getServicioTransporte());
        if (dto.getOrigenDepartamento() != null) cotizacion.setOrigenDepartamento(dto.getOrigenDepartamento());
        if (dto.getOrigenProvincia() != null) cotizacion.setOrigenProvincia(dto.getOrigenProvincia());
        if (dto.getDestinoDepartamento() != null) cotizacion.setDestinoDepartamento(dto.getDestinoDepartamento());
        if (dto.getDestinoProvincia() != null) cotizacion.setDestinoProvincia(dto.getDestinoProvincia());
        if (dto.getCostoTransporteInterno() != null) cotizacion.setCostoTransporteInterno(dto.getCostoTransporteInterno());
        if (dto.getValidezDias() != null) cotizacion.setValidezDias(dto.getValidezDias());
        if (dto.getObservaciones() != null) cotizacion.setObservaciones(dto.getObservaciones());

        // Regla de Negocio BPMN: Si una cotización estaba OBSERVADA y el asesor comercial realiza la corrección,
        // se restablece automáticamente a PENDIENTE para que reingrese a la bandeja de supervisión aduanera.
        if (cotizacion.getEstado() == EstadoCotizacion.OBSERVADA) {
            cotizacion.setEstado(EstadoCotizacion.PENDIENTE);
            String notaCorreccion = "Corrección subsanada por ventas el " + LocalDate.now() + ". Reingresada a bandeja de supervisión aduanera.";
            cotizacion.setObservaciones(cotizacion.getObservaciones() != null 
                    ? cotizacion.getObservaciones() + " | " + notaCorreccion 
                    : notaCorreccion);
            log.info("Cotización {} corregida por el área comercial y reingresada a PENDIENTE para supervisión", cotizacion.getCodigoCotizacion());
        }

        calcularValoresEconomicos(cotizacion, dto);
        if (catalogoResolucionService != null) {
            catalogoResolucionService.enriquecerCotizacion(cotizacion);
        }

        Cotizacion guardada = cotizacionRepository.save(cotizacion);
        if (guardada.getEstado() == EstadoCotizacion.APROBADA) {
            autoFormalizarCliente(guardada.getCliente(), guardada);
        }
        auditar("COMERCIAL", "ACTUALIZAR_COTIZACION", guardada.getIdCotizacion(),
                "Edición de cotización " + guardada.getCodigoCotizacion() + " (estado: " + guardada.getEstado() + ")");

        return mapToResponse(guardada);
    }

    @Override
    @Transactional
    public CotizacionResponseDTO revisarTecnicamente(Integer id, CotizacionRevisionDTO dto) {
        Cotizacion cotizacion = cotizacionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cotización no encontrada con id: " + id));

        if (cotizacion.getEstado() == EstadoCotizacion.ANULADA) {
            throw new BadRequestException("No se puede revisar técnicamente una cotización anulada");
        }

        Usuario agenteRevisor = usuarioRepository.findById(dto.getIdAgenteRevisor())
                .orElseThrow(() -> new ResourceNotFoundException("Agente aduanero revisor no encontrado con id: " + dto.getIdAgenteRevisor()));

        if (dto.getEstado() != EstadoCotizacion.APROBADA &&
            dto.getEstado() != EstadoCotizacion.OBSERVADA &&
            dto.getEstado() != EstadoCotizacion.RECHAZADA) {
            throw new BadRequestException("El estado de revisión debe ser APROBADA, OBSERVADA o RECHAZADA");
        }

        if (dto.getEstado() == EstadoCotizacion.APROBADA) {
            validarCotizacionAprobable(cotizacion);
        }

        if (dto.getEstado() == EstadoCotizacion.OBSERVADA && (dto.getMotivoObservacion() == null || dto.getMotivoObservacion().trim().isEmpty())) {
            throw new BadRequestException("Debe ingresar el motivo de observación para la cotización");
        }

        cotizacion.setAgenteRevisor(agenteRevisor);
        cotizacion.setFechaRevision(LocalDateTime.now());
        cotizacion.setEstado(dto.getEstado());
        cotizacion.setMotivoObservacion(dto.getMotivoObservacion());
        if (dto.getObservaciones() != null) {
            cotizacion.setObservaciones(dto.getObservaciones());
        }

        Cotizacion guardada = cotizacionRepository.save(cotizacion);
        if (guardada.getEstado() == EstadoCotizacion.APROBADA) {
            autoFormalizarCliente(guardada.getCliente(), guardada);
        } else if (guardada.getEstado() == EstadoCotizacion.OBSERVADA) {
            // Regla de Negocio BPMN: ¿Tiene Usuario?
            // El usuario solo se crea cuando la primera cotización se aprueba.
            // Si ya cuenta con usuario, se emite Not. observ. cotiz. al portal B2B.
            // Si NO tiene usuario, no se emite al portal: la comunicación y subsanación es presencial/directa con el vendedor.
            if (guardada.getCliente() != null) {
                Optional<UsuarioCliente> usuarioOpt = usuarioClienteRepository.findByCliente_IdCliente(guardada.getCliente().getIdCliente());
                if (usuarioOpt.isPresent()) {
                    NotificacionCliente notifObservada = NotificacionCliente.builder()
                            .cliente(guardada.getCliente())
                            .titulo("Cotización Observada: " + guardada.getCodigoCotizacion())
                            .mensaje("Su cotización presenta observaciones de supervisión técnica aduanera: \"" + dto.getMotivoObservacion() + "\". Su asesor comercial asignado le contactará para coordinar la rectificación.")
                            .tipo("COTIZACION_OBSERVADA")
                            .leido(false)
                            .enlace("/cotizaciones")
                            .fechaCreacion(LocalDateTime.now())
                            .build();
                    notificacionClienteRepository.save(notifObservada);
                    log.info("Notificación de cotización observada emitida al portal B2B para cliente ID {}", guardada.getCliente().getIdCliente());
                } else {
                    log.info("Cotización {} observada para cliente sin usuario B2B (ID: {}). Atención y subsanación presencial con el vendedor.",
                            guardada.getCodigoCotizacion(), guardada.getCliente().getIdCliente());
                }
            }
        }

        auditar("ADUANAS", "REVISAR_COTIZACION_" + guardada.getEstado().name(), guardada.getIdCotizacion(),
                "Revisión técnica " + guardada.getCodigoCotizacion() + " → " + guardada.getEstado());

        return mapToResponse(guardada);
    }

    @Override
    @Transactional
    public CotizacionResponseDTO enviarAGestionAduanera(Integer id, Usuario usuarioActual) {
        Cotizacion cotizacion = cotizacionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cotización no encontrada con id: " + id));

        validarAccesoCotizacion(cotizacion, usuarioActual, false);

        if (cotizacion.getEstado() != EstadoCotizacion.PENDIENTE && cotizacion.getEstado() != EstadoCotizacion.OBSERVADA) {
            throw new BadRequestException("Solo se pueden enviar a Gestión Aduanera cotizaciones en estado PENDIENTE u OBSERVADA.");
        }
        if (cotizacion.getTotalCotizado() == null || cotizacion.getTotalCotizado().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("Complete la liquidación económica (mayor a $0.00) antes de enviar a Gestión Aduanera.");
        }

        cotizacion.setEstado(EstadoCotizacion.EN_REVISION);
        String nota = "Enviada formalmente a Gestión Aduanera el " + LocalDateTime.now();
        cotizacion.setObservaciones(cotizacion.getObservaciones() != null
                ? cotizacion.getObservaciones() + " | " + nota
                : nota);

        Cotizacion guardada = cotizacionRepository.save(cotizacion);
        auditar("COMERCIAL", "ENVIAR_A_ADUANAS", guardada.getIdCotizacion(),
                "Cotización " + guardada.getCodigoCotizacion() + " enviada a Gestión Aduanera (EN_REVISION)");
        return mapToResponse(guardada);
    }

    @Override
    @Transactional
    public CotizacionResponseDTO cambiarEstado(Integer id, EstadoCotizacion estado, String motivoObservacion) {
        Cotizacion cotizacion = cotizacionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cotización no encontrada con id: " + id));

        if (cotizacion.getEstado() == EstadoCotizacion.ANULADA) {
            throw new BadRequestException("No se puede cambiar el estado de una cotización anulada");
        }

        if (estado == EstadoCotizacion.APROBADA) {
            validarCotizacionAprobable(cotizacion);
        }

        cotizacion.setEstado(estado);
        if (motivoObservacion != null) {
            cotizacion.setMotivoObservacion(motivoObservacion);
        }

        Cotizacion guardada = cotizacionRepository.save(cotizacion);
        if (guardada.getEstado() == EstadoCotizacion.APROBADA) {
            autoFormalizarCliente(guardada.getCliente(), guardada);
        } else if (guardada.getEstado() == EstadoCotizacion.OBSERVADA) {
            if (guardada.getCliente() != null) {
                Optional<UsuarioCliente> usuarioOpt = usuarioClienteRepository.findByCliente_IdCliente(guardada.getCliente().getIdCliente());
                if (usuarioOpt.isPresent()) {
                    NotificacionCliente notifObservada = NotificacionCliente.builder()
                            .cliente(guardada.getCliente())
                            .titulo("Cotización Observada: " + guardada.getCodigoCotizacion())
                            .mensaje("Su cotización presenta observaciones técnicas: \"" + (motivoObservacion != null ? motivoObservacion : "Requiere rectificación documentaria") + "\".")
                            .tipo("COTIZACION_OBSERVADA")
                            .leido(false)
                            .enlace("/cotizaciones")
                            .fechaCreacion(LocalDateTime.now())
                            .build();
                    notificacionClienteRepository.save(notifObservada);
                }
            }
        }
        auditar("ADUANAS", "CAMBIAR_ESTADO_COTIZACION", guardada.getIdCotizacion(),
                "Cotización " + guardada.getCodigoCotizacion() + " → " + guardada.getEstado());

        return mapToResponse(guardada);
    }

    @Override
    @Transactional
    public CotizacionResponseDTO asignarAsesor(Integer id, Integer idUsuarioComercial, Usuario usuarioActual) {
        if (usuarioActual == null || usuarioActual.getIdUsuario() == null) {
            throw new AccessDeniedException("Usuario autenticado requerido para asignar cotizaciones");
        }

        if (esAgenteComercialRestringido(usuarioActual)) {
            int updated = cotizacionRepository.asignarSiSinAsignar(id, usuarioActual);
            if (updated == 0) {
                Cotizacion existente = cotizacionRepository.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Cotización no encontrada con id: " + id));
                if (existente.getEstado() == EstadoCotizacion.ANULADA) {
                    throw new BadRequestException("No se puede asignar una cotización anulada");
                }
                String asignadoA = existente.getUsuarioComercial() != null
                        ? ": " + existente.getUsuarioComercial().getNombreCompleto()
                        : "";
                throw new BadRequestException("Esta solicitud ya fue tomada por otro asesor comercial" + asignadoA);
            }
            Cotizacion asignada = cotizacionRepository.findById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Cotización no encontrada con id: " + id));
            log.info("Cotización {} reclamada por asesor comercial {} (ID: {})",
                    asignada.getCodigoCotizacion(), usuarioActual.getUsername(), usuarioActual.getIdUsuario());
            auditar("COMERCIAL", "ASIGNAR_COTIZACION", asignada.getIdCotizacion(),
                    "Cotización " + asignada.getCodigoCotizacion() + " reclamada por @" + usuarioActual.getUsername());
            return mapToResponse(asignada);
        }

        Cotizacion cotizacion = cotizacionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cotización no encontrada con id: " + id));

        if (cotizacion.getEstado() == EstadoCotizacion.ANULADA) {
            throw new BadRequestException("No se puede asignar una cotización anulada");
        }

        Integer targetId = idUsuarioComercial != null ? idUsuarioComercial : usuarioActual.getIdUsuario();
        Usuario asesorDestino = usuarioRepository.findById(targetId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario comercial no encontrado con id: " + targetId));

        if (!Boolean.TRUE.equals(asesorDestino.getEstadoActivo())) {
            throw new BadRequestException("El asesor comercial seleccionado se encuentra inactivo");
        }

        cotizacion.setUsuarioComercial(asesorDestino);
        Cotizacion guardada = cotizacionRepository.save(cotizacion);
        log.info("Cotización {} asignada a {} por usuario {}",
                guardada.getCodigoCotizacion(), asesorDestino.getUsername(), usuarioActual.getUsername());
        auditar("COMERCIAL", "ASIGNAR_COTIZACION", guardada.getIdCotizacion(),
                "Cotización " + guardada.getCodigoCotizacion() + " asignada a @" + asesorDestino.getUsername());
        return mapToResponse(guardada);
    }

    @Override
    @Transactional
    public void anular(Integer id, Usuario usuarioActual) {
        Cotizacion cotizacion = cotizacionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cotización no encontrada con id: " + id));
        validarAccesoCotizacion(cotizacion, usuarioActual, false);
        cotizacion.setEstado(EstadoCotizacion.ANULADA);
        cotizacionRepository.save(cotizacion);
        auditar("COMERCIAL", "ANULAR_COTIZACION", id, "Anulación de cotización " + cotizacion.getCodigoCotizacion());
    }

    @Override
    @Transactional
    public void eliminar(Integer id, Usuario usuarioActual) {
        // Borrado lógico estándar
        anular(id, usuarioActual);
    }

    private boolean esAgenteComercialRestringido(Usuario usuarioActual) {
        return usuarioActual != null && usuarioActual.getRol() == RolUsuario.AGENTE_COMERCIAL;
    }

    private void validarCotizacionAprobable(Cotizacion cotizacion) {
        if (cotizacion.getUsuarioComercial() == null
                || cotizacion.getTotalCotizado() == null
                || cotizacion.getTotalCotizado().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("La cotización debe contar con asesor comercial asignado y liquidación económica mayor a $0.00 antes de aprobarse");
        }
    }

    private void validarAccesoCotizacion(Cotizacion cotizacion, Usuario usuarioActual, boolean permitirSinAsignar) {
        if (!esAgenteComercialRestringido(usuarioActual)) {
            return;
        }
        if (cotizacion.getUsuarioComercial() == null) {
            if (permitirSinAsignar) {
                return;
            }
            throw new AccessDeniedException("Debe tomar esta solicitud antes de editarla o anularla");
        }
        if (!cotizacion.getUsuarioComercial().getIdUsuario().equals(usuarioActual.getIdUsuario())) {
            throw new AccessDeniedException("No tiene permisos para acceder a la cotización de otro asesor comercial");
        }
    }

    private Usuario resolverUsuarioComercialCreacion(CotizacionRequestDTO dto, Usuario usuarioActual) {
        if (esAgenteComercialRestringido(usuarioActual)) {
            return usuarioRepository.findById(usuarioActual.getIdUsuario())
                    .orElseThrow(() -> new ResourceNotFoundException("Usuario comercial no encontrado con id: " + usuarioActual.getIdUsuario()));
        }
        if (dto != null && dto.getIdUsuarioComercial() != null) {
            Optional<Usuario> usuarioOpt = usuarioRepository.findById(dto.getIdUsuarioComercial());
            if (usuarioOpt.isPresent() && Boolean.TRUE.equals(usuarioOpt.get().getEstadoActivo())) {
                return usuarioOpt.get();
            }
        }
        if (usuarioActual != null && usuarioActual.getIdUsuario() != null) {
            return usuarioRepository.findById(usuarioActual.getIdUsuario())
                    .orElseThrow(() -> new ResourceNotFoundException("Usuario comercial no encontrado con id: " + usuarioActual.getIdUsuario()));
        }
        throw new BadRequestException("El idUsuarioComercial es obligatorio");
    }

    private String generarCodigoCotizacion() {
        int year = LocalDate.now().getYear();
        long count = cotizacionRepository.count() + 1;
        String codigo;
        do {
            codigo = String.format("COT-%d-%04d", year, count);
            count++;
        } while (cotizacionRepository.existsByCodigoCotizacion(codigo));
        return codigo;
    }

    private void calcularValoresEconomicos(Cotizacion cotizacion, CotizacionRequestDTO dto) {
        BigDecimal fob = dto.getValorFob() != null ? dto.getValorFob() : (cotizacion.getValorFob() != null ? cotizacion.getValorFob() : BigDecimal.ZERO);
        BigDecimal flete = dto.getMontoFleteEstimado() != null ? dto.getMontoFleteEstimado() : (cotizacion.getMontoFleteEstimado() != null ? cotizacion.getMontoFleteEstimado() : BigDecimal.ZERO);
        BigDecimal honorarios = dto.getMontoHonorariosEstimado() != null ? dto.getMontoHonorariosEstimado() : (cotizacion.getMontoHonorariosEstimado() != null ? cotizacion.getMontoHonorariosEstimado() : BigDecimal.ZERO);
        String regimen = cotizacion.getRegimenAduanero() != null ? cotizacion.getRegimenAduanero().trim().toUpperCase() : "IMPORTACION_DEFINITIVA";

        // Transporte terrestre local SGA
        boolean conTransporte = Boolean.TRUE.equals(cotizacion.getServicioTransporte());
        BigDecimal costoTransporte = BigDecimal.ZERO;
        if (conTransporte) {
            costoTransporte = dto.getCostoTransporteInterno() != null
                    ? dto.getCostoTransporteInterno()
                    : (cotizacion.getCostoTransporteInterno() != null ? cotizacion.getCostoTransporteInterno() : BigDecimal.ZERO);
            if (dto.getOrigenDepartamento() != null) cotizacion.setOrigenDepartamento(dto.getOrigenDepartamento().trim().toUpperCase());
            if (dto.getOrigenProvincia() != null) cotizacion.setOrigenProvincia(dto.getOrigenProvincia().trim().toUpperCase());
            if (dto.getDestinoDepartamento() != null) cotizacion.setDestinoDepartamento(dto.getDestinoDepartamento().trim().toUpperCase());
            if (dto.getDestinoProvincia() != null) cotizacion.setDestinoProvincia(dto.getDestinoProvincia().trim().toUpperCase());
            cotizacion.setCostoTransporteInterno(costoTransporte);
        } else {
            cotizacion.setOrigenDepartamento(null);
            cotizacion.setOrigenProvincia(null);
            cotizacion.setDestinoDepartamento(null);
            cotizacion.setDestinoProvincia(null);
            cotizacion.setCostoTransporteInterno(BigDecimal.ZERO);
            costoTransporte = BigDecimal.ZERO;
        }

        cotizacion.setValorFob(fob);
        cotizacion.setMontoFleteEstimado(flete);
        cotizacion.setMontoHonorariosEstimado(honorarios);

        if ("EXPORTACION_DEFINITIVA".equals(regimen)) {
            cotizacion.setMontoSeguroEstimado(dto.getMontoSeguroEstimado() != null ? dto.getMontoSeguroEstimado() : BigDecimal.ZERO);
            cotizacion.setTasaAdValorem(BigDecimal.ZERO);
            cotizacion.setTasaPercepcion(BigDecimal.ZERO);
            cotizacion.setMontoTributosEstimado(BigDecimal.ZERO);
            BigDecimal total = flete.add(honorarios).add(costoTransporte).setScale(2, RoundingMode.HALF_UP);
            cotizacion.setTotalCotizado(dto.getTotalCotizado() != null && dto.getTotalCotizado().compareTo(BigDecimal.ZERO) > 0 ? dto.getTotalCotizado() : total);
        } else {
            BigDecimal seguro;
            if (dto.getMontoSeguroEstimado() != null && dto.getMontoSeguroEstimado().compareTo(BigDecimal.ZERO) > 0) {
                seguro = dto.getMontoSeguroEstimado();
            } else {
                seguro = fob.multiply(new BigDecimal("0.0075")).setScale(2, RoundingMode.HALF_UP);
            }
            BigDecimal tasaAdv = dto.getTasaAdValorem() != null ? dto.getTasaAdValorem() : BigDecimal.ZERO;
            BigDecimal tasaPercep = dto.getTasaPercepcion() != null ? dto.getTasaPercepcion() : BigDecimal.ZERO;

            BigDecimal cif = fob.add(flete).add(seguro).setScale(2, RoundingMode.HALF_UP);
            BigDecimal advalorem = cif.multiply(tasaAdv.divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP)).setScale(2, RoundingMode.HALF_UP);
            BigDecimal baseIgv = cif.add(advalorem).setScale(2, RoundingMode.HALF_UP);
            BigDecimal igv = baseIgv.multiply(new BigDecimal("0.18")).setScale(2, RoundingMode.HALF_UP);
            BigDecimal basePercep = baseIgv.add(igv).setScale(2, RoundingMode.HALF_UP);
            BigDecimal percep = tasaPercep.compareTo(BigDecimal.ZERO) > 0
                    ? basePercep.multiply(tasaPercep.divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP)).setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;

            BigDecimal tributos = advalorem.add(igv).add(percep).setScale(2, RoundingMode.HALF_UP);
            BigDecimal total = flete.add(honorarios).add(tributos).add(costoTransporte).setScale(2, RoundingMode.HALF_UP);

            cotizacion.setMontoSeguroEstimado(seguro);
            cotizacion.setTasaAdValorem(tasaAdv);
            cotizacion.setTasaPercepcion(tasaPercep);
            cotizacion.setMontoTributosEstimado(tributos);
            BigDecimal totalFinal = dto.getTotalCotizado() != null && dto.getTotalCotizado().compareTo(BigDecimal.ZERO) > 0 ? dto.getTotalCotizado() : total;
            cotizacion.setTotalCotizado(totalFinal);
        }

        BigDecimal totalActual = cotizacion.getTotalCotizado() != null ? cotizacion.getTotalCotizado() : BigDecimal.ZERO;
        BigDecimal abonado = cotizacion.getTotalAbonado() != null ? cotizacion.getTotalAbonado() : BigDecimal.ZERO;
        BigDecimal saldo = totalActual.subtract(abonado);
        cotizacion.setSaldoPendiente(saldo.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : saldo);
    }

    private List<CotizacionResponseDTO> mapListToResponse(List<Cotizacion> cotizaciones) {
        if (cotizaciones == null || cotizaciones.isEmpty()) {
            return List.of();
        }
        List<Integer> idsCotizacion = cotizaciones.stream()
                .map(Cotizacion::getIdCotizacion)
                .filter(Objects::nonNull)
                .toList();
        Set<Integer> idsClientes = cotizaciones.stream()
                .map(Cotizacion::getCliente)
                .filter(Objects::nonNull)
                .map(Cliente::getIdCliente)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Integer, Expediente> expMap = idsCotizacion.isEmpty()
                ? Map.of()
                : expedienteRepository.findByCotizacion_IdCotizacionIn(idsCotizacion).stream()
                .filter(e -> e.getCotizacion() != null)
                .collect(Collectors.toMap(e -> e.getCotizacion().getIdCotizacion(), Function.identity(), (a, b) -> a));

        Set<Integer> pagosAprobadosSet = idsCotizacion.isEmpty()
                ? Set.of()
                : cotizacionPagoRepository.findCotizacionIdsWithEstadoPago(idsCotizacion, EstadoPagoCotizacion.APROBADO);

        Set<Integer> clientesConUsuarioSet = idsClientes.isEmpty()
                ? Set.of()
                : usuarioClienteRepository.findClienteIdsWithUsuario(idsClientes);

        Set<Integer> clientesPendientePassSet = idsClientes.isEmpty()
                ? Set.of()
                : usuarioClienteRepository.findClienteIdsWithCambioPasswordPendiente(idsClientes);

        return cotizaciones.stream()
                .map(c -> mapToResponse(c, expMap, pagosAprobadosSet, clientesConUsuarioSet, clientesPendientePassSet))
                .toList();
    }

    private CotizacionResponseDTO mapToResponse(Cotizacion c) {
        Expediente exp = c.getIdCotizacion() != null
                ? expedienteRepository.findByCotizacion_IdCotizacion(c.getIdCotizacion()).orElse(null)
                : null;
        Map<Integer, Expediente> expMap = (exp != null && c.getIdCotizacion() != null)
                ? Map.of(c.getIdCotizacion(), exp)
                : Map.of();
        boolean pagoAprobado = c.getIdCotizacion() != null
                && cotizacionPagoRepository.existsByCotizacion_IdCotizacionAndEstadoPago(c.getIdCotizacion(), EstadoPagoCotizacion.APROBADO);
        Set<Integer> pagosSet = (pagoAprobado && c.getIdCotizacion() != null) ? Set.of(c.getIdCotizacion()) : Set.of();
        Optional<UsuarioCliente> usrOpt = (c.getCliente() != null && c.getCliente().getIdCliente() != null)
                ? usuarioClienteRepository.findByCliente_IdCliente(c.getCliente().getIdCliente())
                : Optional.empty();
        Set<Integer> clientesSet = (usrOpt.isPresent() && c.getCliente() != null)
                ? Set.of(c.getCliente().getIdCliente())
                : Set.of();
        Set<Integer> pendientePassSet = (usrOpt.isPresent() && Boolean.TRUE.equals(usrOpt.get().getDebeCambiarPassword()) && c.getCliente() != null)
                ? Set.of(c.getCliente().getIdCliente())
                : Set.of();
        return mapToResponse(c, expMap, pagosSet, clientesSet, pendientePassSet);
    }

    private CotizacionResponseDTO mapToResponse(
            Cotizacion c,
            Map<Integer, Expediente> expMap,
            Set<Integer> pagosAprobadosSet,
            Set<Integer> clientesConUsuarioSet,
            Set<Integer> clientesPendientePassSet
    ) {
        boolean tieneExpediente = false;
        Integer idExpediente = null;
        String codigoExpediente = null;

        if (c.getIdCotizacion() != null && expMap.containsKey(c.getIdCotizacion())) {
            Expediente exp = expMap.get(c.getIdCotizacion());
            tieneExpediente = true;
            idExpediente = exp.getIdExpediente();
            codigoExpediente = exp.getCodigoExpediente();
        }

        boolean tienePagoAprobado = "ADELANTO_APROBADO".equals(c.getEstadoPago())
                || "PAGADO_TOTAL".equals(c.getEstadoPago())
                || (c.getIdCotizacion() != null && pagosAprobadosSet.contains(c.getIdCotizacion()));

        boolean habilitadoParaExpediente = c.getEstado() == EstadoCotizacion.APROBADA && tienePagoAprobado && !tieneExpediente;

        boolean tieneUsuario = c.getCliente() != null && c.getCliente().getIdCliente() != null
                && clientesConUsuarioSet.contains(c.getCliente().getIdCliente());
        boolean debeCambiarPass = c.getCliente() != null && c.getCliente().getIdCliente() != null
                && clientesPendientePassSet.contains(c.getCliente().getIdCliente());

        CatalogoPuerto pe = c.getPuertoEnvio();
        CatalogoPuerto pd = c.getPuertoDestino();
        String mod = pe != null && pe.getTipo() != null ? pe.getTipo()
                : (pd != null && pd.getTipo() != null ? pd.getTipo() : "MARITIMO");

        return CotizacionResponseDTO.builder()
                .idCotizacion(c.getIdCotizacion())
                .codigoCotizacion(c.getCodigoCotizacion())
                .idCliente(c.getCliente() != null ? c.getCliente().getIdCliente() : null)
                .clienteRazonSocial(c.getCliente() != null ? c.getCliente().getRazonSocial() : null)
                .clienteNumeroDocumento(c.getCliente() != null ? c.getCliente().getNumeroDocumento() : null)
                .clienteTelefono(c.getCliente() != null ? c.getCliente().getTelefonoContacto() : null)
                .clienteCorreo(c.getCliente() != null ? c.getCliente().getCorreoContacto() : null)
                .clienteTieneUsuario(tieneUsuario)
                .clienteDebeCambiarPassword(debeCambiarPass)
                .idUsuarioComercial(c.getUsuarioComercial() != null ? c.getUsuarioComercial().getIdUsuario() : null)
                .usuarioComercialNombre(c.getUsuarioComercial() != null ? c.getUsuarioComercial().getNombreCompleto() : null)
                .idMercancia(c.getMercancia() != null ? c.getMercancia().getIdMercancia() : null)
                .mercanciaCodigo(c.getMercancia() != null ? c.getMercancia().getCodigo() : null)
                .mercanciaNombre(c.getMercancia() != null ? c.getMercancia().getNombre() : null)
                .idTipoCarga(c.getTipoCarga() != null ? c.getTipoCarga().getIdTipoCarga() : null)
                .tipoCargaNombre(c.getTipoCarga() != null ? c.getTipoCarga().getNombre() : null)
                .tipoCargaDescripcion(c.getTipoCarga() != null ? c.getTipoCarga().getDescripcion() : null)
                .regimenAduanero(c.getRegimenAduanero())
                .modalidad(mod)
                .idPuertoEnvio(pe != null ? pe.getIdPuerto() : null)
                .puertoEnvioNombre(pe != null ? pe.getNombre() : null)
                .puertoEnvioCodigo(pe != null ? pe.getCodigoPuerto() : null)
                .puertoEnvioPais(pe != null ? pe.getPais() : null)
                .puertoEnvioTipo(pe != null ? pe.getTipo() : null)
                .idPuertoDestino(pd != null ? pd.getIdPuerto() : null)
                .puertoDestinoNombre(pd != null ? pd.getNombre() : null)
                .puertoDestinoCodigo(pd != null ? pd.getCodigoPuerto() : null)
                .puertoDestinoPais(pd != null ? pd.getPais() : null)
                .puertoDestinoTipo(pd != null ? pd.getTipo() : null)
                .servicioTransporte(c.getServicioTransporte())
                .origenDepartamento(c.getOrigenDepartamento())
                .origenProvincia(c.getOrigenProvincia())
                .destinoDepartamento(c.getDestinoDepartamento())
                .destinoProvincia(c.getDestinoProvincia())
                .costoTransporteInterno(c.getCostoTransporteInterno())
                .fechaEmision(c.getFechaEmision())
                .validezDias(c.getValidezDias())
                .valorFob(c.getValorFob())
                .montoFleteEstimado(c.getMontoFleteEstimado())
                .montoSeguroEstimado(c.getMontoSeguroEstimado())
                .montoHonorariosEstimado(c.getMontoHonorariosEstimado())
                .tasaAdValorem(c.getTasaAdValorem())
                .tasaPercepcion(c.getTasaPercepcion())
                .montoTributosEstimado(c.getMontoTributosEstimado())
                .totalCotizado(c.getTotalCotizado())
                .estado(c.getEstado())
                .idAgenteRevisor(c.getAgenteRevisor() != null ? c.getAgenteRevisor().getIdUsuario() : null)
                .agenteRevisorNombre(c.getAgenteRevisor() != null ? c.getAgenteRevisor().getNombreCompleto() : null)
                .fechaRevision(c.getFechaRevision())
                .motivoObservacion(c.getMotivoObservacion())
                .observaciones(c.getObservaciones())
                .tieneExpediente(tieneExpediente)
                .idExpediente(idExpediente)
                .codigoExpediente(codigoExpediente)
                .estadoPago(c.getEstadoPago() != null ? c.getEstadoPago() : "SIN_PAGO")
                .totalAbonado(c.getTotalAbonado() != null ? c.getTotalAbonado() : BigDecimal.ZERO)
                .saldoPendiente(c.getSaldoPendiente() != null ? c.getSaldoPendiente() : (c.getTotalCotizado() != null ? c.getTotalCotizado() : BigDecimal.ZERO))
                .tienePagoAprobado(tienePagoAprobado)
                .habilitadoParaExpediente(habilitadoParaExpediente)
                .build();
    }

    /**
     * Regla de Negocio: Promueve automáticamente a un prospecto comercial a 'Cliente Efectivo'
     * en el momento en que una cotización asociada es APROBADA.
     * Si es la primera vez que se aprueba una cotización para esta empresa (no tiene cuenta en el portal),
     * se le crea automáticamente su acceso a la plataforma B2B con username = RUC y debeCambiarPassword = true.
     * Si ya tiene usuario, no se crea nada nuevo.
     */
    private void autoFormalizarCliente(Cliente cliente, Cotizacion cotizacion) {
        if (cliente == null) return;

        boolean eraProspecto = "PROSPECTO".equalsIgnoreCase(cliente.getEstadoCliente());
        if (eraProspecto) {
            cliente.setEstadoCliente("CLIENTE");
            clienteRepository.save(cliente);
            log.info("Empresa promovida de PROSPECTO a CLIENTE tras aprobación de cotización: id={}, ruc={}, razonSocial={}",
                    cliente.getIdCliente(), cliente.getNumeroDocumento(), cliente.getRazonSocial());
        }

        // Verificar si ya tiene cuenta de acceso al portal B2B
        Optional<UsuarioCliente> usuarioExistente = usuarioClienteRepository.findByCliente_IdCliente(cliente.getIdCliente());
        if (usuarioExistente.isEmpty()) {
            String username = cliente.getNumeroDocumento().trim();
            if (!usuarioClienteRepository.existsByUsername(username)) {
                UsuarioCliente nuevoUsuario = UsuarioCliente.builder()
                        .cliente(cliente)
                        .username(username)
                        .passwordHash(passwordEncoder.encode("Password123!"))
                        .estadoActivo(true)
                        .debeCambiarPassword(true) // Obligatorio cambiar contraseña en su primer inicio de sesión
                        .fechaCreacion(LocalDateTime.now())
                        .fechaActualizacion(LocalDateTime.now())
                        .build();

                usuarioClienteRepository.save(nuevoUsuario);
                log.info("Acceso al portal B2B creado automáticamente tras primera aprobación de cotización: cliente={}, username={}",
                        cliente.getRazonSocial(), username);

                // Notificación de Bienvenida y Activación
                NotificacionCliente notifBienvenida = NotificacionCliente.builder()
                        .cliente(cliente)
                        .titulo("¡Bienvenido al Portal de Clientes B2B TransAduanas!")
                        .mensaje("Su primera cotización (" + cotizacion.getCodigoCotizacion() + ") ha sido aprobada. Se ha habilitado su acceso corporativo. Por seguridad, deberá actualizar su contraseña temporal en su primer inicio de sesión.")
                        .tipo("ACCESO_CREADO")
                        .leido(false)
                        .enlace("/cotizaciones")
                        .fechaCreacion(LocalDateTime.now())
                        .build();
                notificacionClienteRepository.save(notifBienvenida);
            }
        } else {
            // Ya tiene cuenta; solo notificar la aprobación de esta nueva cotización
            NotificacionCliente notifAprobada = NotificacionCliente.builder()
                    .cliente(cliente)
                    .titulo("Cotización Aprobada: " + cotizacion.getCodigoCotizacion())
                    .mensaje("Su cotización aduanera " + cotizacion.getCodigoCotizacion() + " por un total de USD " + cotizacion.getTotalCotizado() + " ha sido aprobada técnicamente.")
                    .tipo("COTIZACION_APROBADA")
                    .leido(false)
                    .enlace("/cotizaciones")
                    .fechaCreacion(LocalDateTime.now())
                    .build();
            notificacionClienteRepository.save(notifAprobada);
        }
    }
}
