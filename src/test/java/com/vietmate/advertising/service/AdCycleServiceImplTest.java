package com.vietmate.advertising.service;

import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdEnums.BannerStatus;
import com.vietmate.advertising.entity.AdEnums.PartnerStatus;
import com.vietmate.advertising.entity.AdEnums.StatementStatus;
import com.vietmate.advertising.entity.AdStatement;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdBannerRepository;
import com.vietmate.advertising.repository.AdStatementRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.impl.AdCycleServiceImpl;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Rule 23 of database/vietmate.sql: closing cycles and overdue statements. */
class AdCycleServiceImplTest {

    private final AdStatementRepository statements = mock(AdStatementRepository.class);
    private final AdBannerRepository banners = mock(AdBannerRepository.class);
    private final PartnerRepository partners = mock(PartnerRepository.class);
    private final AdCycleServiceImpl service = new AdCycleServiceImpl(statements, banners, partners, mock(NotificationService.class));

    private AdBanner banner;
    private Partner partner;
    private final LocalDateTime start = LocalDateTime.now().minusDays(31);

    @BeforeEach
    void setUp() {
        banner = new AdBanner();
        banner.setId(10L);
        banner.setPartnerId(2L);
        banner.setTitle("Homestay");
        banner.setStatus(BannerStatus.RUNNING);
        banner.setFixedFee(new BigDecimal("300000"));
        banner.setCpcPrice(new BigDecimal("2000"));
        banner.setCpcCapPerCycle(new BigDecimal("100000"));
        when(banners.findById(10L)).thenReturn(Optional.of(banner));
        partner = new Partner();
        partner.setId(2L);
        partner.setUserId(5L);
        when(partners.findById(2L)).thenReturn(Optional.of(partner));
    }

    private AdStatement endedCycle(int clicks) {
        AdStatement s = AdStatement.open(10L, 1, start, new BigDecimal("300000"));
        s.setValidClicks(clicks);
        when(statements.findByStatusAndCycleEndLessThanEqual(any(), any())).thenReturn(List.of(s));
        return s;
    }

    @Test
    void anEndedCycleGetsItsTotalsAndTheNextCycleOpens() {
        AdStatement s = endedCycle(12);

        assertThat(service.closeEndedCycles()).isEqualTo(1);

        assertThat(s.getStatus()).isEqualTo(StatementStatus.UNPAID);
        assertThat(s.getCpcAmount()).isEqualByComparingTo("24000");
        assertThat(s.getTotalAmount()).isEqualByComparingTo("324000");
        assertThat(s.getDueAt()).isEqualTo(s.getCycleEnd().plusDays(7));
        ArgumentCaptor<AdStatement> next = ArgumentCaptor.forClass(AdStatement.class);
        verify(statements).save(next.capture());
        assertThat(next.getValue().getCycleNo()).isEqualTo(2);
        assertThat(next.getValue().getCycleStart()).isEqualTo(s.getCycleEnd());
        assertThat(next.getValue().getStatus()).isEqualTo(StatementStatus.OPEN);
    }

    @Test
    void theCpcAmountStopsAtTheCap() {
        AdStatement s = endedCycle(500);
        service.closeEndedCycles();
        assertThat(s.getCpcAmount()).isEqualByComparingTo("100000");
        assertThat(s.getTotalAmount()).isEqualByComparingTo("400000");
    }

    @Test
    void aPausedBannerStillGetsTheNextCycleButAnEndedOneDoesNot() {
        endedCycle(0);
        banner.setStatus(BannerStatus.PAUSED);
        service.closeEndedCycles();
        verify(statements).save(any());

        AdStatementRepository other = mock(AdStatementRepository.class);
        AdCycleServiceImpl second = new AdCycleServiceImpl(other, banners, partners, mock(NotificationService.class));
        AdStatement s = AdStatement.open(10L, 1, start, new BigDecimal("300000"));
        when(other.findByStatusAndCycleEndLessThanEqual(any(), any())).thenReturn(List.of(s));
        banner.setStatus(BannerStatus.ENDED);
        second.closeEndedCycles();
        assertThat(s.getStatus()).isEqualTo(StatementStatus.UNPAID);
        verify(other, never()).save(any());
    }

    @Test
    void anOverdueStatementEndsRunningBannersClosesTheirCycleAndBlocksThePartner() {
        AdStatement late = AdStatement.open(10L, 1, start, new BigDecimal("300000"));
        late.close(start.plusDays(1), null, null);
        when(statements.findByStatusAndDueAtBefore(any(), any())).thenReturn(List.of(late));
        when(banners.findByPartnerIdAndStatus(2L, BannerStatus.RUNNING)).thenReturn(List.of(banner));
        AdStatement open = AdStatement.open(10L, 2, LocalDateTime.now().minusDays(2), new BigDecimal("300000"));
        when(statements.findFirstByBannerIdAndStatus(10L, StatementStatus.OPEN)).thenReturn(Optional.of(open));

        assertThat(service.markOverdue()).isEqualTo(1);

        assertThat(late.getStatus()).isEqualTo(StatementStatus.OVERDUE);
        assertThat(banner.getStatus()).isEqualTo(BannerStatus.ENDED);
        assertThat(banner.getEndedAt()).isNotNull();
        assertThat(open.getStatus()).isEqualTo(StatementStatus.UNPAID);
        assertThat(open.getTotalAmount()).isEqualByComparingTo("300000");
        assertThat(partner.getStatus()).isEqualTo(PartnerStatus.BLOCKED);
    }

    @Test
    void nothingDueChangesNothing() {
        when(statements.findByStatusAndCycleEndLessThanEqual(any(), any())).thenReturn(List.of());
        when(statements.findByStatusAndDueAtBefore(any(), any())).thenReturn(List.of());
        assertThat(service.closeEndedCycles()).isZero();
        assertThat(service.markOverdue()).isZero();
        verify(statements, never()).save(any());
    }
}
