package net.vanillaplus.vpguard.integrity;

import java.util.List;

/**
 * Outcome of the self check.
 *
 * @param officialMatch {@code TRUE}/{@code FALSE} if the jar hash was compared with a signed manifest entry,
 *                      {@code null} if no signed reference was available (not an error)
 * @param problems      short machine readable codes, never paths
 */
public record IntegrityResult(boolean configValid, boolean rulesLoaded, boolean clientVersionSupported,
                              String jarSha256, Boolean officialMatch, List<String> problems) {

    public enum Status { OK, WARN, FAIL }

    public Status status() {
        if (Boolean.FALSE.equals(officialMatch) || !rulesLoaded) {
            return Status.FAIL;
        }
        if (!configValid || !clientVersionSupported) {
            return Status.WARN;
        }
        return Status.OK;
    }
}
