package com.socialmedia.auth.service.sms;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TwilioSenderSelectionTest {
    private static final String NAME = "REVWORLD", NUMBER = "+14155550123";

    @Test void indiaGetsTheBrandName() { assertEquals(NAME, TwilioSmsProvider.chooseSender("+919876543210", NAME, "+91", NUMBER)); }
    @Test void usAndCanadaAlwaysGetThePhoneNumber() {
        assertEquals(NUMBER, TwilioSmsProvider.chooseSender("+14085551234", NAME, "+91", NUMBER));
        assertEquals(NUMBER, TwilioSmsProvider.chooseSender("+16475551234", NAME, "+91", NUMBER));
    }
    @Test void withoutABrandNameEveryoneGetsTheNumber() { assertEquals(NUMBER, TwilioSmsProvider.chooseSender("+919876543210", "", "+91", NUMBER)); }
    @Test void indiaWithNameButNoNumberStillWorks() { assertEquals(NAME, TwilioSmsProvider.chooseSender("+919876543210", NAME, "+91", "")); }
    @Test void usWithOnlyANameHasNoSender() { assertNull(TwilioSmsProvider.chooseSender("+14085551234", NAME, "+91", "")); }
    @Test void prefixListCanHaveSeveralCountries() { assertEquals(NAME, TwilioSmsProvider.chooseSender("+447700900123", NAME, "+91, +44", NUMBER)); }
    @Test void numberStartingWith91InAnotherCountryCodeIsNotIndia() { assertEquals(NUMBER, TwilioSmsProvider.chooseSender("+1914555123", NAME, "+91", NUMBER)); }

    @Test void senderIdRules() {
        assertTrue(TwilioSmsProvider.isValidSenderId("REVWORLD"));
        assertTrue(TwilioSmsProvider.isValidSenderId("Rev2World"));
        assertFalse(TwilioSmsProvider.isValidSenderId("REV WORLD"));
        assertFalse(TwilioSmsProvider.isValidSenderId("REVOLUTIONWORLD"));   // 15 chars
        assertFalse(TwilioSmsProvider.isValidSenderId("123456"));            // would be read as a phone number
        assertFalse(TwilioSmsProvider.isValidSenderId(""));
        assertFalse(TwilioSmsProvider.isValidSenderId(null));
    }

    @Test void bodyTemplate() {
        assertEquals("123456 is your REVWORLD code", TwilioSmsProvider.buildBody("{otp} is your REVWORLD code", "123456"));
        assertEquals("Your code. 123456", TwilioSmsProvider.buildBody("Your code.", "123456"));
        assertTrue(TwilioSmsProvider.buildBody(null, "123456").contains("123456"));
    }
}
