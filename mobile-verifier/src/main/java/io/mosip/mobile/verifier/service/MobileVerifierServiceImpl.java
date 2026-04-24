package io.mosip.mobile.verifier.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.mosip.mobile.verifier.dto.MobileVerifierResponseDto;
import io.mosip.mobile.verifier.dto.VerifyRequestDto;
import io.mosip.mobile.verifier.exception.MobileVerifierErrorCodes;
import io.mosip.mobile.verifier.exception.ValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import static io.mosip.mobile.verifier.exception.MobileVerifierErrorCodes.*;


@Service
public class MobileVerifierServiceImpl implements MobileVerifierService {

    @Value("${verify.api.url}")
    private String verifyApiUrl;
    @Value("${verify.api.key}")
    private String apiKey;

    private final RestTemplate restTemplate = new RestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final Logger LOGGER =
            LoggerFactory.getLogger(MobileVerifierServiceImpl.class);

    @Override
    public ResponseEntity<MobileVerifierResponseDto> process(String idNumber, String phone,Boolean isCitizen) {

        LOGGER.info("Mobile verification request received");

        try {
            validateInputs(idNumber, phone, isCitizen);

            VerifyRequestDto request = new VerifyRequestDto();
            request.setidNumber(idNumber);
            request.setPhone(phone);
            request.setIsCitizen(isCitizen);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("x-api-key", apiKey);

            HttpEntity<VerifyRequestDto> entity = new HttpEntity<>(request, headers);

            LOGGER.info("Calling external verification API: {}", verifyApiUrl);

            ResponseEntity<String> response =
                    restTemplate.postForEntity(verifyApiUrl, entity, String.class);

            LOGGER.info("External API Status: {}", response.getStatusCode());
            LOGGER.info("External API Response: {}", response.getBody());

            return buildResponseFromExternal(response.getBody(), response.getStatusCode());

        } catch (HttpStatusCodeException ex) {
            LOGGER.warn(
                    "External API returned non-success status: {} body: {}",
                    ex.getStatusCode(),
                    ex.getResponseBodyAsString()
            );
            return buildResponseFromExternal(ex.getResponseBodyAsString(), ex.getStatusCode());
        } catch (ResourceAccessException ex) {
            LOGGER.error("External API is unreachable", ex);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(
                    new MobileVerifierResponseDto(
                            "FAILURE",
                            "Verification service unavailable. Try again later.",
                            MobileVerifierErrorCodes.SYSTEM_ERROR
                    )
            );

        } catch (ValidationException ex) {

            LOGGER.warn("Validation failure: {}", ex.getErrorCode());

            return ResponseEntity.badRequest().body(
                    new MobileVerifierResponseDto(
                            "FAILURE",
                            resolveErrorMessage(ex.getErrorCode()),
                            ex.getErrorCode()
                    )
            );
        }catch (Exception ex) {

            LOGGER.error("Error calling verification API", ex);

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    new MobileVerifierResponseDto(
                            "FAILURE",
                            "Verification service unavailable. Try again later.",
                            MobileVerifierErrorCodes.SYSTEM_ERROR
                    )
            );
        }
    }

    private ResponseEntity<MobileVerifierResponseDto> buildResponseFromExternal(String responseBody, HttpStatus statusCode) {
        boolean success = statusCode.is2xxSuccessful();
        String status = success ? "SUCCESS" : "FAILURE";
        String message = success
                ? "Mobile number verified successfully"
                : "Verification failed. Please verify details.";
        String errorCode = null;

        if (responseBody != null && !responseBody.isBlank()) {
            try {
                JsonNode root = objectMapper.readTree(responseBody);

                if (root.hasNonNull("status")) {
                    status = root.get("status").asText(status);
                }
                if (root.hasNonNull("message")) {
                    message = root.get("message").asText(message);
                } else if (root.hasNonNull("errorMessage")) {
                    message = root.get("errorMessage").asText(message);
                }
                if (root.hasNonNull("errorCode")) {
                    errorCode = root.get("errorCode").asText();
                } else if (root.hasNonNull("code")) {
                    errorCode = root.get("code").asText();
                }
            } catch (Exception ex) {
                message = responseBody;
            }
        }

        MobileVerifierResponseDto response;
        if (errorCode == null || errorCode.isBlank()) {
            response = new MobileVerifierResponseDto(status, message);
        } else {
            response = new MobileVerifierResponseDto(status, message, errorCode);
        }

        return ResponseEntity.status(statusCode).body(response);
    }


    private void validateInputs(String idNumber, String phone,Boolean isCitizen) {

        if (idNumber == null || idNumber.isBlank()) {
            throw new ValidationException(EMPTY_INPUT);
        }

//        if (!idNumber.matches("[0-9]{12}")) {
//            throw new ValidationException(INVALID_NATIONAL_ID);
//        }

        if (phone == null || phone.isBlank()) {
            throw new ValidationException(EMPTY_INPUT);
        }

        if (!phone.matches("^[56][0-9]{7}$")) {
            throw new ValidationException(INVALID_PHONE);
        }

        if (isCitizen == null) {
            throw new ValidationException(EMPTY_INPUT);
        }


    }


    private String resolveErrorMessage(String errorCode) {

        if (EMPTY_INPUT.equals(errorCode)) {
            return "Input fields must not be empty";
        } else if (INVALID_NATIONAL_ID.equals(errorCode)) {
            return "National idNumber must be 12 digits";
        } else if (INVALID_PHONE.equals(errorCode)) {
            return "Invalid phone number format";
        }

        return "Invalid request";
    }
}
