package pe.sga.config;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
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
import org.springframework.beans.factory.config.BeanPostProcessor;

import javax.sql.DataSource;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de JdbcRequestTracing")
class JdbcRequestTracingTest {

    private static final String VALID_REQUEST_ID = "0123456789abcdef0123456789abcdef";

    @Mock
    private DataSource dataSource;

    @Mock
    private Connection connection;

    @Mock
    private DatabaseMetaData metaData;

    @Mock
    private PreparedStatement preparedStatement;

    @Mock
    private Statement statement;

    @Mock
    private CallableStatement callableStatement;

    @Mock
    private ResultSet resultSet;

    private Logger logger;
    private ListAppender<ILoggingEvent> listAppender;

    @BeforeEach
    void setUp() {
        MDC.clear();
        logger = (Logger) LoggerFactory.getLogger(JdbcRequestTracing.class);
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
    @DisplayName("El BeanPostProcessor debe retornar sin envolver DataSource que no sea HikariDataSource")
    void debeRetornarSinEnvolverDataSourceNoHikari() throws SQLException {
        BeanPostProcessor postProcessor = JdbcRequestTracing.jdbcRequestTracingPostProcessor();

        Object processed = postProcessor.postProcessAfterInitialization(dataSource, "dataSource");
        Object plainBean = new Object();
        Object processedOther = postProcessor.postProcessAfterInitialization(plainBean, "plainBean");

        assertThat(processed).isSameAs(dataSource);
        assertThat(processedOther).isSameAs(plainBean);
    }

    @Test
    @DisplayName("Debe trazar PreparedStatement.executeQuery para MySQL cuando existe requestId válido en MDC")
    void debeTrazarPreparedStatementConRequestIdValidoMysql() throws SQLException {
        MDC.put("requestId", VALID_REQUEST_ID);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("MySQL");
        when(connection.prepareStatement("SELECT id FROM cliente WHERE ruc = ?")).thenReturn(preparedStatement);
        when(preparedStatement.executeQuery()).thenReturn(resultSet);

        Connection tracedConnection = JdbcRequestTracing.traceConnection(connection);
        PreparedStatement tracedPs = tracedConnection.prepareStatement("SELECT id FROM cliente WHERE ruc = ?");
        tracedPs.setString(1, "20370146994");
        ResultSet rs = tracedPs.executeQuery();

        assertThat(rs).isSameAs(resultSet);
        verify(preparedStatement).setString(1, "20370146994");
        verify(preparedStatement).executeQuery();

        assertThat(listAppender.list).hasSize(1);
        ILoggingEvent event = listAppender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.INFO);
        assertThat(event.getFormattedMessage())
                .contains("jdbc_query_completed")
                .contains("db_system=mysql")
                .contains("operation=executeQuery")
                .contains("outcome=SUCCESS")
                .doesNotContain("SELECT id FROM cliente")
                .doesNotContain("20370146994");
    }

    @Test
    @DisplayName("No debe registrar trazas cuando falta requestId en MDC o tiene formato inválido")
    void noDebeRegistrarTrazaSinRequestIdValido() throws SQLException {
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("H2");
        when(connection.prepareStatement("SELECT 1")).thenReturn(preparedStatement);
        when(preparedStatement.executeQuery()).thenReturn(resultSet);

        Connection tracedConnection = JdbcRequestTracing.traceConnection(connection);
        PreparedStatement tracedPs = tracedConnection.prepareStatement("SELECT 1");

        assertThat(tracedPs.executeQuery()).isSameAs(resultSet);

        MDC.put("requestId", "NO-VALIDO");
        assertThat(tracedPs.executeQuery()).isSameAs(resultSet);

        assertThat(listAppender.list).isEmpty();
    }

    @Test
    @DisplayName("Debe propagar SQLException original y registrar WARN outcome=ERROR sin filtrar mensaje SQL")
    void debeRegistrarWarnYRelanzarExcepcionSqlSinFiltrarMensaje() throws SQLException {
        MDC.put("requestId", VALID_REQUEST_ID);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(connection.prepareStatement("UPDATE tabla SET secreto = ?")).thenReturn(preparedStatement);
        when(preparedStatement.executeUpdate()).thenThrow(new SQLException("Syntax error near secreto='abc'"));

        Connection tracedConnection = JdbcRequestTracing.traceConnection(connection);
        PreparedStatement tracedPs = tracedConnection.prepareStatement("UPDATE tabla SET secreto = ?");

        assertThatThrownBy(tracedPs::executeUpdate)
                .isInstanceOf(SQLException.class)
                .hasMessage("Syntax error near secreto='abc'");

        assertThat(listAppender.list).hasSize(1);
        ILoggingEvent event = listAppender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getFormattedMessage())
                .contains("db_system=other")
                .contains("operation=executeUpdate")
                .contains("outcome=ERROR")
                .doesNotContain("secreto='abc'");
    }

    @Test
    @DisplayName("Debe asignar db_system=unknown si getMetaData falla y conservar proxy en statement.getConnection()")
    void debeManejarFalloMetaDataYConservarProxyEnGetConnection() throws SQLException {
        MDC.put("requestId", VALID_REQUEST_ID);
        when(connection.getMetaData()).thenThrow(new SQLException("Metadata unavailable"));
        when(connection.createStatement()).thenReturn(statement);
        when(connection.prepareCall("{call sp_test()}")).thenReturn(callableStatement);
        when(callableStatement.execute()).thenReturn(true);

        Connection tracedConnection = JdbcRequestTracing.traceConnection(connection);
        Statement tracedStmt = tracedConnection.createStatement();
        Connection connectionFromStatement = tracedStmt.getConnection();

        assertThat(connectionFromStatement).isSameAs(tracedConnection);

        CallableStatement tracedCallable = connectionFromStatement.prepareCall("{call sp_test()}");
        assertThat(tracedCallable.execute()).isTrue();

        assertThat(listAppender.list).hasSize(1);
        assertThat(listAppender.list.get(0).getFormattedMessage())
                .contains("db_system=unknown")
                .contains("operation=execute")
                .contains("outcome=SUCCESS");
    }

    @Test
    @DisplayName("Debe delegar métodos de Connection y Statement que no son execute sin generar logs")
    void debeDelegarMetodosNoExecuteSinLogs() throws SQLException {
        MDC.put("requestId", VALID_REQUEST_ID);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("H2");
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.prepareStatement("SELECT 1")).thenReturn(preparedStatement);

        Connection tracedConnection = JdbcRequestTracing.traceConnection(connection);
        assertThat(tracedConnection.getAutoCommit()).isTrue();

        PreparedStatement tracedPs = tracedConnection.prepareStatement("SELECT 1");
        tracedPs.close();
        tracedConnection.close();

        verify(preparedStatement).close();
        verify(connection).close();
        assertThat(listAppender.list).isEmpty();
    }
}
