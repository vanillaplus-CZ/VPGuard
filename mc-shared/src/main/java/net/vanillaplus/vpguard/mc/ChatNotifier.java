package net.vanillaplus.vpguard.mc;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.vanillaplus.vpguard.ui.PlayerNotifier;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Shows VPGuard messages in the chat. Minecraft's class names are identical on every loader since the game
 * is unobfuscated, so this file is compiled into each loader module. Messages that arrive while the player
 * is not in a world are queued (bounded) and shown by {@link #flush()} after joining.
 */
public final class ChatNotifier implements PlayerNotifier {
    private static final int MAX_QUEUED = 32;

    private record Pending(Level level, String text) { }

    private final Deque<Pending> queue = new ArrayDeque<>();

    @Override
    public void show(Level level, String message) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.player == null) {
                synchronized (queue) {
                    if (queue.size() >= MAX_QUEUED) {
                        queue.removeFirst();
                    }
                    queue.addLast(new Pending(level, message));
                }
            } else {
                deliver(mc, level, message);
            }
        });
    }

    /** Call on the client thread after the player joined a world. */
    public void flush() {
        Minecraft mc = Minecraft.getInstance();
        Pending p;
        while (mc.player != null) {
            synchronized (queue) {
                p = queue.pollFirst();
            }
            if (p == null) {
                return;
            }
            deliver(mc, p.level(), p.text());
        }
    }

    private static void deliver(Minecraft mc, Level level, String text) {
        ChatFormatting color = switch (level) {
            case INFO -> ChatFormatting.AQUA;
            case WARN -> ChatFormatting.YELLOW;
            case ERROR -> ChatFormatting.RED;
        };
        mc.gui.getChat().addMessage(Component.literal(text).withStyle(color));
    }
}
