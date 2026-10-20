package com.company.project.module.event;

import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Opt-in bare-JDBC diagnostic; never connects to an existing database. */
class EventH2ForeignKeyRaceVerification {
    @Test
    void concurrentParentDeletionAndChildInsertionMustNotCommitAnOrphan() throws Exception {
        String url = "jdbc:h2:mem:event_fk_diagnostic_" + UUID.randomUUID() + ";MODE=PostgreSQL";
        try (Connection reader = DriverManager.getConnection(url, "sa", "");
                Connection deleting = DriverManager.getConnection(url, "sa", "");
                Connection inserting = DriverManager.getConnection(url, "sa", "")) {
            execute(reader, "create table diag_parent(id bigint primary key)");
            execute(reader, "create table diag_child(parent_id bigint primary key, "
                    + "constraint fk_diag_child_parent foreign key(parent_id) references diag_parent(id))");
            assertThat(count(reader, "select count(*) from information_schema.table_constraints "
                    + "where table_name='DIAG_CHILD' and constraint_type='FOREIGN KEY'")).isEqualTo(1);
            deleting.setAutoCommit(false);
            inserting.setAutoCommit(false);
            var pool = Executors.newFixedThreadPool(2);
            try {
                for (int id = 1; id <= 200; id++) {
                    execute(reader, "insert into diag_parent values (" + id + ")");
                    execute(deleting, "select id from diag_parent where id=" + id + " for update");
                    CyclicBarrier start = new CyclicBarrier(2);
                    String delete = "delete from diag_parent where id=" + id;
                    String insert = "insert into diag_child values (" + id + ")";
                    var first = pool.submit(() -> commitAfterBarrier(deleting, delete, start));
                    var second = pool.submit(() -> commitAfterBarrier(inserting, insert, start));
                    String deleteState = first.get(20, TimeUnit.SECONDS);
                    String insertState = second.get(20, TimeUnit.SECONDS);
                    long parents = count(reader, "select count(*) from diag_parent where id=" + id);
                    long children = count(reader, "select count(*) from diag_child where parent_id=" + id);
                    if (parents == 0 && children != 0) {
                        throw new AssertionError("Bare-JDBC H2 FK orphan: version="
                                + reader.getMetaData().getDatabaseProductVersion() + " parentCount=" + parents
                                + " childCount=" + children + " deleteState=" + deleteState
                                + " insertState=" + insertState);
                    }
                }
            } finally {
                pool.shutdownNow();
                assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).isTrue();
            }
        }
    }

    private String commitAfterBarrier(Connection connection, String sql, CyclicBarrier barrier) throws Exception {
        barrier.await(10, TimeUnit.SECONDS);
        try {
            execute(connection, sql);
            connection.commit();
            return "COMMITTED";
        } catch (SQLException failure) {
            connection.rollback();
            return failure.getSQLState();
        }
    }

    private void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private long count(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            assertThat(result.next()).isTrue();
            return result.getLong(1);
        }
    }
}
