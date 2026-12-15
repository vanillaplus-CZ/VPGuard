package net.vanillaplus.vpguard.ui;

import net.vanillaplus.vpguard.ScanSnapshot;
import net.vanillaplus.vpguard.integrity.IntegrityResult;
import net.vanillaplus.vpguard.model.ClassifiedMod;
import net.vanillaplus.vpguard.model.Classification;
import net.vanillaplus.vpguard.model.Text;
import net.vanillaplus.vpguard.net.ProtocolConstants;
import net.vanillaplus.vpguard.ui.PlayerNotifier.Level;

import java.util.List;
import java.util.stream.Collectors;

/** Turns results into short, transparent, localised messages for the player. */
public final class NotificationManager {
    private static final int MAX_LISTED = 5;

    private final PlayerNotifier sink;
    private final boolean cs;
    private final boolean notifyOnClean;

    public NotificationManager(PlayerNotifier sink, String language, boolean notifyOnClean) {
        this.sink = sink;
        this.cs = !"en".equals(language);
        this.notifyOnClean = notifyOnClean;
    }

    private String t(String csText, String enText) { return cs ? csText : enText; }

    private static String list(List<ClassifiedMod> mods) {
        String joined = mods.stream().limit(MAX_LISTED).map(ClassifiedMod::modId).collect(Collectors.joining(", "));
        return mods.size() > MAX_LISTED ? joined + ", ..." : joined;
    }

    /** Tells the player what is being sent and what the local check found. */
    public void reportSent(ScanSnapshot snap, IntegrityResult integrity, int chunks) {
        List<ClassifiedMod> forbidden = snap.mods().stream().filter(m -> m.classification().isForbidden()).toList();
        List<ClassifiedMod> unknown = snap.mods().stream()
                .filter(m -> m.classification() == Classification.UNKNOWN || m.classification() == Classification.SUSPICIOUS)
                .toList();
        long sent = snap.mods().stream().filter(m -> !m.builtin()).count();

        sink.show(Level.INFO, t("[VPGuard] Seznam modů (" + sent + ") byl odeslán serveru. Neodesílají se osobní údaje ani obsah souborů.",
                "[VPGuard] Your mod list (" + sent + " mods) was sent to the server. No personal data or file contents are sent."));
        if (!forbidden.isEmpty()) {
            sink.show(Level.WARN, t("[VPGuard] Nalezeny zakázané nebo automatizační mody: " + list(forbidden),
                    "[VPGuard] Forbidden or automation mods found: " + list(forbidden)));
        }
        if (!unknown.isEmpty()) {
            sink.show(Level.WARN, t("[VPGuard] " + unknown.size() + " mod(ů) není v seznamu a bude označeno ke kontrole moderátorem: " + list(unknown),
                    "[VPGuard] " + unknown.size() + " mod(s) not on the list will be flagged for moderator review: " + list(unknown)));
        }
        if (integrity.status() != IntegrityResult.Status.OK) {
            sink.show(Level.WARN, t("[VPGuard] Kontrola integrity: " + integrity.status() + " " + integrity.problems(),
                    "[VPGuard] Integrity check: " + integrity.status() + " " + integrity.problems()));
        }
        if (forbidden.isEmpty() && unknown.isEmpty() && integrity.status() == IntegrityResult.Status.OK && notifyOnClean) {
            sink.show(Level.INFO, t("[VPGuard] Kontrola proběhla v pořádku.", "[VPGuard] Check completed, nothing found."));
        }
    }

    public void communicationError(String detail) {
        String d = Text.clip(detail, 120);
        sink.show(Level.ERROR, t("[VPGuard] Chyba komunikace se serverem: " + d, "[VPGuard] Server communication error: " + d));
    }

    /** Shows a server verdict; the text is untrusted input and is sanitised. */
    public void serverVerdict(String status, String message) {
        String m = Text.clip(message, ProtocolConstants.MAX_VERDICT_MESSAGE);
        switch (status) {
            case "OK" -> sink.show(Level.INFO, t("[VPGuard] Server: kontrola v pořádku. ", "[VPGuard] Server: check passed. ") + m);
            case "REVIEW" -> sink.show(Level.WARN, t("[VPGuard] Server: vyžaduje kontrolu moderátorem. ", "[VPGuard] Server: moderator review required. ") + m);
            case "REJECTED" -> sink.show(Level.ERROR, t("[VPGuard] Server: kontrola nebyla úspěšná. ", "[VPGuard] Server: check failed. ") + m);
            default -> { /* unknown status: ignore */ }
        }
    }

    public void updateAvailable(String version) {
        sink.show(Level.INFO, t("[VPGuard] Je dostupná nová verze " + version + ".", "[VPGuard] A new version " + version + " is available."));
    }

    public void updateDownloaded(String version, String fileName) {
        sink.show(Level.INFO, t("[VPGuard] Verze " + version + " byla stažena a ověřena (" + fileName
                        + "), do složky mods ji nahraďte ručně. Nic se nespouští automaticky.",
                "[VPGuard] Version " + version + " was downloaded and verified (" + fileName
                        + "). Replace the mod in your mods folder manually. Nothing is run automatically."));
    }

    public void updateFailed(String detail) {
        String d = Text.clip(detail, 120);
        sink.show(Level.WARN, t("[VPGuard] Aktualizace se nezdařila: " + d, "[VPGuard] Update failed: " + d));
    }
}
