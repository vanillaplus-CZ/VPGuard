package net.vanillaplus.vpguard.ui;

/** Shows a message to the player. Implemented by each loader adapter (chat line, toast, ...). */
public interface PlayerNotifier {
    enum Level { INFO, WARN, ERROR }

    void show(Level level, String message);
}
