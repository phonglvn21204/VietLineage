package com.company.project.service.impl;

import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.response.UserResponse;
import com.company.project.exception.DuplicateResourceException;
import com.company.project.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock
    private UserService userService;

    @InjectMocks
    private AuthServiceImpl authService;

    @Test
    void register_normalizesEmail() {
        CreateUserRequest request = new CreateUserRequest();
        request.setEmail("  New@Example.com ");
        request.setPassword("Password1");
        request.setFullName("Test User");
        when(userService.createUser(any()))
                .thenReturn(UserResponse.builder().id(1L).email("new@example.com").build());

        UserResponse result = authService.register(request);

        assertThat(result.getEmail()).isEqualTo("new@example.com");
        ArgumentCaptor<CreateUserRequest> captor = ArgumentCaptor.forClass(CreateUserRequest.class);
        verify(userService).createUser(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("new@example.com");
    }

    @Test
    void register_duplicateEmail_hidesAddress() {
        CreateUserRequest request = new CreateUserRequest();
        request.setEmail("dup@example.com");
        request.setPassword("Password1");
        request.setFullName("Test User");
        when(userService.createUser(any()))
                .thenThrow(new DuplicateResourceException("Email already exists: dup@example.com"));

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageNotContaining("dup@example.com");
    }
}
