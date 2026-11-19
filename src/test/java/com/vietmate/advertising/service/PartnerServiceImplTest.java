package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.PartnerForm;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.impl.PartnerServiceImpl;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.service.CurrentUserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Optional;

import static com.vietmate.advertising.service.AdTestData.partner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** UC133, UC134 (BR-26, MSG113). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PartnerServiceImplTest {

    @Mock PartnerRepository partners;
    @Mock CurrentUserService users;

    private PartnerForm form() {
        PartnerForm f = new PartnerForm();
        f.setBusinessName(" Homestay Phố Núi ");
        f.setBusinessType(AdEnums.BusinessType.HOTEL);
        f.setPhoneNumber("0912345678");
        f.setContactEmail("a@b.vn");
        f.setTaxCode("");
        return f;
    }

    @Test
    void onlyAVerifiedTravelerRegistersOnce() {
        PartnerServiceImpl service = new PartnerServiceImpl(partners, users);
        when(users.brief(5L)).thenReturn(new UserBrief(5L, "dung", "Dũng", "d@b.vn", null, false));
        assertThatThrownBy(() -> service.register(5L, form())).hasMessage(AdRules.MSG113);

        when(users.brief(3L)).thenReturn(new UserBrief(3L, "binh", "Bình", "b@b.vn", null, true));
        when(partners.save(any())).thenAnswer(i -> i.getArgument(0));
        var p = service.register(3L, form());
        assertThat(p.getBusinessName()).isEqualTo("Homestay Phố Núi");
        assertThat(p.getTaxCode()).isNull();
        assertThat(p.getWalletBalance()).isZero();

        when(partners.findByUserId(3L)).thenReturn(Optional.of(partner(1, 3, 0)));
        assertThatThrownBy(() -> service.register(3L, form())).isInstanceOf(AdRuleException.class);
    }
}
