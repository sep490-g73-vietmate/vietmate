package com.vietmate.account.service;

import com.vietmate.account.dto.IdVerificationRequest;
import com.vietmate.account.dto.IdVerificationViewDto;

public interface VerificationService {

    IdVerificationViewDto getVerificationStatus(String email);

    void submitVerification(String email, IdVerificationRequest request);
}

