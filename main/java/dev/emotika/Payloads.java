package dev.emotika;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.UUID;

public final class Payloads {
    /** Client to server. An empty id means "stop". */
    public record Request(String emote) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<Request> TYPE = new CustomPacketPayload.Type<>(Emotika.id("request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC =
                StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Request::emote, Request::new);

        @Override
        public CustomPacketPayload.Type<Request> type() {
            return TYPE;
        }
    }

    /** Server to clients. "elapsed" lets late joiners start in the right frame. */
    public record State(UUID player, String emote, int elapsed) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<State> TYPE = new CustomPacketPayload.Type<>(Emotika.id("state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, State::player,
                ByteBufCodecs.STRING_UTF8, State::emote,
                ByteBufCodecs.VAR_INT, State::elapsed,
                State::new);

        @Override
        public CustomPacketPayload.Type<State> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.playC2S().register(Request.TYPE, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(State.TYPE, State.CODEC);
    }
}
