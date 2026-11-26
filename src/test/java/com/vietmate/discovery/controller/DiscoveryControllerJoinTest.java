package com.vietmate.discovery.controller;

import com.vietmate.common.exception.NotFoundException;
import com.vietmate.discovery.service.DiscoveryRuleException;
import com.vietmate.discovery.service.JoinRequestService;
import com.vietmate.discovery.service.PublicTripService;
import com.vietmate.member.service.CurrentUserService;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** UC023 send join request: where the user lands after a refusal (DEF-48). */
class DiscoveryControllerJoinTest {

    private final PublicTripService tripService = mock(PublicTripService.class);
    private final JoinRequestService joinService = mock(JoinRequestService.class);
    private final CurrentUserService users = mock(CurrentUserService.class);
    private final DiscoveryController controller = new DiscoveryController(tripService, joinService, users);
    private final UsernamePasswordAuthenticationToken auth =
            new UsernamePasswordAuthenticationToken("em@example.com", "x", List.of());

    @Test
    void refusalForATripWithoutDetailPageGoesToTheTripList() {
        when(users.requireUserId("em@example.com")).thenReturn(6L);
        doThrow(new DiscoveryRuleException("Chuyến đi này không còn nhận thành viên mới."))
                .when(joinService).send(2L, 6L, "x");
        when(tripService.detail(any(), any())).thenThrow(new NotFoundException("Public trip 2"));
        RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

        String view = controller.join(2L, "x", auth, ra);

        assertThat(view).isEqualTo("redirect:/discover");
        assertThat(ra.getFlashAttributes().get("errorMessage")).isEqualTo("Chuyến đi này không còn nhận thành viên mới.");
    }

    @Test
    void refusalForAVisibleTripStaysOnTheTripPage() {
        when(users.requireUserId("em@example.com")).thenReturn(6L);
        doThrow(new DiscoveryRuleException("Lời nhắn tối đa 500 ký tự.")).when(joinService).send(3L, 6L, "x");
        RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

        assertThat(controller.join(3L, "x", auth, ra)).isEqualTo("redirect:/discover/3");
        assertThat(ra.getFlashAttributes().get("errorMessage")).isEqualTo("Lời nhắn tối đa 500 ký tự.");
    }
}
