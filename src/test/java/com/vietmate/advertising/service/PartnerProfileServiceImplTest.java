package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.PartnerForm;
import com.vietmate.advertising.entity.AdEnums.BusinessType;
import com.vietmate.advertising.entity.AdEnums.PartnerStatus;
import com.vietmate.advertising.entity.AdEnums.Placement;
import com.vietmate.advertising.entity.AdPrice;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdPriceRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.impl.PartnerProfileServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** W11-4.1: UC133 Register as Partner, UC134 Update Partner Profile, UC135 View Advertising Prices. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PartnerProfileServiceImplTest {

    private static final Long USER = 5L;
    private static final Long NEWCOMER = 6L;
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 19);

    @Mock PartnerRepository partners;
    @Mock AdPriceRepository prices;

    private PartnerProfileServiceImpl service;
    private Partner partner;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(TODAY.atStartOfDay(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant(), ZoneId.of("Asia/Ho_Chi_Minh"));
        service = new PartnerProfileServiceImpl(partners, prices, Optional.of(clock));
        partner = new Partner();
        partner.setId(1L);
        partner.setUserId(USER);
        partner.setBusinessName("Homestay Phố Núi");
        partner.setBusinessType(BusinessType.HOTEL);
        partner.setPhoneNumber("0912345678");
        partner.setContactEmail("a@phonui.vn");
        when(partners.findByUserId(USER)).thenReturn(Optional.of(partner));
        when(partners.findByUserId(NEWCOMER)).thenReturn(Optional.empty());
        when(partners.saveAndFlush(any())).thenAnswer(i -> { Partner p = i.getArgument(0); p.setId(2L); return p; });
    }

    private static PartnerForm form(String name, String phone, String email, String address) {
        PartnerForm f = new PartnerForm();
        f.setBusinessName(name);
        f.setBusinessType(BusinessType.RESTAURANT);
        f.setPhoneNumber(phone);
        f.setContactEmail(email);
        f.setAddress(address);
        return f;
    }

    private static AdPrice price(Placement p, long fee, LocalDate from) {
        return new AdPrice(p, BigDecimal.valueOf(fee), BigDecimal.valueOf(2000), from, null);
    }

    @Test
    @DisplayName("UC133 register: profile saved ACTIVE for the user, values trimmed, phone without spaces, e-mail lower case")
    void register() {
        Long id = service.register(NEWCOMER, form("  Bếp Nhà Mây ", "0912 345.678", " LienHe@BepMay.VN ", "  "));

        assertThat(id).isEqualTo(2L);
        ArgumentCaptor<Partner> saved = ArgumentCaptor.forClass(Partner.class);
        verify(partners).saveAndFlush(saved.capture());
        Partner p = saved.getValue();
        assertThat(p.getUserId()).isEqualTo(NEWCOMER);
        assertThat(p.getStatus()).isEqualTo(PartnerStatus.ACTIVE);
        assertThat(p.getBusinessName()).isEqualTo("Bếp Nhà Mây");
        assertThat(p.getBusinessType()).isEqualTo(BusinessType.RESTAURANT);
        assertThat(p.getPhoneNumber()).isEqualTo("0912345678");
        assertThat(p.getContactEmail()).isEqualTo("lienhe@bepmay.vn");
        assertThat(p.getAddress()).isNull();
    }

    @Test
    @DisplayName("UC133 register: a user who is already a partner is refused; two tabs at once hit the unique key -> same message")
    void registerTwice() {
        assertThatThrownBy(() -> service.register(USER, form("X", "0912345678", "x@x.vn", null)))
                .isInstanceOf(AdRuleException.class).hasMessage(PartnerProfileServiceImpl.ALREADY_PARTNER);
        verify(partners, never()).saveAndFlush(any());

        doThrow(new DataIntegrityViolationException("uk_partners_user")).when(partners).saveAndFlush(any());
        assertThatThrownBy(() -> service.register(NEWCOMER, form("X", "0912345678", "x@x.vn", null)))
                .isInstanceOf(AdRuleException.class).hasMessage(PartnerProfileServiceImpl.ALREADY_PARTNER);
    }

    @Test
    @DisplayName("UC133 / UC134: a phone that is not 0 or +84 followed by 9 digits is refused and nothing changes")
    void badPhone() {
        assertThatThrownBy(() -> service.register(NEWCOMER, form("X", "091234", "x@x.vn", null)))
                .isInstanceOf(AdRuleException.class).hasMessage(PartnerProfileServiceImpl.BAD_PHONE);
        assertThatThrownBy(() -> service.update(USER, form("Tên mới", "1912345678", "x@x.vn", null)))
                .isInstanceOf(AdRuleException.class).hasMessage(PartnerProfileServiceImpl.BAD_PHONE);
        assertThat(partner.getBusinessName()).isEqualTo("Homestay Phố Núi");
        service.update(USER, form("Tên mới", "+84 912 345 678", "x@x.vn", null));
        assertThat(partner.getPhoneNumber()).isEqualTo("+84912345678");
    }

    @Test
    @DisplayName("UC134 update: the fields change, the status (BLOCKED) stays; a user who is not a partner is refused")
    void update() {
        partner.setStatus(PartnerStatus.BLOCKED);
        service.update(USER, form("Homestay Phố Núi 2", "0987654321", "b@phonui.vn", "12 Trần Phú, Đà Lạt"));

        assertThat(partner.getBusinessName()).isEqualTo("Homestay Phố Núi 2");
        assertThat(partner.getBusinessType()).isEqualTo(BusinessType.RESTAURANT);
        assertThat(partner.getAddress()).isEqualTo("12 Trần Phú, Đà Lạt");
        assertThat(partner.getStatus()).isEqualTo(PartnerStatus.BLOCKED);
        verify(partners).save(partner);

        assertThatThrownBy(() -> service.update(NEWCOMER, form("X", "0912345678", "x@x.vn", null)))
                .isInstanceOf(AdRuleException.class).hasMessage(PartnerProfileServiceImpl.NOT_PARTNER);
    }

    @Test
    @DisplayName("UC135 prices: current price of each side, coming prices soonest first, older ones as history")
    void prices() {
        AdPrice leftNext = price(Placement.LEFT, 350_000, TODAY.plusDays(12));
        AdPrice leftNow = price(Placement.LEFT, 300_000, TODAY.minusDays(10));
        AdPrice rightNow = price(Placement.RIGHT, 250_000, TODAY);
        AdPrice leftOld = price(Placement.LEFT, 200_000, TODAY.minusDays(60));
        AdPrice rightNext = price(Placement.RIGHT, 280_000, TODAY.plusDays(1));
        when(prices.findAllByOrderByEffectiveFromDescPlacementAsc())
                .thenReturn(List.of(leftNext, rightNext, rightNow, leftNow, leftOld));

        PartnerProfileService.Prices p = service.prices(USER);

        assertThat(p.today()).isEqualTo(TODAY);
        assertThat(p.current()).containsExactly(leftNow, rightNow);
        assertThat(p.upcoming()).containsExactly(rightNext, leftNext);
        assertThat(p.history()).containsExactly(leftOld);
    }

    @Test
    @DisplayName("UC135 prices: Partner only (permission matrix); no prices set gives empty lists")
    void pricesPartnerOnly() {
        assertThatThrownBy(() -> service.prices(NEWCOMER))
                .isInstanceOf(AdRuleException.class).hasMessage(PartnerProfileServiceImpl.NOT_PARTNER);
        when(prices.findAllByOrderByEffectiveFromDescPlacementAsc()).thenReturn(List.of());
        assertThat(service.prices(USER).current()).isEmpty();
    }
}
