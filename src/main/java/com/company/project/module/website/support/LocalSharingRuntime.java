package com.company.project.module.website.support;

import com.company.project.module.website.exception.WebsiteException;
import org.apache.coyote.http11.AbstractHttp11Protocol;
import org.springframework.boot.web.embedded.tomcat.TomcatWebServer;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.web.filter.ForwardedHeaderFilter;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicBoolean;

/** No Spring bean/profile: a guarded local launcher must attest the actual runtime explicitly. */
public final class LocalSharingRuntime {
    private final ServletWebServerApplicationContext context;
    private final String url;
    private final Path directory;
    private final int port;
    private final AtomicBoolean closed = new AtomicBoolean();

    private LocalSharingRuntime(ServletWebServerApplicationContext context, String url, Path directory, int port) {
        this.context = context;
        this.url = url;
        this.directory = directory;
        this.port = port;
    }

    public static LocalSharingRuntime verify(ServletWebServerApplicationContext context, String url, Path root) {
        try {
            Path owned = root.toRealPath();
            Path temp = Path.of(System.getenv("TEMP")).toRealPath();
            if (!owned.startsWith(temp) || !owned.getFileName().toString().matches("vietlineage-donation01f-[A-Za-z0-9_-]+")
                    || url == null || !url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_(http|full|fresh_full|focused|website_local)")) {
                throw WebsiteException.unavailable();
            }
            LocalSharingRuntime runtime = new LocalSharingRuntime(context, url, owned.resolve("pgdata").toRealPath(),
                    context.getWebServer().getPort());
            runtime.requireValid();
            return runtime;
        } catch (Exception failure) {
            throw WebsiteException.unavailable();
        }
    }

    public void requireValid() {
        try {
            if (closed.get() || !context.isActive() || port <= 0 || port == 8080
                    || !(context.getWebServer() instanceof TomcatWebServer server)
                    || server.getTomcat().getConnector().getLocalPort() != port
                    || !(server.getTomcat().getConnector().getProtocolHandler() instanceof AbstractHttp11Protocol<?> protocol)
                    || protocol.getAddress() == null || !"127.0.0.1".equals(protocol.getAddress().getHostAddress())
                    || protocol.getMaxHttpRequestHeaderSize() != 8192 || protocol.getConnectionTimeout() != 5000
                    || protocol.getConnectionUploadTimeout() != 5000 || protocol.getDisableUploadTimeout()
                    || context.getBeansOfType(LocalSharingTransport.class).size() != 1
                    || !context.getBeansOfType(ForwardedHeaderFilter.class).isEmpty()
                    || !"NONE".equalsIgnoreCase(context.getEnvironment().getProperty("server.forward-headers-strategy", "NONE"))
                    || !url.equals(context.getEnvironment().getProperty("spring.datasource.url"))) {
                throw WebsiteException.unavailable();
            }
            try (var connection = context.getBean(DataSource.class).getConnection()) {
                if (!url.equals(connection.getMetaData().getURL()) || !"vl_donation01f".equals(connection.getMetaData().getUserName())
                        || !"PostgreSQL".equals(connection.getMetaData().getDatabaseProductName())
                        || connection.getMetaData().getDatabaseMajorVersion() != 16) {
                    throw WebsiteException.unavailable();
                }
                try (var statement = connection.createStatement(); var rows = statement.executeQuery("show data_directory")) {
                    if (!rows.next() || !directory.equals(Path.of(rows.getString(1)).toRealPath())) {
                        throw WebsiteException.unavailable();
                    }
                }
            }
        } catch (Exception failure) {
            throw WebsiteException.unavailable();
        }
    }

    public void close() {
        closed.set(true);
    }

    public void requireIndependentKey(byte[] key) {
        requireValid();
        String jwt = context.getEnvironment().getProperty("app.jwt.secret");
        String otp = context.getEnvironment().getProperty("app.otp.pepper");
        if (key == null || key.length < 32 || jwt == null || otp == null
                || MessageDigest.isEqual(key, jwt.getBytes(StandardCharsets.UTF_8))
                || MessageDigest.isEqual(key, otp.getBytes(StandardCharsets.UTF_8))) {
            throw WebsiteException.unavailable();
        }
    }
}
