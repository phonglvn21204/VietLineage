package com.company.project.module.moderation;

import org.apache.coyote.Processor;
import org.apache.coyote.http11.Http11NioProtocol;
import org.apache.coyote.http11.Http11Processor;
import org.apache.tomcat.util.net.AbstractEndpoint.Handler.SocketState;
import org.apache.tomcat.util.net.SocketWrapperBase;

import java.io.IOException;
import java.util.concurrent.ScheduledExecutorService;

/** Test-source only. Uses Tomcat's parser, not a second HTTP implementation. */
public final class ReportTestProtocol extends Http11NioProtocol {
    private static final ThreadLocal<Connection> CURRENT = new ThreadLocal<>();

    public ReportTestProtocol() {
        // Tomcat measures request line AND raw headers against this one shared budget.
        setMaxHttpRequestHeaderSize(16 * 1024);
        setMaxHeaderCount(64);
    }

    @Override
    protected Processor createProcessor() {
        return new Http11Processor(this, getAdapter()) {
            @Override
            public SocketState service(SocketWrapperBase<?> socket) throws IOException {
                CURRENT.set(new Connection(socket, getUtilityExecutor(), this::disableSwallowRequest));
                try {
                    return super.service(socket);
                } finally {
                    CURRENT.remove();
                }
            }
        };
    }

    static Connection current() {
        return CURRENT.get();
    }

    record Connection(SocketWrapperBase<?> socket, ScheduledExecutorService scheduler, Runnable rejectUnreadBody) {
    }
}
