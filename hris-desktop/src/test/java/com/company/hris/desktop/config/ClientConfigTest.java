package com.company.hris.desktop.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClientConfigTest {

    @TempDir
    Path temp;

    @Test
    void userSettingsOverrideMachineSettingsKeyByKey() throws IOException {
        Path user = Files.createDirectories(temp.resolve("user"));
        Path machine = Files.createDirectories(temp.resolve("machine"));
        Files.writeString(machine.resolve("client.properties"), """
                hris.server.url=https://payroll-server:8443
                hris.client.truststore.path=C:/ProgramData/HRIS/hris-ca.p12
                """);
        Files.writeString(user.resolve("client.properties"), "hris.server.url=https://test-server:8443\n");

        var settings = ClientConfig.layered(user, machine);

        assertThat(settings.getProperty("hris.server.url")).isEqualTo("https://test-server:8443");
        assertThat(settings.getProperty("hris.client.truststore.path")).isEqualTo("C:/ProgramData/HRIS/hris-ca.p12");
    }

    @Test
    void machineSettingsAloneAreEnough() throws IOException {
        Path machine = Files.createDirectories(temp.resolve("machine"));
        Files.writeString(machine.resolve("client.properties"), "hris.server.url=https://payroll-server:8443\n");

        var settings = ClientConfig.layered(temp.resolve("missing"), machine);

        assertThat(settings.getProperty("hris.server.url")).isEqualTo("https://payroll-server:8443");
    }

    @Test
    void noFilesMeansNoSettings() {
        assertThat(ClientConfig.layered(temp.resolve("a"), temp.resolve("b")).getProperty("hris.server.url")).isNull();
    }

    @Test
    void serverUrlIsNormalizedAndChecked() {
        assertThat(ClientConfig.normalize(" https://payroll-server:8443// ").toString())
                .isEqualTo("https://payroll-server:8443");
        assertThatThrownBy(() -> ClientConfig.normalize("ftp://payroll-server"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
