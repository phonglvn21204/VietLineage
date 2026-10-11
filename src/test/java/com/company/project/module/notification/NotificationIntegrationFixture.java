package com.company.project.module.notification;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.notification.entity.EventReminderJob;
import com.company.project.module.notification.model.ReminderClaim;
import com.company.project.module.notification.repository.EventReminderJobRepository;
import com.company.project.module.notification.repository.NotificationRuleRepository;
import com.company.project.module.notification.service.ReminderWorker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

public abstract class NotificationIntegrationFixture extends EventIntegrationFixture {
    @Autowired protected ReminderWorker worker;
    @Autowired protected EventReminderJobRepository jobs;
    @Autowired protected NotificationRuleRepository rules;
    protected Event reminderEvent;
    protected long ruleId;
    protected Instant due;
    protected String rulePath;
    protected static final String INBOX = "/api/v1/notifications";

    @BeforeEach
    void reminderFixture() throws Exception {
        reminderEvent = event(EventStatus.PUBLISHED, START, null, member, location);
        rulePath = path(reminderEvent) + "/notification-rules";
        ruleId = send(owner, "POST", rulePath, ruleBody(0, null, true), 201).at("/data/id").longValue();
        due = START.atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant().minusSeconds(3600);
    }

    protected Map<String, Object> ruleBody(long eventVersion, Long version, boolean enabled) {
        var body = new HashMap<String, Object>();
        body.put("name", "Synthetic reminder");
        body.put("channel", "IN_APP");
        body.put("triggerBeforeMinutes", 60);
        body.put("enabled", enabled);
        body.put("expectedEventVersion", eventVersion);
        if (version != null) {
            body.put("expectedVersion", version);
        }
        return body;
    }

    protected void plan(Instant now) {
        long cursor = 0;
        for (int batch = 0; batch < 100; batch++) {
            cursor = worker.planBatch(cursor, now);
            if (cursor == 0) {
                return;
            }
        }
        throw new AssertionError("Synthetic rule planning exceeded bound");
    }

    protected EventReminderJob ownJob() {
        return jobs.findByRuleIdOrderById(ruleId).stream()
                .filter(job -> job.getRecipient().getId().equals(owner.getId())).findFirst().orElseThrow();
    }

    protected List<ReminderClaim> ownClaims(Instant now) {
        Long jobId = ownJob().getId();
        return worker.claim(now, 100).stream().filter(claim -> claim.jobId().equals(jobId)).toList();
    }

    protected void ownerOnly() throws Exception {
        send(reader, "PUT", INBOX + "/preferences/OTHER", Map.of("channel", "IN_APP", "enabled", false), 200);
    }

    @AfterEach
    void disableOnlyOwnedFixtureRules() {
        if (reminderEvent != null) {
            tx(() -> rules.findByEventIdOrderById(reminderEvent.getId()).forEach(rule -> rule.setEnabled(false)));
        }
    }
}
