package dev.avery.acheckin.updater;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class GitHubUpdaterSecurityTest {

    @Test
    void versionOrderingPreventsDowngradeAndHandlesPrerelease() {
        assertTrue(GitHubUpdater.compareVersions("v1.2.0", "1.0.0") > 0);
        assertTrue(GitHubUpdater.compareVersions("1.0.0", "1.0.0-beta.1") > 0);
        assertTrue(GitHubUpdater.compareVersions("v1.0.0", "1.2.0") < 0);
        assertEquals(0, GitHubUpdater.compareVersions("v1.0.0", "1.0.0"));
    }

    @Test
    void trustedHttpsUrlRejectsHttpAndUntrustedHosts() {
        assertTrue(GitHubUpdater.isTrustedHttpsUrl("https://github.com/Avery11111101/acheckin/releases/download/v1.0.1/acheckin-1.0.1.jar"));
        assertTrue(GitHubUpdater.isTrustedHttpsUrl("https://objects.githubusercontent.com/github-production-release-asset/test.jar"));
        assertFalse(GitHubUpdater.isTrustedHttpsUrl("http://github.com/Avery11111101/acheckin/releases/download/v1.0.1/acheckin-1.0.1.jar"));
        assertFalse(GitHubUpdater.isTrustedHttpsUrl("https://evil.example/acheckin.jar"));
    }

    @Test
    void parseReleaseObjectRequiresTrustedHttpsAndFindsSha256() {
        String json = """
            {
              "tag_name": "v1.0.1",
              "assets": [
                {
                  "name": "acheckin-1.0.1.jar",
                  "browser_download_url": "https://github.com/Avery11111101/acheckin/releases/download/v1.0.1/acheckin-1.0.1.jar"
                },
                {
                  "name": "acheckin-1.0.1.jar.sha256",
                  "browser_download_url": "https://github.com/Avery11111101/acheckin/releases/download/v1.0.1/acheckin-1.0.1.jar.sha256"
                }
              ]
            }
            """;
        GitHubUpdater.ReleaseInfo info = GitHubUpdater.parseReleaseObject(JsonParser.parseString(json).getAsJsonObject());
        assertEquals("v1.0.1", info.tag());
        assertNotNull(info.jarDownloadUrl());
        assertNotNull(info.sha256DownloadUrl());

        String httpOnlyJson = """
            {
              "tag_name": "v1.0.1",
              "assets": [
                {
                  "name": "acheckin-1.0.1.jar",
                  "browser_download_url": "http://github.com/Avery11111101/acheckin/releases/download/v1.0.1/acheckin-1.0.1.jar"
                }
              ]
            }
            """;
        assertThrows(RuntimeException.class, () ->
                GitHubUpdater.parseReleaseObject(JsonParser.parseString(httpOnlyJson).getAsJsonObject()));
    }

    @Test
    void sha256ExtractionAndComputationMatch(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("sample.jar");
        Files.writeString(file, "acheckin-test-payload");
        String hash = GitHubUpdater.computeFileSha256(file);
        assertEquals(hash, GitHubUpdater.extractSha256(hash + "  sample.jar\n"));
        assertNull(GitHubUpdater.extractSha256("not-a-valid-hash"));
    }
}
