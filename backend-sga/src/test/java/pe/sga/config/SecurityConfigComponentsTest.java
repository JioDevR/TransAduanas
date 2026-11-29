package pe.sga.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import pe.sga.entity.enums.RolUsuario;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de componentes de configuración de seguridad")
class SecurityConfigComponentsTest {

    @Mock
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @Mock
    private CorsConfigurationSource corsConfigurationSource;

    @Test
    @DisplayName("SecurityRoles debe exponer roles sin prefijo ROLE_ alineados con RolUsuario y expresiones SpEL válidas")
    void securityRolesDebeDefinirConstantesYExpresionesConsistentes() throws NoSuchMethodException {
        Constructor<SecurityRoles> constructor = SecurityRoles.class.getDeclaredConstructor();
        assertThat(Modifier.isPrivate(constructor.getModifiers())).isTrue();

        assertThat(SecurityRoles.ADMINISTRADOR_TI).isEqualTo(RolUsuario.ADMINISTRADOR_TI.name());
        assertThat(SecurityRoles.GERENTE_GENERAL).isEqualTo(RolUsuario.GERENTE_GENERAL.name());
        assertThat(SecurityRoles.AGENTE_COMERCIAL).isEqualTo(RolUsuario.AGENTE_COMERCIAL.name());
        assertThat(SecurityRoles.SUPERVISOR_ADUANERO).isEqualTo(RolUsuario.SUPERVISOR_ADUANERO.name());
        assertThat(SecurityRoles.AGENTE_ADUANERO).isEqualTo(RolUsuario.AGENTE_ADUANERO.name());
        assertThat(SecurityRoles.CONTADOR).isEqualTo(RolUsuario.CONTADOR.name());

        assertThat(SecurityRoles.HAS_ROLE_ADMIN_TI).isEqualTo("hasRole('ADMINISTRADOR_TI')");
        assertThat(SecurityRoles.HAS_ROLE_GERENTE_GENERAL).isEqualTo("hasRole('GERENTE_GENERAL')");
        assertThat(SecurityRoles.HAS_ANY_ADMIN).isEqualTo("hasAnyRole('ADMINISTRADOR_TI', 'GERENTE_GENERAL')");
        assertThat(SecurityRoles.ACCESS_USUARIOS_WRITE).isEqualTo("hasRole('ADMINISTRADOR_TI')");
        assertThat(SecurityRoles.ACCESS_LOGS_READ).isEqualTo("hasRole('ADMINISTRADOR_TI')");
        assertThat(SecurityRoles.ACCESS_SEDES_CATALOGOS_READ).isEqualTo(SecurityRoles.ACCESS_INTERNAL_STAFF);
        assertThat(SecurityRoles.ACCESS_EXPEDIENTE_READ).isEqualTo(SecurityRoles.ACCESS_INTERNAL_STAFF);
        assertThat(SecurityRoles.ACCESS_DOCUMENTOS_READ).isEqualTo("isAuthenticated()");
        assertThat(SecurityRoles.ACCESS_DOCUMENTOS_WRITE).isEqualTo("isAuthenticated()");
        assertThat(SecurityRoles.ACCESS_INTERNAL_STAFF)
                .contains(
                        SecurityRoles.ADMINISTRADOR_TI,
                        SecurityRoles.GERENTE_GENERAL,
                        SecurityRoles.AGENTE_COMERCIAL,
                        SecurityRoles.SUPERVISOR_ADUANERO,
                        SecurityRoles.AGENTE_ADUANERO,
                        SecurityRoles.CONTADOR
                )
                .doesNotContain("ROLE_");
    }

    @Test
    @DisplayName("CorsConfig debe construir CorsConfigurationSource recortando orígenes y filtrando vacíos")
    void corsConfigDebeConstruirPoliticaCorsCompleta() {
        CorsConfig corsConfig = new CorsConfig();
        ReflectionTestUtils.setField(corsConfig, "allowedOrigins",
                " http://localhost:5180 , , https://portal.sga.pe ");

        CorsConfigurationSource source = corsConfig.corsConfigurationSource();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/clientes");
        CorsConfiguration config = source.getCorsConfiguration(request);

        assertThat(config).isNotNull();
        assertThat(config.getAllowedOriginPatterns())
                .containsExactly("http://localhost:5180", "https://portal.sga.pe");
        assertThat(config.getAllowedMethods())
                .containsExactly("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS");
        assertThat(config.getAllowedHeaders())
                .containsExactly("Authorization", "Content-Type", "Accept", "X-Requested-With", "Origin");
        assertThat(config.getExposedHeaders())
                .containsExactly("Authorization", "Content-Disposition");
        assertThat(config.getAllowCredentials()).isTrue();
        assertThat(config.getMaxAge()).isEqualTo(3600L);
    }

    @Test
    @DisplayName("SecurityConfig.passwordEncoder debe retornar BCryptPasswordEncoder funcional")
    void securityConfigDebeProveerBCryptPasswordEncoder() {
        SecurityConfig securityConfig = new SecurityConfig(jwtAuthenticationFilter, corsConfigurationSource);

        PasswordEncoder encoder = securityConfig.passwordEncoder();

        assertThat(encoder).isInstanceOf(BCryptPasswordEncoder.class);
        String hash = encoder.encode("Password123!");
        assertThat(hash).isNotEqualTo("Password123!");
        assertThat(encoder.matches("Password123!", hash)).isTrue();
        assertThat(encoder.matches("ClaveIncorrecta", hash)).isFalse();
    }

    @Test
    @DisplayName("SecurityConfig.authenticationManager debe delegar en AuthenticationConfiguration")
    void securityConfigDebeDelegarAuthenticationManager() throws Exception {
        SecurityConfig securityConfig = new SecurityConfig(jwtAuthenticationFilter, corsConfigurationSource);
        AuthenticationConfiguration authConfig = mock(AuthenticationConfiguration.class);
        AuthenticationManager expectedManager = mock(AuthenticationManager.class);
        when(authConfig.getAuthenticationManager()).thenReturn(expectedManager);

        AuthenticationManager actualManager = securityConfig.authenticationManager(authConfig);

        assertThat(actualManager).isSameAs(expectedManager);
        verify(authConfig).getAuthenticationManager();
        assertThat(SecurityConfig.class.isAnnotationPresent(Configuration.class)).isTrue();
        assertThat(SecurityConfig.class.isAnnotationPresent(EnableWebSecurity.class)).isTrue();
        assertThat(SecurityConfig.class.isAnnotationPresent(EnableMethodSecurity.class)).isTrue();
    }

    @Test
    @DisplayName("MonitoringSecurityConfig debe declarar configuración sin proxy de métodos y bean @Order(0)")
    void monitoringSecurityConfigDebeDeclararAnotacionesYOrdenCero() throws NoSuchMethodException {
        Configuration configAnnotation = MonitoringSecurityConfig.class.getAnnotation(Configuration.class);
        assertThat(configAnnotation).isNotNull();
        assertThat(configAnnotation.proxyBeanMethods()).isFalse();

        Method beanMethod = MonitoringSecurityConfig.class.getDeclaredMethod(
                "localMonitoringChain", HttpSecurity.class, Environment.class);
        assertThat(beanMethod.isAnnotationPresent(Bean.class)).isTrue();
        Order orderAnnotation = beanMethod.getAnnotation(Order.class);
        assertThat(orderAnnotation).isNotNull();
        assertThat(orderAnnotation.value()).isEqualTo(0);
    }
}
