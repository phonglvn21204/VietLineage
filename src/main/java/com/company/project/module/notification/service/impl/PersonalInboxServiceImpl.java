package com.company.project.module.notification.service.impl;

import com.company.project.module.clan.service.SuccessionService;
import com.company.project.module.donation.service.DonationNotificationService;
import com.company.project.module.event.support.EventAuthorization;
import com.company.project.module.familytree.support.BranchAccess;
import com.company.project.module.notification.dto.response.PersonalInboxResponse;
import com.company.project.module.notification.exception.NotificationException;
import com.company.project.module.notification.repository.PersonalInboxRepository;
import com.company.project.module.notification.service.EventNotificationService;
import com.company.project.module.notification.service.PersonalInboxService;
import com.company.project.module.notification.validator.PersonalInboxInput;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PersonalInboxServiceImpl implements PersonalInboxService {
    private final EventAuthorization auth;
    private final BranchAccess branches;
    private final PersonalInboxRepository repository;
    private final EventNotificationService events;
    private final DonationNotificationService donations;
    private final SuccessionService succession;

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PersonalInboxResponse inbox(Long caller, PersonalInboxInput input) {
        auth.caller(caller);
        return repository.inbox(caller, branches.audienceBranches(caller), input);
    }

    @Override
    @Transactional
    public void read(Long caller, Long id) {
        auth.caller(caller);
        if (id == null || id <= 0) {
            throw NotificationException.invalidRequest();
        }
        var notice = repository.visible(caller, branches.audienceBranches(caller), id)
                .orElseThrow(NotificationException::notFound);
        switch (notice.category()) {
            case "EVENT" -> events.read(caller, id);
            case "DONATION" -> donations.read(caller, id);
            case "SUCCESSION" -> succession.readNotice(notice.clanId(), notice.sourceId());
            default -> throw NotificationException.notFound();
        }
    }
}
