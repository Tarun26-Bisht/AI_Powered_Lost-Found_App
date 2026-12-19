package com.example.lostfoundai;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PhoneNumberHelperTest {

    @Test
    public void normalizesLocalAndInternationalPhoneFormats() {
        assertEquals(
                "02079460123",
                PhoneNumberHelper.normalize("020 7946 0123")
        );
        assertEquals(
                "+14155550123",
                PhoneNumberHelper.normalize("+1 (415) 555-0123")
        );
        assertTrue(PhoneNumberHelper.isInternational("+1 415 555 0123"));
        assertFalse(PhoneNumberHelper.isInternational("020 7946 0123"));
    }

    @Test
    public void rejectsLettersAndNumbersOutsideSupportedLengths() {
        assertNull(PhoneNumberHelper.normalize("555-ABC-1234"));
        assertNull(PhoneNumberHelper.normalize("123456"));
        assertNull(PhoneNumberHelper.normalize("+0123456789"));
        assertNull(PhoneNumberHelper.normalize("+1234567890123456"));
    }
}
