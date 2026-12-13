package com.company.project.module.website.support;

import com.company.project.module.website.exception.WebsiteException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;
import javax.sql.DataSource;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.startup.Tomcat;
import org.apache.coyote.ProtocolHandler;
import org.apache.coyote.http11.Http11NioProtocol;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.web.embedded.tomcat.TomcatWebServer;
import org.springframework.boot.web.server.WebServer;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.filter.ForwardedHeaderFilter;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Unit decisions at the attestation boundary; this is not a native PostgreSQL runtime proof. */
class LocalSharingRuntimeBoundaryTest {
    private static final String URL = "jdbc:postgresql://127.0.0.1:15442/donation01f_0123456789abcdef0123456789abcdef_focused";
    @TempDir Path temporary;
    private Path root;
    private Path data;
    private ServletWebServerApplicationContext context;
    private TomcatWebServer server;
    private Connector connector;
    private Http11NioProtocol protocol;
    private MockEnvironment environment;
    private DatabaseMetaData metadata;
    private ResultSet rows;

    @BeforeEach
    void validSyntheticRuntime() throws Exception {
        root = Files.createDirectory(temporary.resolve("vietlineage-donation01f-runtime"));
        data = Files.createDirectory(root.resolve("pgdata")).toRealPath();
        context = mock(ServletWebServerApplicationContext.class);
        server = mock(TomcatWebServer.class);
        Tomcat tomcat = mock(Tomcat.class);
        connector = mock(Connector.class);
        protocol = new Http11NioProtocol();
        protocol.setAddress(InetAddress.getByName("127.0.0.1"));
        protocol.setMaxHttpRequestHeaderSize(8192);
        protocol.setConnectionTimeout(5000);
        protocol.setConnectionUploadTimeout(5000);
        protocol.setDisableUploadTimeout(false);
        when(context.isActive()).thenReturn(true);
        when(context.getWebServer()).thenReturn(server);
        when(server.getPort()).thenReturn(43210);
        when(server.getTomcat()).thenReturn(tomcat);
        when(tomcat.getConnector()).thenReturn(connector);
        when(connector.getLocalPort()).thenReturn(43210);
        when(connector.getProtocolHandler()).thenReturn(protocol);
        when(context.getBeansOfType(LocalSharingTransport.class)).thenReturn(Map.of("transport", new LocalSharingTransport()));
        when(context.getBeansOfType(ForwardedHeaderFilter.class)).thenReturn(Map.of());
        environment = new MockEnvironment().withProperty("spring.datasource.url", URL)
                .withProperty("app.jwt.secret", "synthetic-jwt-key-for-runtime-tests")
                .withProperty("app.otp.pepper", "synthetic-otp-key-for-runtime-tests");
        when(context.getEnvironment()).thenReturn(environment);
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        metadata = mock(DatabaseMetaData.class);
        Statement statement = mock(Statement.class);
        rows = mock(ResultSet.class);
        when(context.getBean(DataSource.class)).thenReturn(source);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getURL()).thenReturn(URL);
        when(metadata.getUserName()).thenReturn("vl_donation01f");
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(metadata.getDatabaseMajorVersion()).thenReturn(16);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("show data_directory")).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        when(rows.getString(1)).thenReturn(data.toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLOSED", "INACTIVE", "PORT_ZERO", "PORT_8080", "OTHER_SERVER", "PORT_MISMATCH",
            "OTHER_PROTOCOL", "NO_ADDRESS", "EXTERNAL_ADDRESS", "HEADER_LIMIT", "CONNECT_TIMEOUT", "UPLOAD_TIMEOUT",
            "UPLOAD_TIMEOUT_DISABLED", "NO_TRANSPORT", "TWO_TRANSPORTS", "FORWARDED_FILTER", "FORWARDED_STRATEGY",
            "ENV_URL", "ACTUAL_URL", "ROLE", "OTHER_DATABASE", "OTHER_MAJOR_VERSION", "NO_DATA_ROW", "OTHER_DATA_DIRECTORY"})
    void anyLostRuntimeInvariantRevokesTheCapability(String scenario) throws Exception {
        LocalSharingRuntime runtime = LocalSharingRuntime.verify(context, URL, root);
        switch (scenario) {
            case "CLOSED" -> runtime.close();
            case "INACTIVE" -> when(context.isActive()).thenReturn(false);
            case "PORT_ZERO" -> {
                when(server.getPort()).thenReturn(0);
                assertThatThrownBy(() -> LocalSharingRuntime.verify(context, URL, root)).isInstanceOf(WebsiteException.class);
                return;
            }
            case "PORT_8080" -> {
                when(server.getPort()).thenReturn(8080);
                assertThatThrownBy(() -> LocalSharingRuntime.verify(context, URL, root)).isInstanceOf(WebsiteException.class);
                return;
            }
            case "OTHER_SERVER" -> when(context.getWebServer()).thenReturn(mock(WebServer.class));
            case "PORT_MISMATCH" -> when(connector.getLocalPort()).thenReturn(43211);
            case "OTHER_PROTOCOL" -> when(connector.getProtocolHandler()).thenReturn(mock(ProtocolHandler.class));
            case "NO_ADDRESS" -> protocol.setAddress(null);
            case "EXTERNAL_ADDRESS" -> protocol.setAddress(InetAddress.getByName("192.0.2.1"));
            case "HEADER_LIMIT" -> protocol.setMaxHttpRequestHeaderSize(8193);
            case "CONNECT_TIMEOUT" -> protocol.setConnectionTimeout(6000);
            case "UPLOAD_TIMEOUT" -> protocol.setConnectionUploadTimeout(6000);
            case "UPLOAD_TIMEOUT_DISABLED" -> protocol.setDisableUploadTimeout(true);
            case "NO_TRANSPORT" -> when(context.getBeansOfType(LocalSharingTransport.class)).thenReturn(Map.of());
            case "TWO_TRANSPORTS" -> when(context.getBeansOfType(LocalSharingTransport.class))
                    .thenReturn(Map.of("a", new LocalSharingTransport(), "b", new LocalSharingTransport()));
            case "FORWARDED_FILTER" -> when(context.getBeansOfType(ForwardedHeaderFilter.class))
                    .thenReturn(Map.of("forwarded", new ForwardedHeaderFilter()));
            case "FORWARDED_STRATEGY" -> environment.setProperty("server.forward-headers-strategy", "FRAMEWORK");
            case "ENV_URL" -> environment.setProperty("spring.datasource.url", "jdbc:postgresql://localhost/foreign");
            case "ACTUAL_URL" -> when(metadata.getURL()).thenReturn("jdbc:postgresql://localhost/foreign");
            case "ROLE" -> when(metadata.getUserName()).thenReturn("other_role");
            case "OTHER_DATABASE" -> when(metadata.getDatabaseProductName()).thenReturn("H2");
            case "OTHER_MAJOR_VERSION" -> when(metadata.getDatabaseMajorVersion()).thenReturn(17);
            case "NO_DATA_ROW" -> when(rows.next()).thenReturn(false);
            case "OTHER_DATA_DIRECTORY" -> when(rows.getString(1)).thenReturn(temporary.toRealPath().toString());
            default -> throw new IllegalArgumentException(scenario);
        }
        assertThatThrownBy(runtime::requireValid).as(scenario).isInstanceOf(WebsiteException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"jdbc:postgresql://localhost:15442/donation01f_0123456789abcdef0123456789abcdef_focused",
            "jdbc:postgresql://127.0.0.1:5432/postgres", "jdbc:postgresql://192.0.2.1:15442/donation01f_0123456789abcdef0123456789abcdef_focused"})
    void nonOwnedTargetsCannotCreateACapability(String url) {
        assertThatThrownBy(() -> LocalSharingRuntime.verify(context, url, root)).isInstanceOf(WebsiteException.class);
    }

    @Test
    void wrongDirectoryNameIsRejectedBeforeDatabaseAccess() throws Exception {
        Path other = Files.createDirectory(temporary.resolve("unowned-runtime"));
        assertThatThrownBy(() -> LocalSharingRuntime.verify(context, URL, other)).isInstanceOf(WebsiteException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"MISSING", "SHORT", "JWT", "OTP", "NO_JWT", "NO_OTP"})
    void sharingKeysMustBePresentLongEnoughAndIndependent(String scenario) {
        LocalSharingRuntime runtime = LocalSharingRuntime.verify(context, URL, root);
        byte[] key = new byte[32];
        switch (scenario) {
            case "MISSING" -> key = null;
            case "SHORT" -> key = new byte[31];
            case "JWT" -> key = environment.getProperty("app.jwt.secret").getBytes(StandardCharsets.UTF_8);
            case "OTP" -> key = environment.getProperty("app.otp.pepper").getBytes(StandardCharsets.UTF_8);
            case "NO_JWT" -> when(context.getEnvironment()).thenReturn(new MockEnvironment()
                    .withProperty("spring.datasource.url", URL)
                    .withProperty("app.otp.pepper", "synthetic-otp-key-for-runtime-tests"));
            case "NO_OTP" -> when(context.getEnvironment()).thenReturn(new MockEnvironment()
                    .withProperty("spring.datasource.url", URL)
                    .withProperty("app.jwt.secret", "synthetic-jwt-key-for-runtime-tests"));
            default -> throw new IllegalArgumentException(scenario);
        }
        byte[] candidate = key;
        assertThatThrownBy(() -> runtime.requireIndependentKey(candidate)).isInstanceOf(WebsiteException.class);
    }

    @Test
    void validIndependentKeyIsAcceptedUntilRuntimeIsClosed() {
        var runtime = LocalSharingRuntime.verify(context, URL, root);
        assertThatCode(() -> runtime.requireIndependentKey(new byte[32])).doesNotThrowAnyException();
        runtime.close();
        assertThatThrownBy(() -> runtime.requireIndependentKey(new byte[32])).isInstanceOf(WebsiteException.class);
    }
}
