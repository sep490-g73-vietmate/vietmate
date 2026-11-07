package com.vietmate.common.security;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** W09-3.1 and UC003: where a user lands after signing in. */
class CustomAuthenticationSuccessHandlerTest {

    private static final String EMAIL = "traveler@vietmate.vn";

    private final UserRepository users = mock(UserRepository.class);
    private final CustomAuthenticationSuccessHandler handler = new CustomAuthenticationSuccessHandler(users);
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("POST", "/sign-in");
        request.setSession(new MockHttpSession());
        response = new MockHttpServletResponse();
    }

    private void signIn(String role) throws Exception {
        handler.onAuthenticationSuccess(request, response, new TestingAuthenticationToken(EMAIL, "x", role));
    }

    @Test
    void travelerLandsOnExploreTrips() throws Exception {
        signIn("ROLE_TRAVELER");
        assertThat(response.getRedirectedUrl()).isEqualTo("/discover");
    }

    @Test
    void adminLandsOnTheAdminDashboard() throws Exception {
        signIn("ROLE_ADMIN");
        assertThat(response.getRedirectedUrl()).isEqualTo("/admin");
    }

    @Test
    void thePageAskedForBeforeSignInComesFirstAndIsUsedOnce() throws Exception {
        MockHttpServletRequest asked = new MockHttpServletRequest("GET", "/invitations/abc");
        asked.setServerName("localhost");
        asked.setSession(request.getSession());
        new HttpSessionRequestCache().saveRequest(asked, new MockHttpServletResponse());

        signIn("ROLE_TRAVELER");
        assertThat(response.getRedirectedUrl()).contains("/invitations/abc");

        response = new MockHttpServletResponse();
        signIn("ROLE_TRAVELER");
        assertThat(response.getRedirectedUrl()).isEqualTo("/discover");
    }

    @Test
    void signInResetsTheFailedCountAndRecordsTheTime() throws Exception {
        User user = new User();
        user.setFailedLoginCount(3);
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        signIn("ROLE_TRAVELER");

        assertThat(user.getFailedLoginCount()).isZero();
        assertThat(user.getLastLoginAt()).isNotNull();
        verify(users).save(user);
    }
}
