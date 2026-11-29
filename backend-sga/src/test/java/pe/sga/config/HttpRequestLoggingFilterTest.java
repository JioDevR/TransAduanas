package pe.sga.config;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de HttpRequestLoggingFilter")
class HttpRequestLoggingFilterTest {

    private HttpRequestLoggingFilter filter;
    private Logger logger;
    private ListAppender<ILoggingEvent> listAppender;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @Mock
    private FilterChain filterChain;

    @BeforeEach
    void setUp() {
        MDC.clear();
        filter = new HttpRequestLoggingFilter();
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();

        logger = (Logger) LoggerFactory.getLogger(HttpRequestLoggingFilter.class);
        listAppender = new ListAppender<>();
        listAppender.start();
        logger.addAppender(listAppender);
    }

    @AfterEach
    void tearDown() {
        if (logger != null && listAppender != null) {
            logger.detachAppender(listAppender);
            listAppender.stop();
        }
        MDC.clear();
    }

    @Test
    @DisplayName("Debe reutilizar en minúsculas un X-Request-ID hexadecimal válido de 32 caracteres y limpiar MDC")
    void debeReutilizarRequestIdValidoYPropagarEnMdc() throws ServletException, IOException {
        String upperHexId = "0123456789ABCDEF0123456789ABCDEF";
        request.setMethod("GET");
        request.setRequestURI("/api/v1/clientes");
        request.setQueryString("token=secreto");
        request.addHeader("X-Request-ID", upperHexId);

        AtomicReference<String> mdcDuranteFiltro = new AtomicReference<>();
        doAnswer(inv -> {
            mdcDuranteFiltro.set(MDC.get("requestId"));
            response.setStatus(200);
            return null;
        }).when(filterChain).doFilter(request, response);

        filter.doFilter(request, response, filterChain);

        String expectedId = upperHexId.toLowerCase();
        assertThat(mdcDuranteFiltro.get()).isEqualTo(expectedId);
        assertThat(response.getHeader("X-Request-ID")).isEqualTo(expectedId);
        assertThat(MDC.getCopyOfContextMap()).isNull();

        assertThat(listAppender.list).hasSize(1);
        ILoggingEvent event = listAppender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.INFO);
        assertThat(event.getFormattedMessage())
                .contains("request_completed")
                .contains("method=GET")
                .contains("endpoint=/api/v1/clientes")
                .contains("status=200")
                .doesNotContain("token=secreto");
    }

    @Test
    @DisplayName("Debe generar un requestId hexadecimal de 32 caracteres cuando la cabecera falta o es inválida")
    void debeGenerarRequestIdCuandoCabeceraEsInvalida() throws ServletException, IOException {
        request.setMethod("POST");
        request.setRequestURI("/api/v1/cotizaciones");
        request.addHeader("X-Request-ID", "id-no-valido-con-guiones");

        AtomicReference<String> mdcDuranteFiltro = new AtomicReference<>();
        doAnswer(inv -> {
            mdcDuranteFiltro.set(MDC.get("requestId"));
            response.setStatus(201);
            return null;
        }).when(filterChain).doFilter(request, response);

        filter.doFilter(request, response, filterChain);

        assertThat(mdcDuranteFiltro.get()).matches("[a-f0-9]{32}");
        assertThat(response.getHeader("X-Request-ID")).isEqualTo(mdcDuranteFiltro.get());
        assertThat(listAppender.list).hasSize(1);
        assertThat(listAppender.list.get(0).getLevel()).isEqualTo(Level.INFO);
    }

    @Test
    @DisplayName("Debe registrar en nivel WARN cuando la respuesta HTTP es 4xx")
    void debeRegistrarWarnParaEstado4xx() throws ServletException, IOException {
        request.setMethod("GET");
        request.setRequestURI("/api/v1/expedientes/999");
        doAnswer(inv -> {
            response.setStatus(404);
            return null;
        }).when(filterChain).doFilter(request, response);

        filter.doFilter(request, response, filterChain);

        assertThat(listAppender.list).hasSize(1);
        ILoggingEvent event = listAppender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getFormattedMessage()).contains("status=404");
    }

    @Test
    @DisplayName("Debe registrar en nivel ERROR cuando la respuesta HTTP es 5xx")
    void debeRegistrarErrorParaEstado5xx() throws ServletException, IOException {
        request.setMethod("DELETE");
        request.setRequestURI("/api/v1/usuarios/1");
        doAnswer(inv -> {
            response.setStatus(503);
            return null;
        }).when(filterChain).doFilter(request, response);

        filter.doFilter(request, response, filterChain);

        assertThat(listAppender.list).hasSize(1);
        ILoggingEvent event = listAppender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        assertThat(event.getFormattedMessage()).contains("status=503");
    }

    @Test
    @DisplayName("Debe registrar ERROR con status=500, relanzar la excepción y limpiar MDC si falla la cadena")
    void debeRegistrarError500YRelanzarExcepcion() throws ServletException, IOException {
        request.setMethod("POST");
        request.setRequestURI("/api/v1/liquidaciones");
        doThrow(new RuntimeException("Fallo inesperado")).when(filterChain).doFilter(request, response);

        assertThatThrownBy(() -> filter.doFilter(request, response, filterChain))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Fallo inesperado");

        assertThat(MDC.getCopyOfContextMap()).isNull();
        assertThat(listAppender.list).hasSize(1);
        ILoggingEvent event = listAppender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        assertThat(event.getFormattedMessage()).contains("status=500");
        verify(filterChain).doFilter(request, response);
    }

    @Test
    @DisplayName("Debe sanitizar saltos de línea en la URI y restaurar el MDC previo")
    void debeSanitizarUriYRestaurarMdcPrevio() throws ServletException, IOException {
        MDC.put("tracePrevio", "valor-previo");
        request.setMethod("GET");
        request.setRequestURI("/api/v1/test\r\nforged");

        filter.doFilter(request, response, filterChain);

        assertThat(MDC.get("tracePrevio")).isEqualTo("valor-previo");
        assertThat(MDC.get("requestId")).isNull();
        assertThat(listAppender.list).hasSize(1);
        assertThat(listAppender.list.get(0).getFormattedMessage())
                .contains("endpoint=/api/v1/test__forged")
                .doesNotContain("\r")
                .doesNotContain("\n");
    }
}
