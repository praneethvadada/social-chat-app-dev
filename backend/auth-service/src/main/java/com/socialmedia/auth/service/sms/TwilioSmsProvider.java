package com.socialmedia.auth.service.sms;

import com.twilio.Twilio;
import com.twilio.rest.api.v2010.account.Message;
import com.twilio.type.PhoneNumber;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import com.socialmedia.auth.util.PhoneNumberValidator;

import jakarta.annotation.PostConstruct;

/**
 * Real SMS delivery via Twilio. Credentials come from environment
 * variables / a gitignored application-local.properties override (see
 * application-local.properties.example) — never hardcoded, never committed.
 * Provider failures are translated to a generic message by the caller
 * (PhoneOtpService) — this class only logs the internal detail.
 */
@Service
@ConditionalOnProperty(name = "sms.provider", havingValue = "twilio")
public class TwilioSmsProvider implements SmsProvider {
    private static final Logger log = LoggerFactory.getLogger(TwilioSmsProvider.class);

    @Value("${sms.twilio.account-sid:}")
    private String accountSid;

    @Value("${sms.twilio.auth-token:}")
    private String authToken;

    @Value("${sms.twilio.from-number:}")
    private String fromNumber;

    /** Brand name shown instead of a phone number where carriers allow it (e.g. REVWORLD). Up to 11 letters/digits. */
    @Value("${sms.twilio.sender-id:}")
    private String senderId;

    /** Comma-separated country prefixes that get the sender-id (default India). Everyone else gets from-number: the US and Canada do not allow names. */
    @Value("${sms.twilio.sender-id-country-prefixes:+91}")
    private String senderIdPrefixes;

    /** Must match the registered template exactly in countries with template registration (India DLT). {otp} is replaced. */
    @Value("${sms.twilio.message-template:Your verification code is {otp}. It expires shortly. Do not share this code.}")
    private String messageTemplate;

    @PostConstruct
    void init() {
        if (accountSid.isBlank() || authToken.isBlank() || (fromNumber.isBlank() && senderId.isBlank())) {
            log.warn("sms.provider=twilio but Twilio is not fully configured — OTP sends will fail until sms.twilio.account-sid/auth-token and a sender (from-number and/or sender-id) are set");
            return;
        }
        if (!senderId.isBlank() && !isValidSenderId(senderId)) {
            log.warn("sms.twilio.sender-id '{}' is not a valid alphanumeric sender id (1-11 letters/digits, at least one letter) - it will be ignored", senderId);
            senderId = "";
        }
        Twilio.init(accountSid, authToken);
    }

    @Override
    public void sendOtp(String phoneNumberE164, String otp) {
        if (accountSid.isBlank() || authToken.isBlank()) {
            throw new IllegalStateException("SMS provider not configured");
        }
        String from = chooseSender(phoneNumberE164, isValidSenderId(senderId) ? senderId : "", senderIdPrefixes, fromNumber);
        if (from == null) {
            log.error("No SMS sender available for {} (set sms.twilio.from-number for countries that do not allow a sender-id)", PhoneNumberValidator.mask(phoneNumberE164));
            throw new IllegalStateException("SMS provider not configured");
        }
        try {
            Message.creator(
                    new PhoneNumber(phoneNumberE164),
                    new PhoneNumber(from),
                    buildBody(messageTemplate, otp)
            ).create();
            log.info("OTP SMS dispatched to {}", PhoneNumberValidator.mask(phoneNumberE164));
        } catch (Exception e) {
            // Never leak provider internals (status codes, account details) to callers.
            log.error("Twilio send failed for {}: {}", PhoneNumberValidator.mask(phoneNumberE164), e.getMessage());
            throw new RuntimeException("Failed to send OTP via SMS provider");
        }
    }

    /** Sender-id for the configured country prefixes (India), the phone number for everyone else; null when nothing usable is configured. */
    static String chooseSender(String toE164, String senderId, String senderIdPrefixes, String fromNumber) {
        boolean hasName = senderId != null && !senderId.isBlank();
        if (hasName && toE164 != null && senderIdPrefixes != null) {
            for (String prefix : senderIdPrefixes.split(",")) {
                String p = prefix.trim();
                if (!p.isEmpty() && toE164.startsWith(p)) return senderId.trim();
            }
        }
        return fromNumber != null && !fromNumber.isBlank() ? fromNumber.trim() : null;
    }

    /** Twilio alphanumeric sender id: 1-11 letters/digits with at least one letter (digits only would be read as a phone number). */
    static boolean isValidSenderId(String s) {
        return s != null && s.matches("[A-Za-z0-9]{1,11}") && s.matches(".*[A-Za-z].*");
    }

    static String buildBody(String template, String otp) {
        String t = template == null || template.isBlank() ? "Your verification code is {otp}. It expires shortly. Do not share this code." : template;
        return t.contains("{otp}") ? t.replace("{otp}", otp) : t + " " + otp;
    }
}
