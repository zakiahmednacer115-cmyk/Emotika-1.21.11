package dev.emotika;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** The server owns the emote state: it validates requests, cancels and broadcasts. */
public final class ServerEmotes {
    private record Active(ServerPlayer player, Emote emote, long start, Vec3 origin, Object level) {}

    private static final Map<UUID, Active> ACTIVE = new HashMap<>();
    private static final Map<UUID, Long> LAST_REQUEST = new HashMap<>();
    private static ServerConfig config = new ServerConfig();
    private static long tick;

    private ServerEmotes() {}

    static void register() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> config = ServerConfig.load());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ACTIVE.clear();
            LAST_REQUEST.clear();
        });
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Request.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            if (payload.emote().isEmpty()) {
                stop(player);
                return;
            }
            Long last = LAST_REQUEST.get(player.getUUID());
            if (last != null && tick - last < config.cooldownTicks) return;
            LAST_REQUEST.put(player.getUUID(), tick);
            play(player, payload.emote());
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            tick++;
            Iterator<Active> iterator = ACTIVE.values().iterator();
            while (iterator.hasNext()) {
                Active active = iterator.next();
                if (shouldStop(active)) {
                    iterator.remove();
                    broadcast(active.player(), "", 0);
                }
            }
        });
        EntityTrackingEvents.START_TRACKING.register((entity, viewer) -> {
            Active active = ACTIVE.get(entity.getUUID());
            if (active != null) send(viewer, state(active.player(), active.emote().id(), (int) (tick - active.start())));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            stop(handler.player);
            LAST_REQUEST.remove(handler.player.getUUID());
        });
        registerCommands();
    }

    private static boolean shouldStop(Active a) {
        ServerPlayer p = a.player();
        return p.isRemoved() || !p.isAlive() || p.level() != a.level() || p.isPassenger() || p.isSleeping()
                || p.isSwimming() || p.isFallFlying() || p.isSpectator()
                || p.position().distanceToSqr(a.origin()) > 0.04
                || (config.cancelOnDamage && p.hurtTime > 0)
                || (!a.emote().loop() && tick - a.start() >= a.emote().length());
    }

    public static boolean play(ServerPlayer player, String id) {
        Emote emote = EmoteRegistry.get(id);
        if (!config.enabled || emote == null || config.disabledEmotes.contains(id)) return false;
        if (!player.isAlive() || player.isSpectator() || player.isPassenger() || player.isSleeping()
                || player.isSwimming() || player.isFallFlying()) return false;
        if (!emote.variants().isEmpty()) {
            String pick = emote.variants().get(ThreadLocalRandom.current().nextInt(emote.variants().size()));
            Emote variant = EmoteRegistry.get(pick);
            if (variant != null) emote = variant;
        }
        ACTIVE.put(player.getUUID(), new Active(player, emote, tick, player.position(), player.level()));
        broadcast(player, emote.id(), 0);
        return true;
    }

    public static void stop(ServerPlayer player) {
        if (ACTIVE.remove(player.getUUID()) != null) broadcast(player, "", 0);
    }

    private static Payloads.State state(ServerPlayer player, String emote, int elapsed) {
        return new Payloads.State(player.getUUID(), emote, elapsed);
    }

    private static void send(ServerPlayer viewer, Payloads.State state) {
        if (ServerPlayNetworking.canSend(viewer, Payloads.State.TYPE)) ServerPlayNetworking.send(viewer, state);
    }

    private static void broadcast(ServerPlayer player, String emote, int elapsed) {
        Payloads.State state = state(player, emote, elapsed);
        send(player, state);
        for (ServerPlayer viewer : PlayerLookup.tracking(player)) {
            if (viewer != player) send(viewer, state);
        }
    }

    private static void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(
                Commands.literal("emote")
                        .then(Commands.literal("stop").executes(c -> {
                            stop(c.getSource().getPlayerOrException());
                            return 1;
                        }))
                        .then(Commands.literal("play")
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                EmoteRegistry.visible().stream().map(Emote::id), b))
                                        .executes(c -> run(List.of(c.getSource().getPlayerOrException()),
                                                StringArgumentType.getString(c, "name")))))
                        .then(Commands.literal("force")
                                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .then(Commands.argument("name", StringArgumentType.word())
                                                .executes(c -> run(EntityArgument.getPlayers(c, "targets"),
                                                        StringArgumentType.getString(c, "name"))))))
                        .then(Commands.literal("reload")
                                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .executes(c -> {
                                    EmoteRegistry.reload();
                                    config = ServerConfig.load();
                                    c.getSource().sendSuccess(() -> Component.literal("Emotika reloaded"), true);
                                    return 1;
                                }))));
    }

    private static int run(Iterable<ServerPlayer> players, String name) throws CommandSyntaxException {
        int count = 0;
        for (ServerPlayer player : players) {
            if (play(player, name)) count++;
        }
        return count;
    }
}
