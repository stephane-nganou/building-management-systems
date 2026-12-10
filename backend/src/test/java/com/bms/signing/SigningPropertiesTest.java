package com.bms.signing;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The application refuses to sign with a certificate it made itself, unless told this is development. */
class SigningPropertiesTest {

    @Test
    void noKeystoreFailsStartupOutsideDevelopment() {
        assertThatThrownBy(() -> new SigningProperties(" ", null, false, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BMS_SIGNING_KEYSTORE_PATH");
    }

    @Test
    void aKeystoreWithoutItsPasswordFailsStartup() {
        // An unset environment variable reaches the record as a blank string.
        assertThatThrownBy(() -> new SigningProperties("/run/secrets/signing.p12", "", false, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BMS_SIGNING_KEYSTORE_PASSWORD");
    }

    @Test
    void noKeystoreIsAcceptedOnADevelopmentMachine() {
        assertThat(new SigningProperties("", null, true, null).hasKeystore()).isFalse();
    }

    @Test
    void aKeystoreIsAccepted() {
        assertThat(new SigningProperties("/run/secrets/signing.p12", "secret", false, null).hasKeystore()).isTrue();
    }

    @Test
    void aBlankAuthorityMeansNoTimestamp() {
        // The development compose passes an unset BMS_SIGNING_TSA_URL as a blank string.
        assertThat(new SigningProperties("", null, true, "").timestampAuthority()).isEmpty();
    }

    @Test
    void anAuthorityIsUsedWhenSet() {
        assertThat(new SigningProperties("", null, true, "http://timestamp.digicert.com").timestampAuthority())
                .isPresent();
    }
}
