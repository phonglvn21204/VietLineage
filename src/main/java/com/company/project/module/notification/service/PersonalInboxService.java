package com.company.project.module.notification.service;

import com.company.project.module.notification.dto.response.PersonalInboxResponse;
import com.company.project.module.notification.validator.PersonalInboxInput;

public interface PersonalInboxService {
    PersonalInboxResponse inbox(Long caller, PersonalInboxInput input);
    void read(Long caller, Long id);
}
