package com.company.project.module.notification.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.company.project.module.clan.service.SuccessionService;
import com.company.project.module.donation.service.DonationNotificationService;
import com.company.project.module.event.support.EventAuthorization;
import com.company.project.module.familytree.support.BranchAccess;
import com.company.project.module.notification.dto.response.PersonalNoticeResponse;
import com.company.project.module.notification.exception.NotificationException;
import com.company.project.module.notification.repository.PersonalInboxRepository;
import com.company.project.module.notification.service.EventNotificationService;
import com.company.project.module.notification.validator.PersonalInboxInput;
import com.company.project.module.user.entity.User;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PersonalInboxServiceBoundaryTest {
    private final EventAuthorization auth = mock(EventAuthorization.class);
    private final BranchAccess branches = mock(BranchAccess.class);
    private final PersonalInboxRepository repository = mock(PersonalInboxRepository.class);
    private final EventNotificationService events = mock(EventNotificationService.class);
    private final DonationNotificationService donations = mock(DonationNotificationService.class);
    private final SuccessionService succession = mock(SuccessionService.class);
    private final PersonalInboxServiceImpl service = new PersonalInboxServiceImpl(auth, branches, repository,
            events, donations, succession);

    @BeforeEach
    void setup() {
        when(auth.caller(7L)).thenReturn(User.builder().id(7L).build());
        when(branches.audienceBranches(7L)).thenReturn(List.of(11L));
    }

    @Test
    void readDispatchesToTheMatchingNoticeSource() {
        when(repository.visible(7L, List.of(11L), 1L)).thenReturn(Optional.of(notice("EVENT")));
        service.read(7L, 1L);
        verify(events).read(7L, 1L);

        when(repository.visible(7L, List.of(11L), 2L)).thenReturn(Optional.of(notice("DONATION")));
        service.read(7L, 2L);
        verify(donations).read(7L, 2L);

        when(repository.visible(7L, List.of(11L), 3L)).thenReturn(Optional.of(notice("SUCCESSION")));
        service.read(7L, 3L);
        verify(succession).readNotice(20L, 30L);
    }

    @Test
    void rejectsInvalidIdsMissingNoticesAndUnsupportedCategories() {
        for (Long id : new Long[] {null, 0L, -1L}) {
            assertThatThrownBy(() -> service.read(7L, id)).isInstanceOf(NotificationException.class);
        }
        when(repository.visible(7L, List.of(11L), 4L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.read(7L, 4L)).isInstanceOf(NotificationException.class);
        when(repository.visible(7L, List.of(11L), 5L)).thenReturn(Optional.of(notice("UNKNOWN")));
        assertThatThrownBy(() -> service.read(7L, 5L)).isInstanceOf(NotificationException.class);
    }

    private PersonalNoticeResponse notice(String category) {
        return new PersonalNoticeResponse(1L, 30L, category, 20L, "clan", "EVENT", 40L,
                null, "kind", "title", "SENT", null, null, null, null);
    }
}
