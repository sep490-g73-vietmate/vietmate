package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.PartnerForm;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdEnums.PartnerVerification;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.impl.PartnerServiceImpl;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.common.storage.StoredFile;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDateTime;
import java.util.Optional;

import static com.vietmate.advertising.service.AdTestData.partner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** UC133, UC134 (BR-26, BR-34, MSG113 – MSG115). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PartnerServiceImplTest {

    @Mock PartnerRepository partners;
    @Mock CurrentUserService users;
    @Mock FileStorageService files;

    private PartnerServiceImpl service;
    private final MockMultipartFile licence = new MockMultipartFile("licence", "gpkd.pdf", "application/pdf", new byte[]{1, 2, 3});

    @BeforeEach
    void setUp() {
        service = new PartnerServiceImpl(partners, users, files);
        when(users.brief(3L)).thenReturn(new UserBrief(3L, "binh", "Bình", "b@b.vn", null, true));
        when(partners.save(any())).thenAnswer(i -> i.getArgument(0));
        when(files.store(any(), anyString(), any())).thenReturn(new StoredFile("private/partner-licences/new.pdf", "gpkd.pdf", "application/pdf", 3));
    }

    private PartnerForm form(String taxCode) {
        PartnerForm f = new PartnerForm();
        f.setBusinessName(" Homestay Phố Núi ");
        f.setBusinessType(AdEnums.BusinessType.HOTEL);
        f.setPhoneNumber("0912345678");
        f.setContactEmail("a@b.vn");
        f.setTaxCode(taxCode);
        return f;
    }

    @Test
    void onlyAVerifiedTravelerRegistersOnce() {
        when(users.brief(5L)).thenReturn(new UserBrief(5L, "dung", "Dũng", "d@b.vn", null, false));
        assertThatThrownBy(() -> service.register(5L, form("5801234567"), licence)).hasMessage(AdRules.MSG113);

        var p = service.register(3L, form("5801234567"), licence);
        assertThat(p.getBusinessName()).isEqualTo("Homestay Phố Núi");
        assertThat(p.getWalletBalance()).isZero();

        when(partners.findByUserId(3L)).thenReturn(Optional.of(partner(1, 3, 0)));
        assertThatThrownBy(() -> service.register(3L, form("5801234567"), licence)).isInstanceOf(AdRuleException.class);
    }

    @Test
    void registrationKeepsTheDocumentsAndWaitsForTheAdmin() {
        Partner p = service.register(3L, form("5801234567-001"), licence);
        assertThat(p.getTaxCode()).isEqualTo("5801234567-001");
        assertThat(p.getLicencePath()).isEqualTo("private/partner-licences/new.pdf");
        assertThat(p.getVerificationStatus()).isEqualTo(PartnerVerification.PENDING);
        assertThat(p.isApproved()).isFalse();
        verify(files).store(eq(licence), eq(AdRules.LICENCE_FOLDER), eq(AdRules.LICENCE));
    }

    @Test
    void taxCodeFollowsMsg114AndMsg115() {
        assertThatThrownBy(() -> service.register(3L, form("12345"), licence)).hasMessage(AdRules.MSG114);
        assertThatThrownBy(() -> service.register(3L, form("58012345678"), licence)).hasMessage(AdRules.MSG114);
        assertThatThrownBy(() -> service.register(3L, form("5801234567-01"), licence)).hasMessage(AdRules.MSG114);
        assertThatThrownBy(() -> service.register(3L, form(""), licence)).hasMessage(AdRules.MSG114);

        when(partners.findByTaxCode("5801234567")).thenReturn(Optional.of(partner(9, 8, 0)));
        assertThatThrownBy(() -> service.register(3L, form("5801234567"), licence)).hasMessage(AdRules.MSG115);
        verify(partners, never()).save(any());
    }

    @Test
    void theLicenceIsRequiredAndChecked() {
        assertThatThrownBy(() -> service.register(3L, form("5801234567"), null)).isInstanceOf(AdRuleException.class);
        assertThatThrownBy(() -> service.register(3L, form("5801234567"),
                new MockMultipartFile("licence", "x.pdf", "application/pdf", new byte[0]))).isInstanceOf(AdRuleException.class);
        when(files.store(any(), anyString(), any())).thenThrow(new FileStorageException("too large"));
        assertThatThrownBy(() -> service.register(3L, form("5801234567"), licence)).isInstanceOf(AdRuleException.class);
        verify(partners, never()).save(any());
    }

    @Test
    void contactChangesKeepTheApproval() {
        Partner p = approved();
        boolean resubmitted = service.update(3L, form("0000000001"), null);
        assertThat(resubmitted).isFalse();
        assertThat(p.isApproved()).isTrue();
        assertThat(p.getBusinessName()).isEqualTo("Homestay Phố Núi");
    }

    @Test
    void newDocumentsGoBackToTheAdmin() {
        Partner p = approved();
        assertThat(service.update(3L, form("0000000002"), null)).isTrue();
        assertThat(p.getVerificationStatus()).isEqualTo(PartnerVerification.PENDING);
        assertThat(p.getReviewedBy()).isNull();

        p = approved();
        assertThat(service.update(3L, form("0000000001"), licence)).isTrue();
        assertThat(p.getLicencePath()).isEqualTo("private/partner-licences/new.pdf");
        assertThat(p.getVerificationStatus()).isEqualTo(PartnerVerification.PENDING);
        verify(files).delete("private/partner-licences/p1.png");
    }

    @Test
    void aRejectedProfileIsSentAgainOnSave() {
        Partner p = approved();
        p.setVerificationStatus(PartnerVerification.REJECTED);
        p.setRejectReason("Giấy phép mờ");
        assertThat(service.update(3L, form("0000000001"), null)).isTrue();
        assertThat(p.getVerificationStatus()).isEqualTo(PartnerVerification.PENDING);
        assertThat(p.getRejectReason()).isNull();
    }

    @Test
    void theTaxCodeOfAnotherPartnerCannotBeTaken() {
        approved();
        when(partners.findByTaxCode("0000000009")).thenReturn(Optional.of(partner(9, 8, 0)));
        assertThatThrownBy(() -> service.update(3L, form("0000000009"), null)).hasMessage(AdRules.MSG115);
    }

    private Partner approved() {
        Partner p = partner(1, 3, 0);
        p.setReviewedBy(1L);
        p.setReviewedAt(LocalDateTime.of(2026, 11, 20, 9, 0));
        when(partners.findByUserId(3L)).thenReturn(Optional.of(p));
        when(partners.findByTaxCode("0000000001")).thenReturn(Optional.of(p));
        return p;
    }
}
