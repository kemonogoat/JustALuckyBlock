package com.justaluckyblock;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Red del editor: JSON comprimido. C2S {action,...}; S2C {kind: open|state, ...}. Solo operadores (nivel 2). */
public final class LuckyNet {
    private LuckyNet() {}

    public record Req(byte[] blob) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(JustALuckyBlock.id("req"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Req> CODEC = StreamCodec.composite(ByteBufCodecs.byteArray(1 << 20), Req::blob, Req::new);
        @Override public Type<Req> type() { return TYPE; }
    }

    public record Data(byte[] blob) implements CustomPacketPayload {
        public static final Type<Data> TYPE = new Type<>(JustALuckyBlock.id("data"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Data> CODEC = StreamCodec.composite(ByteBufCodecs.byteArray(1 << 22), Data::blob, Data::new);
        @Override public Type<Data> type() { return TYPE; }
    }

    public static byte[] pack(JsonObject o) {
        try (ByteArrayOutputStream b = new ByteArrayOutputStream(); GZIPOutputStream z = new GZIPOutputStream(b)) {
            z.write(o.toString().getBytes(StandardCharsets.UTF_8));
            z.finish();
            return b.toByteArray();
        } catch (Exception e) {
            return new byte[0];
        }
    }

    public static JsonObject unpack(byte[] b) {
        try (GZIPInputStream z = new GZIPInputStream(new ByteArrayInputStream(b))) {
            return JsonParser.parseString(new String(z.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return new JsonObject();
        }
    }

    /** /luckyblock: abre el editor en el cliente. */
    public static void openFor(ServerPlayer p) {
        JsonObject o = new JsonObject();
        o.addProperty("kind", "open");
        PacketDistributor.sendToPlayer(p, new Data(pack(o)));
    }

    private static JsonObject state(boolean allowed, boolean ok, String msg) {
        JsonObject o = new JsonObject();
        o.addProperty("kind", "state");
        o.addProperty("allowed", allowed);
        o.addProperty("ok", ok);
        o.addProperty("msg", msg);
        if (!allowed) return o;
        o.addProperty("crazy", LuckyPool.crazy);
        o.add("pool", LuckyPool.active.toJson());
        JsonObject ps = new JsonObject();
        LuckyPool.presets().forEach((n, p) -> ps.add(n, p.toJson()));
        o.add("presets", ps);
        return o;
    }

    private static JsonObject run(JsonObject in) {
        String a = in.has("action") ? in.get("action").getAsString() : "get";
        try {
            switch (a) {
                case "apply" -> {
                    LuckyPool.active = LuckyPool.Pool.fromJson(in.getAsJsonObject("pool"));
                    LuckyPool.crazy = in.has("crazy") && in.get("crazy").getAsBoolean();
                    LuckyPool.save();
                    return state(true, true, "applied");
                }
                case "preset_save" -> {
                    LuckyPool.savePreset(in.get("name").getAsString(), LuckyPool.Pool.fromJson(in.getAsJsonObject("pool")));
                    return state(true, true, "saved");
                }
                case "preset_delete" -> {
                    LuckyPool.deletePreset(in.get("name").getAsString());
                    return state(true, true, "deleted");
                }
                case "preset_rename" -> {
                    LuckyPool.renamePreset(in.get("from").getAsString(), in.get("to").getAsString());
                    return state(true, true, "renamed");
                }
                default -> { return state(true, true, ""); }
            }
        } catch (Exception e) {
            JustALuckyBlock.LOG.error("acción {} falló: {}", a, e.toString());
            return state(true, false, "error");
        }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            JsonObject res = sp.hasPermissions(2) ? run(unpack(p.blob())) : state(false, false, "only_ops");
            PacketDistributor.sendToPlayer(sp, new Data(pack(res)));
        }));
        r.playToClient(Data.TYPE, Data.CODEC, (p, ctx) -> ctx.enqueueWork(() -> com.justaluckyblock.client.ClientHooks.onData(unpack(p.blob()))));
    }
}
