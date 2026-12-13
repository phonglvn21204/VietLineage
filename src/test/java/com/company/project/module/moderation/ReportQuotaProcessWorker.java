package com.company.project.module.moderation;

import com.company.project.module.moderation.enums.ReportTargetType;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.support.ReportQuotaAdmission;
import com.company.project.module.moderation.support.ReportQuotaPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntConsumer;

/** Explicit test worker: real JDBC and admission, no Spring server or external providers. */
public final class ReportQuotaProcessWorker {
    static final String PREFIX = "REPORT_QUOTA_WORKER ";

    private ReportQuotaProcessWorker() {
    }

    public static void main(String[] args) {
        try (BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            ObjectMapper json = new ObjectMapper().findAndRegisterModules();
            String url = System.getenv("REPORT_QUOTA_WORKER_URL");
            require(url != null && url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/reportquota2jvm_[a-f0-9]{32}"));
            require("vl_donation01f".equals(System.getenv("DB_USER")));
            Path root = Path.of(System.getenv("DONATION01F_OUTPUT")).toRealPath();
            require(root.startsWith(Path.of(System.getenv("TEMP")).toRealPath())
                    && root.getFileName().toString().startsWith("vietlineage-donation01f-"));
            Path classes = Path.of(ReportQuotaProcessWorker.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath();
            Path expectedClasses = Path.of(System.getProperty("report.quota.worker.test-classes",
                    root.resolve("source/target/test-classes").toString())).toRealPath();
            require(expectedClasses.startsWith(root) && expectedClasses.getFileName().toString().equals("test-classes")
                    && classes.equals(expectedClasses));
            DriverManagerDataSource source = new DriverManagerDataSource(url, "vl_donation01f", "");
            try (var connection = source.getConnection(); var statement = connection.createStatement();
                    var row = statement.executeQuery("show data_directory")) {
                require(connection.getMetaData().getDatabaseMajorVersion() == 16 && row.next()
                        && Path.of(row.getString(1)).toRealPath().equals(root.resolve("pgdata").toRealPath()));
            }
            ReportQuotaPolicy.Scope scope = json.readValue(input.readLine(), ReportQuotaPolicy.Scope.class);
            GatedJdbc jdbc = new GatedJdbc(source);
            ReportQuotaAdmission admission = store(source, jdbc, scope);
            Map<UUID, ReportQuotaAdmission.Ticket> tickets = new HashMap<>();
            emit(json, Map.of("event", "READY", "pid", ProcessHandle.current().pid(), "instance", scope.instanceId()));
            String line;
            while ((line = input.readLine()) != null) {
                JsonNode command = json.readTree(line);
                if (command.path("gated").asBoolean()) {
                    jdbc.gate = pid -> {
                        emit(json, Map.of("event", "LOCK", "pid", pid));
                        go(input);
                    };
                }
                try {
                    String action = command.path("action").asText();
                    UUID id = command.has("ticket") ? UUID.fromString(command.path("ticket").asText()) : null;
                    if ("BEGIN".equals(action)) {
                        var ticket = admission.begin(command.path("write").asBoolean(), "127.0.0.1");
                        tickets.put(ticket.id(), ticket);
                        emit(json, Map.of("event", "RESULT", "status", 200, "ticket", ticket.id()));
                    } else if ("BIND".equals(action)) {
                        bind(admission, tickets.get(id), command.path("actor").asLong());
                        emit(json, Map.of("event", "RESULT", "status", 200));
                    } else if ("COMPLETE".equals(action)) {
                        admission.complete(tickets.containsKey(id) ? tickets.get(id)
                                : new ReportQuotaAdmission.Ticket(id, scope, command.path("write").asBoolean()));
                        tickets.remove(id);
                        emit(json, Map.of("event", "RESULT", "status", 200));
                    } else if ("CASE".equals(action)) {
                        long report = createCase(source, jdbc, admission, tickets.get(id), () -> {
                            if (command.path("holdBeforeCommit").asBoolean()) {
                                emit(json, Map.of("event", "STAGED", "pid", jdbc.queryForObject("select pg_backend_pid()", Integer.class)));
                                go(input);
                            }
                        });
                        emit(json, Map.of("event", "RESULT", "status", 201, "report", report));
                    } else {
                        throw new IllegalArgumentException("Unknown test command");
                    }
                } catch (ReportException rejected) {
                    emit(json, Map.of("event", "RESULT", "status", rejected.getHttpStatus().value()));
                } finally {
                    jdbc.gate = null;
                }
            }
        } catch (Throwable failure) {
            System.err.println("REPORT QUOTA WORKER FAILED " + failure.getClass().getSimpleName());
            System.exit(2);
        }
    }

    static ReportQuotaAdmission store(DataSource source, JdbcTemplate jdbc, ReportQuotaPolicy.Scope scope) {
        return new ReportQuotaAdmission(jdbc, new DataSourceTransactionManager(source), () -> Optional.of(scope));
    }

    static void bind(ReportQuotaAdmission admission, ReportQuotaAdmission.Ticket ticket, long actor) {
        admission.enter(ticket);
        try {
            admission.bindCurrent(actor);
        } finally {
            admission.leave();
        }
    }

    static long createCase(DataSource source, JdbcTemplate jdbc, ReportQuotaAdmission admission,
            ReportQuotaAdmission.Ticket ticket, Runnable beforeCommit) {
        // Coordinate the domain admission lock, not the earlier independent principal-bind transaction.
        IntConsumer domainGate = jdbc instanceof GatedJdbc gated ? gated.gate : null;
        if (jdbc instanceof GatedJdbc gated) {
            gated.gate = null;
        }
        try {
            bind(admission, ticket, 2);
        } finally {
            if (jdbc instanceof GatedJdbc gated) {
                gated.gate = domainGate;
            }
        }
        admission.enter(ticket);
        try {
            return new TransactionTemplate(new DataSourceTransactionManager(source)).execute(status -> {
                admission.admitCase(2, 1, () -> {
                    jdbc.queryForList("select id from report_quota_states where id=1 for update");
                    var now = jdbc.queryForObject("select clock_timestamp()", Timestamp.class).toInstant();
                    jdbc.update("update report_quota_states set last_observed_at=? where id=1", Timestamp.from(now));
                    return now;
                });
                long id = new ReportPostgresFoundationTest().create(jdbc, ReportTargetType.FAMILY_MEMBER,
                        UUID.randomUUID(), 2, true, false, Map.of());
                beforeCommit.run();
                return id;
            });
        } finally {
            admission.leave();
        }
    }

    private static void go(BufferedReader input) {
        try {
            require("GO".equals(input.readLine()));
        } catch (Exception failure) {
            throw new IllegalStateException("Test coordination failed", failure);
        }
    }

    private static void emit(ObjectMapper json, Map<String, Object> message) {
        try {
            System.out.println(PREFIX + json.writeValueAsString(message));
            System.out.flush();
        } catch (Exception failure) {
            throw new IllegalStateException("Test response failed", failure);
        }
    }

    private static void require(boolean valid) {
        if (!valid) {
            throw new IllegalStateException("Owned test worker guard failed");
        }
    }

    static final class GatedJdbc extends JdbcTemplate {
        volatile IntConsumer gate;

        GatedJdbc(DataSource source) {
            super(source);
        }

        @Override
        public List<Map<String, Object>> queryForList(String sql) {
            IntConsumer pending = gate;
            if (pending != null && "select id from report_quota_states where id=1 for update".equals(sql)) {
                gate = null;
                pending.accept(queryForObject("select pg_backend_pid()", Integer.class));
            }
            return super.queryForList(sql);
        }
    }
}
