package com.vietmate.member.service;

import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.impl.TripPermissionServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TripPermissionServiceImplTest {

    @Mock TripMemberRepository repository;

    private TripPermissionServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new TripPermissionServiceImpl(repository);
    }

    private static TripMember member(TripRole role, MemberStatus status) {
        TripMember m = new TripMember(10L, 1L, role);
        m.setStatus(status);
        return m;
    }

    @Test
    void activeOwnerIsOwnerAndMember() {
        when(repository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(member(TripRole.OWNER, MemberStatus.ACTIVE)));

        assertThat(service.isOwner(10L, 1L)).isTrue();
        assertThat(service.isActiveMember(10L, 1L)).isTrue();
        assertThatNoException().isThrownBy(() -> service.requireOwner(10L, 1L));
    }

    @Test
    void memberIsNotOwner() {
        when(repository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(member(TripRole.MEMBER, MemberStatus.ACTIVE)));

        assertThat(service.isOwner(10L, 1L)).isFalse();
        assertThatThrownBy(() -> service.requireOwner(10L, 1L)).isInstanceOf(AccessDeniedException.class);
        assertThatNoException().isThrownBy(() -> service.requireMember(10L, 1L));
    }

    @Test
    void personWhoLeftHasNoAccess() {
        when(repository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(member(TripRole.MEMBER, MemberStatus.LEFT)));

        assertThat(service.isActiveMember(10L, 1L)).isFalse();
        assertThatThrownBy(() -> service.requireMember(10L, 1L)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void strangerAndMissingIdsHaveNoAccess() {
        when(repository.findByTripIdAndUserId(10L, 5L)).thenReturn(Optional.empty());

        assertThat(service.isActiveMember(10L, 5L)).isFalse();
        assertThat(service.isOwner(null, 5L)).isFalse();
        assertThat(service.isActiveMember(10L, null)).isFalse();
    }

    @Test
    void addOwnerSavesAnActiveOwnerRow() {
        when(repository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.empty());

        service.addOwner(10L, 1L);

        ArgumentCaptor<TripMember> saved = ArgumentCaptor.forClass(TripMember.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getRole()).isEqualTo(TripRole.OWNER);
        assertThat(saved.getValue().getStatus()).isEqualTo(MemberStatus.ACTIVE);
    }

    @Test
    void addOwnerRefusesASecondRow() {
        when(repository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(member(TripRole.MEMBER, MemberStatus.ACTIVE)));

        assertThatThrownBy(() -> service.addOwner(10L, 1L)).isInstanceOf(IllegalStateException.class);
        verify(repository, never()).save(any());
    }
}
