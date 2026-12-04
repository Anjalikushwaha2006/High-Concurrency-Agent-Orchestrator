package com.zaalima.orchestrator;

import static org.junit.jupiter.api.Assertions.*;

import com.zaalima.orchestrator.service.EndpointValidator;
import org.junit.jupiter.api.Test;

class EndpointValidatorTest {

    @Test
    void acceptsNormalUrls() {
        assertTrue(EndpointValidator.isValid("http://localhost:7001"));
        assertTrue(EndpointValidator.isValid("https://agents.example.com/path"));
        assertTrue(EndpointValidator.isValid("grpc://10.0.0.5:9000"));
        assertTrue(EndpointValidator.isValid("HTTP://Example.com"));
    }

    @Test
    void rejectsBadValues() {
        assertFalse(EndpointValidator.isValid(null));
        assertFalse(EndpointValidator.isValid(""));
        assertFalse(EndpointValidator.isValid("   "));
        assertFalse(EndpointValidator.isValid("not-a-url"));
        assertFalse(EndpointValidator.isValid("ftp://host"));
        assertFalse(EndpointValidator.isValid("http://"));
        assertFalse(EndpointValidator.isValid("localhost:7001"));
        assertFalse(EndpointValidator.isValid("http://a b.com"));
        assertFalse(EndpointValidator.isValid("http://" + "a".repeat(2100)));
    }
}
