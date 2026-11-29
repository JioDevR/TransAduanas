package pe.sga.exception;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import pe.sga.dto.response.ApiResponseDTO;

import java.lang.reflect.Method;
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
