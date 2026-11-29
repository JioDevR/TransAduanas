package pe.sga.exception;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import pe.sga.dto.response.ApiResponseDTO;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unitaria")
@DisplayName("Pruebas unitarias de GlobalExceptionHandler")
class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler();
    }

    @Test
    @DisplayName("Debe responder 404 NOT_FOUND con el mensaje de ResourceNotFoundException")
    void debeManejarResourceNotFoundException() {
        ResourceNotFoundException ex = new ResourceNotFoundException("Expediente EXP-999 no encontrado");

        ResponseEntity<ApiResponseDTO<Object>> response = handler.handleResourceNotFound(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage()).isEqualTo("Expediente EXP-999 no encontrado");
        assertThat(response.getBody().getData()).isNull();
        assertThat(response.getBody().getTimestamp()).isNotNull();
    }

    @Test
    @DisplayName("Debe responder 400 BAD_REQUEST con el mensaje de BadRequestException")
    void debeManejarBadRequestException() {
        BadRequestException ex = new BadRequestException("El RUC ingresado no es válido");

        ResponseEntity<ApiResponseDTO<Object>> response = handler.handleBadRequest(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage()).isEqualTo("El RUC ingresado no es válido");
        assertThat(response.getBody().getData()).isNull();
    }

    @Test
    @DisplayName("Debe responder 401 UNAUTHORIZED para BadCredentialsException")
    void debeManejarBadCredentialsException() {
        BadCredentialsException ex = new BadCredentialsException("Bad credentials");

        ResponseEntity<ApiResponseDTO<Object>> response = handler.handleBadCredentials(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage())
                .isEqualTo("Credenciales inválidas: usuario o contraseña incorrectos");
        assertThat(response.getBody().getData()).isNull();
    }

    @Test
    @DisplayName("Debe responder 403 FORBIDDEN para AccessDeniedException")
    void debeManejarAccessDeniedException() {
        AccessDeniedException ex = new AccessDeniedException("Forbidden");

        ResponseEntity<ApiResponseDTO<Object>> response = handler.handleAccessDenied(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage())
                .isEqualTo("Acceso denegado: no cuenta con permisos suficientes para esta operación");
        assertThat(response.getBody().getData()).isNull();
    }

    @Test
    @DisplayName("Debe responder 400 BAD_REQUEST con mapa campo->mensaje para MethodArgumentNotValidException")
    void debeManejarMethodArgumentNotValidException() throws NoSuchMethodException {
        Method dummyMethod = GlobalExceptionHandlerTest.class.getDeclaredMethod("metodoDummy", String.class);
        MethodParameter parameter = new MethodParameter(dummyMethod, 0);
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "solicitud");
        bindingResult.addError(new FieldError("solicitud", "ruc", "El RUC debe tener 11 dígitos"));
        bindingResult.addError(new FieldError("solicitud", "correo", "Formato de correo inválido"));

        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(parameter, bindingResult);

        ResponseEntity<ApiResponseDTO<Map<String, String>>> response = handler.handleValidationExceptions(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage()).isEqualTo("Error de validación en los datos enviados");
        assertThat(response.getBody().getData())
                .containsEntry("ruc", "El RUC debe tener 11 dígitos")
                .containsEntry("correo", "Formato de correo inválido")
                .hasSize(2);
    }

    @Test
    @DisplayName("Debe manejar ObjectError sin ClassCastException en MethodArgumentNotValidException")
    void debeManejarMethodArgumentNotValidExceptionConObjectError() throws NoSuchMethodException {
        Method dummyMethod = GlobalExceptionHandlerTest.class.getDeclaredMethod("metodoDummy", String.class);
        MethodParameter parameter = new MethodParameter(dummyMethod, 0);
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "solicitud");
        bindingResult.addError(new ObjectError("solicitud", "Las fechas de embarque son inconsistentes"));
        bindingResult.addError(new FieldError("solicitud", "ruc", "El RUC es obligatorio"));

        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(parameter, bindingResult);

        ResponseEntity<ApiResponseDTO<Map<String, String>>> response = handler.handleValidationExceptions(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getData())
                .containsEntry("solicitud", "Las fechas de embarque son inconsistentes")
                .containsEntry("ruc", "El RUC es obligatorio");
    }

    @Test
    @DisplayName("Debe responder 400 BAD_REQUEST para HttpMessageNotReadableException")
    void debeManejarHttpMessageNotReadableException() {
        HttpMessageNotReadableException ex = new HttpMessageNotReadableException(
                "JSON parse error: Unexpected character", (HttpInputMessage) null);

        ResponseEntity<ApiResponseDTO<Object>> response = handler.handleHttpMessageNotReadable(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage()).isNotBlank();
    }

    @Test
    @DisplayName("Debe responder 400 BAD_REQUEST para MethodArgumentTypeMismatchException y MissingServletRequestParameterException")
    void debeManejarErroresDeParametros() throws NoSuchMethodException {
        Method dummyMethod = GlobalExceptionHandlerTest.class.getDeclaredMethod("metodoDummy", String.class);
        MethodParameter parameter = new MethodParameter(dummyMethod, 0);
        MethodArgumentTypeMismatchException typeMismatch = new MethodArgumentTypeMismatchException(
                "abc", Integer.class, "id", parameter, new NumberFormatException("For input string: \"abc\""));

        ResponseEntity<ApiResponseDTO<Object>> respMismatch = handler.handleTypeMismatch(typeMismatch);
        assertThat(respMismatch.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(respMismatch.getBody()).isNotNull();
        assertThat(respMismatch.getBody().isSuccess()).isFalse();
        assertThat(respMismatch.getBody().getMessage()).contains("id");

        MissingServletRequestParameterException missingParam =
                new MissingServletRequestParameterException("estado", "String");
        ResponseEntity<ApiResponseDTO<Object>> respMissing = handler.handleMissingRequestParam(missingParam);
        assertThat(respMissing.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(respMissing.getBody()).isNotNull();
        assertThat(respMissing.getBody().isSuccess()).isFalse();
        assertThat(respMissing.getBody().getMessage()).contains("estado");
    }

    @Test
    @DisplayName("Debe responder 405 METHOD_NOT_ALLOWED para HttpRequestMethodNotSupportedException")
    void debeManejarHttpRequestMethodNotSupported() {
        HttpRequestMethodNotSupportedException ex =
                new HttpRequestMethodNotSupportedException("DELETE", List.of("GET", "POST"));

        ResponseEntity<ApiResponseDTO<Object>> response = handler.handleMethodNotSupported(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage()).contains("DELETE");
    }

    @Test
    @DisplayName("Debe responder 404 NOT_FOUND para NoResourceFoundException")
    void debeManejarNoResourceFoundException() {
        NoResourceFoundException ex = new NoResourceFoundException(
                HttpMethod.GET, "/api/v1/no-existe", "/api/v1/no-existe");

        ResponseEntity<ApiResponseDTO<Object>> response = handler.handleNoResourceFound(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage()).isNotBlank();
    }

    @Test
    @DisplayName("Debe responder 413 CONTENT_TOO_LARGE para MaxUploadSizeExceededException")
    void debeManejarMaxUploadSizeExceeded() {
        MaxUploadSizeExceededException ex = new MaxUploadSizeExceededException(10_485_760L);

        ResponseEntity<ApiResponseDTO<Object>> response = handler.handleMaxUploadSizeExceeded(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage()).isNotBlank();
    }

    @Test
    @DisplayName("Debe responder 409 CONFLICT sin filtrar detalles internos SQL para DataIntegrityViolationException")
    void debeManejarDataIntegrityViolationSinFiltrarSql() {
        DataIntegrityViolationException ex = new DataIntegrityViolationException(
                "could not execute statement [Duplicate entry 'F001-000001' for key 'comprobante_factura.uk_numero_completo'] [insert into comprobante_factura...]");

        ResponseEntity<ApiResponseDTO<Object>> response = handler.handleDataIntegrityViolation(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage())
                .doesNotContain("Duplicate entry")
                .doesNotContain("comprobante_factura")
                .doesNotContain("insert into")
                .isNotBlank();
    }

    @Test
    @DisplayName("Debe responder 500 INTERNAL_SERVER_ERROR ocultando detalles internos para Exception genérica")
    void debeManejarGlobalException() {
        Exception ex = new IllegalStateException("Detalle interno sensible de BD");

        ResponseEntity<ApiResponseDTO<Object>> response = handler.handleGlobalException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage())
                .isEqualTo("Ocurrió un error interno en el servidor. Por favor, contacte al administrador.");
        assertThat(response.getBody().getData()).isNull();
    }

    @SuppressWarnings("unused")
    private void metodoDummy(String payload) {
    }
}
