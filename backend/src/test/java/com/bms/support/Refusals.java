package com.bms.support;

import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Checks a refusal the way a client reads it: its status, and its code in the envelope. */
public final class Refusals {

    private Refusals() {
    }

    public static ResultActions assertRefused(ResultActions result, HttpStatus status, String code) throws Exception {
        return result
                .andExpect(status().is(status.value()))
                .andExpect(jsonPath("$.error.code").value(code))
                .andExpect(jsonPath("$.error.message").isString());
    }
}
