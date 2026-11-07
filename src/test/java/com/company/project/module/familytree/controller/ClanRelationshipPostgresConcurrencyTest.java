package com.company.project.module.familytree.controller;

import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("postgres-concurrency")
class ClanRelationshipPostgresConcurrencyTest extends ClanRelationshipIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @SpyBean ClanRepository clanLocks;
    @SpyBean FamilyTreeRepository treeLocks;
    private final AtomicReference<CyclicBarrier> barrier = new AtomicReference<>();
    private final Set<Integer> connections = ConcurrentHashMap.newKeySet();

    @BeforeEach
    void observeBeforeClanLock() {
        var currentDb = jdbc.queryForObject("select current_database()", String.class);
        org.junit.jupiter.api.Assumptions.assumeTrue(currentDb != null && currentDb.startsWith("genealogy_clan_"), "Postgres concurrency test requires database starting with genealogy_clan_");
        doAnswer(call -> {
            rendezvous();
            return mockingDetails(call.getMock()).getMockCreationSettings().getDefaultAnswer().answer(call);
        }).when(clanLocks).lockId(anyLong());
        doAnswer(call -> {
            rendezvous();
            return mockingDetails(call.getMock()).getMockCreationSettings().getDefaultAnswer().answer(call);
        }).when(treeLocks).lockClanByTreeId(anyLong());
    }

    private void rendezvous() throws Exception {
        var gate = barrier.get();
        if (gate != null) {
            connections.add(jdbc.queryForObject("select pg_backend_pid()",Integer.class));
            gate.await(20,TimeUnit.SECONDS);
        }
    }

    @Test
    void simultaneousParentsInDifferentTreesCannotBothWin() throws Exception {
        race(() -> create(parent(a,b)).andReturn().getResponse().getStatus(),
                () -> create(parent(c,b)).andReturn().getResponse().getStatus());
    }

    @Test
    void oldAndNewRoutesCannotTogetherCloseThreeTreeCycle() throws Exception {
        var d = newMember(first,"D");
        create(parent(a,b)).andExpect(status().isCreated());
        create(parent(b,c)).andExpect(status().isCreated());
        race(() -> create(parent(c,d)).andReturn().getResponse().getStatus(),
                () -> send(owner,treeRoute(first),parent(d,a)).andReturn().getResponse().getStatus());
    }

    @Test
    void nativeGuardsCoverParentUniquenessAndForeignClanWithoutJava() throws Exception {
        created(parent(a,b));
        sqlState(() -> jdbc.update("insert into family_relationships(family_tree_id,from_member_id,to_member_id,"
                        + "relationship_type,parentage_kind,parent_role,status,visibility,canonical_key,source_note,version,created_at,updated_at)"
                        + " values(?,?,?,'PARENT_CHILD','BIOLOGICAL','FATHER','ACCEPTED','MEMBERS_ONLY','native-parent','Synthetic',0,now(),now())",
                third.getId(),c.getId(),b.getId()),"23505");
        var foreign = newMember(newTree(newClan(owner)),"Foreign");
        sqlState(() -> jdbc.update("insert into family_relationships(family_tree_id,from_member_id,to_member_id,relationship_type,"
                        + "status,visibility,version,created_at,updated_at) values(?,?,?,'PARENT_CHILD','DISPUTED','RESTRICTED',0,now(),now())",
                first.getId(),a.getId(),foreign.getId()),"23514");
        sqlState(() -> jdbc.update("insert into family_relationships(family_tree_id,from_member_id,to_member_id,relationship_type,"
                        + "status,visibility,version,created_at,updated_at) values(?,?,?,'SIBLING_ASSERTION','DISPUTED','RESTRICTED',0,now(),now())",
                first.getId(),a.getId(),b.getId()),"23514");
    }

    @Test
    void nativeScopeCannotBeReassignedAfterLinking() throws Exception {
        created(parent(a,b));
        sqlState(() -> jdbc.update("update family_members set family_tree_id=? where id=?",third.getId(),b.getId()),"23514");
        var other = newClan(owner);
        sqlState(() -> jdbc.update("update family_trees set clan_id=? where id=?",other.getId(),second.getId()),"23514");
    }

    private void race(java.util.concurrent.Callable<Integer> firstWrite,java.util.concurrent.Callable<Integer> secondWrite) throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        connections.clear();
        barrier.set(new CyclicBarrier(2));
        try {
            var one = executor.submit(firstWrite);
            var two = executor.submit(secondWrite);
            assertThat(List.of(one.get(40,TimeUnit.SECONDS),two.get(40,TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201,409);
            assertThat(connections).hasSize(2);
        } finally {
            barrier.set(null);
            executor.shutdownNow();
            assertThat(executor.awaitTermination(20,TimeUnit.SECONDS)).isTrue();
        }
    }

    private void sqlState(Runnable action,String expected) {
        Throwable error = catchThrowable(action::run);
        assertThat(error).isNotNull();
        while (error != null && !(error instanceof SQLException)) {
            error = error.getCause();
        }
        assertThat(error).isInstanceOf(SQLException.class);
        assertThat(((SQLException)error).getSQLState()).isEqualTo(expected);
    }
}
