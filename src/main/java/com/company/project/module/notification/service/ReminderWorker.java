package com.company.project.module.notification.service;

import com.company.project.module.notification.model.ReminderClaim;

import java.time.Instant;
import java.util.List;

public interface ReminderWorker {
    long planBatch(long afterRuleId, Instant now);
    List<ReminderClaim> claim(Instant now, int size);
    boolean deliver(ReminderClaim claim, Instant now);
}
