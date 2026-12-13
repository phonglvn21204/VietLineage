package com.company.project.module.user.mapper;

import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserMapperPrivacyTest {
    private final UserMapper mapper = new UserMapperImpl();

    @Test
    void publicUserViewNeverExposesCredentialsOrFederatedIdentity() throws Exception {
        User user = new User();
        user.setId(1L);
        user.setEmail("user@example.com");
        user.setPasswordHash("sensitive-hash");
        user.setGoogleSubject("sensitive-subject");
        var response = mapper.toResponse(user);
        String json = new ObjectMapper().writeValueAsString(response);
        assertThat(json).contains("user@example.com").doesNotContain("sensitive-hash", "sensitive-subject");
        assertThat(mapper.toResponse(null)).isNull();
    }

    @Test
    void creationMapperCannotCopyClientControlledSecurityFields() {
        CreateUserRequest request = new CreateUserRequest();
        request.setEmail("user@example.com");
        request.setFullName("New User");
        User user = mapper.toEntity(request);
        assertThat(user.getEmail()).isEqualTo("user@example.com");
        assertThat(user.getPasswordHash()).isNull();
        assertThat(user.getStatus()).isNull();
        assertThat(user.getGoogleSubject()).isNull();
        assertThat(mapper.toEntity(null)).isNull();
    }
}
