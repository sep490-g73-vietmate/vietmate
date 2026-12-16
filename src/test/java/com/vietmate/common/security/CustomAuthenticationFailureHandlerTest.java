package com.vietmate.common.security;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** Wrong passwords: 5 in a row block the sign-in for 15 minutes (BR-07); after the block 5 new tries (DEF-88). */
@ExtendWith(MockitoExtension.class)
class CustomAuthenticationFailureHandlerTest {

    @Mock UserRepository userRepository;

    private CustomAuthenticationFailureHandler handler;
    private User user;

    @BeforeEach
    void setUp() {
        handler = new CustomAuthenticationFailureHandler(userRepository);
        user = new User();
        user.setId(7L);
        user.setEmail("an@example.com");
        when(userRepository.findByEmail("an@example.com")).thenReturn(Optional.of(user));
    }

    private MockHttpServletResponse wrongPassword() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/sign-in");
        request.setParameter("username", "an@example.com");
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationFailure(request, response, new BadCredentialsException("bad"));
        return response;
    }

    @Test
    @DisplayName("The fifth wrong password in a row blocks the sign-in for 15 minutes")
    void fifthWrongPasswordBlocks() throws Exception {
        user.setFailedLoginCount(4);

        MockHttpServletResponse response = wrongPassword();

        assertThat(user.getFailedLoginCount()).isEqualTo(5);
        assertThat(user.getLockUntil()).isAfter(LocalDateTime.now().plusMinutes(14));
        assertThat(response.getRedirectedUrl()).endsWith("error=locked");
    }

    @Test
    @DisplayName("One wrong password after the block has ended starts a new count of 5 (DEF-88)")
    void wrongPasswordAfterTheBlockStartsANewCount() throws Exception {
        user.setFailedLoginCount(5);
        user.setLockUntil(LocalDateTime.now().minusMinutes(1));

        MockHttpServletResponse response = wrongPassword();

        assertThat(user.getFailedLoginCount()).isEqualTo(1);
        assertThat(user.getLockUntil()).isNull();
        assertThat(response.getRedirectedUrl()).endsWith("error=bad_credentials");
    }

    @Test
    @DisplayName("A wrong password during the block keeps the block as it is")
    void wrongPasswordDuringTheBlockDoesNotExtendIt() throws Exception {
        LocalDateTime until = LocalDateTime.now().plusMinutes(10);
        user.setFailedLoginCount(5);
        user.setLockUntil(until);

        MockHttpServletResponse response = wrongPassword();

        assertThat(user.getLockUntil()).isEqualTo(until);
        assertThat(user.getFailedLoginCount()).isEqualTo(5);
        verify(userRepository, never()).save(any());
        assertThat(response.getRedirectedUrl()).endsWith("error=locked");
    }
}
