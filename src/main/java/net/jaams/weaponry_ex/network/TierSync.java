package net.jaams.weaponry_ex.network;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.zip.CRC32;

import javax.annotation.Nullable;

import org.apache.commons.lang3.tuple.Pair;

import com.google.gson.Gson;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.registry.TieredItems;

import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.HandshakeHandler;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Checks, while a player joins a server, that both have the same tiers. The items are made from the definitions when
 * each game starts, so a client whose config differs would fail later in a confusing way; here it is told exactly what
 * differs:
 * <ul>
 * <li>a tier missing on one side, or made of other weapons: the client is disconnected with the list;</li>
 * <li>the same weapons with other values (colours, effects, numbers): the player joins, and while connected the
 * client uses the server's values for everything that needs no restart (looks, names, tooltips, effects, stats of
 * the weapons, recipes); its own come back when it leaves. What only a restart changes (durability, tier numbers) is
 * listed in the chat.</li>
 * </ul>
 * After {@code /jaams weaponry ex reload} the server sends its values again to every player. Nothing is sent to a
 * client of the same game (singleplayer, LAN host): it shares the definitions.
 */
public final class TierSync {

    private static final String VERSION = "2";
    /** The most a definition may take once unpacked (a guard against a broken packet). */
    private static final int MAX_DEFINITION = 4 * 1024 * 1024;
    /** The most all definitions may take packed in the login packet (its payload is limited to 1 MiB). */
    private static final int MAX_PACKED = 900 * 1024;
    private static final Gson GSON = new Gson();
    private static final int MAX_LINES = 8;

    public static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(ResourceLocation.fromNamespaceAndPath(JaamsWeaponryExMod.MODID, "tiers"))
            .networkProtocolVersion(() -> VERSION)
            // The mod makes items, so it is on both sides; another version would read the packets wrongly.
            .clientAcceptedVersions(VERSION::equals)
            .serverAcceptedVersions(VERSION::equals)
            .simpleChannel();

    /** The server's definitions (id to JSON) whose values differ from this game's, kept until the player is in. */
    private static volatile Map<String, String> pending = Map.of();

    private TierSync() {
    }

    /**
     * One tier as the other side compares it: its id, its items, a checksum of everything else, and the definition
     * itself (packed JSON; empty when it did not fit).
     */
    public record Summary(String id, List<String> items, long checksum, byte[] data) {

        /** The definition's JSON, or null when it was not sent or can not be read. */
        @Nullable
        public String json() {
            return unpack(data);
        }
    }

    public static final class Tiers implements IntSupplier {
        private final List<Summary> tiers;
        private int loginIndex;

        public Tiers(List<Summary> tiers) {
            this.tiers = tiers;
        }

        public List<Summary> tiers() {
            return tiers;
        }

        void setLoginIndex(int index) {
            loginIndex = index;
        }

        int getLoginIndex() {
            return loginIndex;
        }

        @Override
        public int getAsInt() {
            return loginIndex;
        }

        void encode(FriendlyByteBuf buf) {
            writeSummaries(buf, tiers);
        }

        static Tiers decode(FriendlyByteBuf buf) {
            return new Tiers(readSummaries(buf));
        }
    }

    /** Sent while playing, after the server read its files again: its values for every tier. */
    public record Update(List<Summary> tiers) {

        void encode(FriendlyByteBuf buf) {
            writeSummaries(buf, tiers);
        }

        static Update decode(FriendlyByteBuf buf) {
            return new Update(readSummaries(buf));
        }
    }

    private static void writeSummaries(FriendlyByteBuf buf, List<Summary> tiers) {
        buf.writeVarInt(tiers.size());
        for (Summary summary : tiers) {
            buf.writeUtf(summary.id());
            buf.writeVarInt(summary.items().size());
            summary.items().forEach(buf::writeUtf);
            buf.writeLong(summary.checksum());
            buf.writeByteArray(summary.data());
        }
    }

    private static List<Summary> readSummaries(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        List<Summary> tiers = new ArrayList<>(Math.min(count, 4096));
        for (int i = 0; i < count; i++) {
            String id = buf.readUtf();
            int items = buf.readVarInt();
            List<String> names = new ArrayList<>(Math.min(items, 4096));
            for (int j = 0; j < items; j++) {
                names.add(buf.readUtf());
            }
            long checksum = buf.readLong();
            tiers.add(new Summary(id, names, checksum, buf.readByteArray(MAX_PACKED)));
        }
        return tiers;
    }

    public static final class Ack implements IntSupplier {
        private int loginIndex;

        void setLoginIndex(int index) {
            loginIndex = index;
        }

        int getLoginIndex() {
            return loginIndex;
        }

        @Override
        public int getAsInt() {
            return loginIndex;
        }
    }

    public static void register() {
        CHANNEL.messageBuilder(Tiers.class, 0, NetworkDirection.LOGIN_TO_CLIENT)
                .loginIndex(Tiers::getLoginIndex, Tiers::setLoginIndex)
                .encoder(Tiers::encode)
                .decoder(Tiers::decode)
                .buildLoginPacketList(local -> local ? List.of()
                        : List.of(Pair.of(JaamsWeaponryExMod.MODID + ":tiers", new Tiers(local()))))
                .consumerNetworkThread(HandshakeHandler.biConsumerFor(TierSync::onTiers))
                .add();
        CHANNEL.messageBuilder(Ack.class, 1, NetworkDirection.LOGIN_TO_SERVER)
                .loginIndex(Ack::getLoginIndex, Ack::setLoginIndex)
                .encoder((ack, buf) -> {
                })
                .decoder(buf -> new Ack())
                .consumerNetworkThread(HandshakeHandler.indexFirst((handler, ack, context) -> context.get().setPacketHandled(true)))
                .add();
        CHANNEL.messageBuilder(Update.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Update::encode)
                .decoder(Update::decode)
                .consumerMainThread(TierSync::onUpdate)
                .add();
    }

    /** Sends this server's values to every player but the one playing on it (singleplayer, LAN host). */
    public static void sendToPlayers(net.minecraft.server.MinecraftServer server) {
        List<net.minecraft.server.level.ServerPlayer> players = new ArrayList<>();
        for (net.minecraft.server.level.ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!server.isSingleplayerOwner(player.getGameProfile())) {
                players.add(player);
            }
        }
        if (players.isEmpty()) {
            return;
        }
        Update update = new Update(local());
        for (net.minecraft.server.level.ServerPlayer player : players) {
            CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player), update);
        }
    }

    private static void onUpdate(Update message, Supplier<NetworkEvent.Context> context) {
        context.get().setPacketHandled(true);
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> net.jaams.weaponry_ex.client.TierSyncClient.update(message.tiers()));
    }

    /** The tiers of this game, as they are compared. */
    public static List<Summary> local() {
        List<Summary> out = new ArrayList<>();
        int packed = 0;
        for (TieredItems.TierEntry entry : TieredItems.entries()) {
            List<String> items = new ArrayList<>();
            entry.allItems().forEach(item -> items.add(item.getId().toString()));
            byte[] data = pack(GSON.toJson(entry.definition()));
            if (packed + data.length > MAX_PACKED) {
                JaamsWeaponryExMod.LOGGER.warn("The definition of '{}' is not sent to the players: the packet would be too big",
                        entry.definition().id);
                data = new byte[0];
            }
            packed += data.length;
            out.add(new Summary(entry.definition().id, items, checksum(entry.definition()), data));
        }
        return out;
    }

    private static byte[] pack(String json) {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (java.util.zip.GZIPOutputStream out = new java.util.zip.GZIPOutputStream(bytes)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            return new byte[0];
        }
        return bytes.toByteArray();
    }

    @Nullable
    private static String unpack(byte[] data) {
        if (data == null || data.length == 0) {
            return null;
        }
        try (java.util.zip.GZIPInputStream in = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(data))) {
            byte[] read = in.readNBytes(MAX_DEFINITION + 1);
            return read.length > MAX_DEFINITION ? null : new String(read, StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /** A checksum of what a definition holds (its JSON as the loader read it). */
    public static long checksum(TierDefinition def) {
        com.google.gson.JsonObject tree = GSON.toJsonTree(def).getAsJsonObject();
        // Caches of the classes (filled when first read, on one side and not the other), not options of the file.
        if (tree.has("properties")) {
            tree.getAsJsonObject("properties").remove("parsedColor");
        }
        if (tree.has("tier")) {
            tree.getAsJsonObject("tier").remove("heavyName");
            tree.getAsJsonObject("tier").remove("doubleName");
        }
        CRC32 crc = new CRC32();
        crc.update(tree.toString().getBytes(StandardCharsets.UTF_8));
        return crc.getValue();
    }

    /** On the client: the server's tiers against this game's. */
    private static void onTiers(HandshakeHandler handler, Tiers message, Supplier<NetworkEvent.Context> context) {
        context.get().setPacketHandled(true);
        Comparison comparison = compare(message.tiers(), local());
        if (comparison.blocking()) {
            JaamsWeaponryExMod.LOGGER.warn("The server's tiers differ from this game's: {}", comparison.log());
            context.get().getNetworkManager().disconnect(comparison.disconnect());
            return;
        }
        Map<String, String> differing = new LinkedHashMap<>();
        for (Summary theirs : message.tiers()) {
            if (comparison.changed().contains(theirs.id())) {
                String json = theirs.json();
                if (json != null) {
                    differing.put(theirs.id(), json);
                }
            }
        }
        pending = differing;
        CHANNEL.reply(new Ack(), context.get());
    }

    /** The server's definitions that differ from this game's, once (used when the player is in). */
    public static Map<String, String> takePending() {
        Map<String, String> out = pending;
        pending = Map.of();
        return out;
    }

    /** What differs between the server and this game. */
    public record Comparison(List<String> onlyServer, List<String> onlyClient, List<String> otherItems,
            List<String> changed) {

        public boolean blocking() {
            return !onlyServer.isEmpty() || !onlyClient.isEmpty() || !otherItems.isEmpty();
        }

        Component disconnect() {
            MutableComponent text = Component.translatable("jaams_weaponry_ex.sync.title").withStyle(ChatFormatting.GOLD);
            int lines = 0;
            lines = section(text, "jaams_weaponry_ex.sync.only_server", onlyServer, lines);
            lines = section(text, "jaams_weaponry_ex.sync.only_client", onlyClient, lines);
            section(text, "jaams_weaponry_ex.sync.other_items", otherItems, lines);
            text.append("\n\n").append(Component.translatable("jaams_weaponry_ex.sync.fix").withStyle(ChatFormatting.GRAY));
            return text;
        }

        private static int section(MutableComponent text, String key, List<String> ids, int lines) {
            if (ids.isEmpty() || lines >= MAX_LINES) {
                return lines;
            }
            String shown = String.join(", ", ids.subList(0, Math.min(ids.size(), 6)))
                    + (ids.size() > 6 ? " (+" + (ids.size() - 6) + ")" : "");
            text.append("\n\n").append(Component.translatable(key, shown).withStyle(ChatFormatting.WHITE));
            return lines + 1;
        }

        String log() {
            return "only on the server " + onlyServer + ", only here " + onlyClient + ", other items " + otherItems;
        }
    }

    public static Comparison compare(List<Summary> server, List<Summary> client) {
        Map<String, Summary> mine = new LinkedHashMap<>();
        client.forEach(summary -> mine.put(summary.id(), summary));
        List<String> onlyServer = new ArrayList<>();
        List<String> otherItems = new ArrayList<>();
        List<String> changed = new ArrayList<>();
        for (Summary theirs : server) {
            Summary own = mine.remove(theirs.id());
            if (own == null) {
                onlyServer.add(theirs.id());
            } else if (!own.items().equals(theirs.items())) {
                otherItems.add(theirs.id());
            } else if (own.checksum() != theirs.checksum()) {
                changed.add(theirs.id());
            }
        }
        return new Comparison(onlyServer, new ArrayList<>(mine.keySet()), otherItems, changed);
    }
}
