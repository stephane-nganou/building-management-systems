package com.bms.common.exception;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The client translates every code the API can send, so it keeps their list:
 * this test fails until that list is the enum's, in its order.
 */
class ErrorCodesFileTest {

    private static final Path CODES = Path.of("../frontend/src/app/i18n/error-codes.json");

    @Test
    void theFrontendListsEveryCodeTheApiCanSend() {
        List<String> listed = JsonMapper.shared().readValue(CODES.toFile(), new TypeReference<>() { });
        List<String> codes = Arrays.stream(ErrorCode.values()).map(ErrorCode::code).toList();

        assertThat(listed).as("%s, written from ErrorCode", CODES).isEqualTo(codes);
    }
}
