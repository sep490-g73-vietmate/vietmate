package com.vietmate.account.controller;

import com.vietmate.account.dto.ProfilePrivacyView;
import com.vietmate.account.service.ProfilePrivacyService;
import com.vietmate.account.service.ProfileService;
import com.vietmate.member.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** W9 3.7 (UC019, DR-54): a LOCKED, DEACTIVATED or unknown account gets the same MSG27 page and its profile is never read. */
class PublicProfileUnavailableTest {

    private ProfileService profileService;
    private ProfilePrivacyService privacyService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        profileService = mock(ProfileService.class);
        privacyService = mock(ProfilePrivacyService.class);
        mvc = MockMvcBuilders.standaloneSetup(
                new PublicProfileController(profileService, privacyService, mock(CurrentUserService.class))).build();
    }

    @ParameterizedTest(name = "user {0}")
    @ValueSource(longs = {7L, 8L, 999L})   // locked, deactivated, not existing: the service answers the same
    @DisplayName("MSG27 page with 404, no name or avatar loaded")
    void unavailableProfile(long id) throws Exception {
        when(privacyService.view(eq(id), any(), anyBoolean())).thenReturn(ProfilePrivacyView.unavailable());

        mvc.perform(get("/users/" + id))
                .andExpect(status().isNotFound())
                .andExpect(view().name("account/profile-unavailable"))
                .andExpect(model().attribute("message", ProfilePrivacyView.MSG27_UNAVAILABLE))
                .andExpect(model().attributeDoesNotExist("profile", "privacy"));
        verifyNoInteractions(profileService);
    }
}
