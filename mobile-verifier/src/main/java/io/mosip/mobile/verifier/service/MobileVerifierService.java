package io.mosip.mobile.verifier.service;

import io.mosip.mobile.verifier.dto.MobileVerifierResponseDto;
import org.springframework.http.ResponseEntity;

public interface MobileVerifierService {
    ResponseEntity<MobileVerifierResponseDto> process(String idNumber, String phone, Boolean isCitizen);
}

